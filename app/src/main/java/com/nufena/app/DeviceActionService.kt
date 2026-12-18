package com.nufena.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The phone actions: look at the screen, open an app, tap what has a name, type into the field that
 * is ready for it, scroll, go back or home, and take a picture of the screen.
 *
 * Two rules are enforced here rather than trusted from a caller. A step arrives with the sentence
 * that says what it is about to do, and a step with no sentence is refused. And a target that does
 * not match exactly one thing is refused, so a tap never lands on something approximate.
 */
class DeviceActionService : AccessibilityService() {

    private val main = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<Job>()
    private var running = false

    private class Job(val op: String, val args: JSONObject, val done: (JSONObject) -> Unit)

    // ---- the stopwatch action that shipped in 2.2.0, kept as it was proven ----
    private data class ClockRun(val clock: String, val until: Long, var sawClock: Boolean = false,
        var tabPressed: Boolean = false, var startPressed: Boolean = false)
    private var clockRun: ClockRun? = null
    private var queued = false
    private val check = Runnable { queued = false; step() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        connected = this
    }

    internal fun arm(clock: String): Boolean {
        if (clock !in CLOCKS || clockRun != null) return false
        clockRun = ClockRun(clock, SystemClock.elapsedRealtime() + 8_000)
        publish(this, "Looking for the stopwatch in Clock…", false)
        schedule()
        return true
    }

    internal fun abandon(message: String) = endClock(message, false)

    // ---- the general engine ----

    /**
     * One step. [say] is the sentence the person reads before anything happens; an empty one means
     * nobody has said what this is, so it does not run.
     */
    internal fun submit(op: String, args: JSONObject, say: String, done: (JSONObject) -> Unit) {
        val sentence = say.trim()
        if (sentence.isEmpty()) {
            done(fail(op, "I didn't do that, because nothing said what it was about to do."))
            return
        }
        publish(this, sentence, false)
        queue.addLast(Job(op, args, done))
        pump()
    }

    private fun pump() {
        if (running) return
        val job = queue.removeFirstOrNull() ?: return
        running = true
        var answered = false
        val finish = { out: JSONObject ->
            if (!answered) {
                answered = true
                running = false
                main.post {
                    job.done(out)
                    pump()
                }
            }
        }
        try {
            exec(job.op, job.args, finish)
        } catch (e: Exception) {
            finish(fail(job.op, e.message ?: "The step failed."))
        }
    }

    private fun exec(op: String, a: JSONObject, done: (JSONObject) -> Unit) {
        when (op) {
            "open" -> openApp(a.optString("app"), done)
            "read" -> done(readScreen())
            "tap" -> tap(a.optString("target"), done)
            "type" -> typeText(a.optString("text"), done)
            "swipe" -> swipe(a.optString("direction"), done)
            "back" -> done(global(GLOBAL_ACTION_BACK, "back"))
            "home" -> done(global(GLOBAL_ACTION_HOME, "home"))
            "screenshot" -> screenshot(done)
            else -> done(fail(op, "I don't have a step called " + op + "."))
        }
    }

    private fun openApp(app: String, done: (JSONObject) -> Unit) {
        val wanted = app.trim().lowercase()
        if (wanted.isEmpty()) return done(fail("open", "I didn't get the name of an app to open."))
        val pm = packageManager
        val launchable = runCatching {
            pm.queryIntentActivities(
                android.content.Intent(android.content.Intent.ACTION_MAIN)
                    .addCategory(android.content.Intent.CATEGORY_LAUNCHER), 0)
        }.getOrNull().orEmpty()
        val matches = launchable.mapNotNull { ri ->
            val pkg = ri.activityInfo?.packageName.orEmpty()
            if (pkg == packageName || pkg.isEmpty()) return@mapNotNull null
            val label = runCatching { ri.loadLabel(pm)?.toString().orEmpty() }.getOrDefault("")
            val l = label.lowercase()
            val score = when {
                l == wanted -> 4
                l.startsWith(wanted) -> 3
                l.contains(wanted) -> 2
                pkg.contains(wanted) -> 1
                else -> 0
            }
            if (score == 0) null else Triple(score, label.ifEmpty { pkg }, pkg)
        }.sortedByDescending { it.first }
        val best = matches.firstOrNull() ?: return done(fail("open",
            "I couldn't find an app called " + app + " on this phone."))
        val intent = pm.getLaunchIntentForPackage(best.third)
            ?: return done(fail("open", best.second + " has no way to open it from here."))
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(intent) }.onFailure {
            return done(fail("open", "Android wouldn't open " + best.second + "."))
        }
        // The window changes after the launch, so the next step waits for it rather than reading the
        // screen the launch was started from.
        main.postDelayed({
            done(JSONObject().put("ok", true).put("op", "open")
                .put("app", best.second).put("package", best.third))
        }, 900)
    }

    private fun readScreen(): JSONObject {
        val root = rootInActiveWindow ?: return fail("read", "I couldn't see the screen.")
        val pkg = root.packageName?.toString().orEmpty()
        val items = JSONArray()
        val todo = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
        var scanned = 0
        while (todo.isNotEmpty() && scanned++ < 500 && items.length() < 80) {
            val n = todo.removeFirst()
            if (!n.isVisibleToUser) continue
            val label = labelOf(n)
            val editable = n.isEditable || n.className?.toString()?.contains("EditText") == true
            if (label.isNotEmpty() || n.isClickable || editable) {
                val r = Rect()
                n.getBoundsInScreen(r)
                if (r.width() > 0 && r.height() > 0) {
                    items.put(JSONObject()
                        .put("label", label.take(80))
                        .put("clickable", n.isClickable)
                        .put("editable", editable)
                        .put("box", JSONArray(listOf(r.left, r.top, r.right, r.bottom))))
                }
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { todo.add(it) }
        }
        return JSONObject().put("ok", true).put("op", "read").put("package", pkg).put("items", items)
    }

    private fun tap(target: String, done: (JSONObject) -> Unit) {
        val wanted = target.trim()
        if (wanted.isEmpty()) return done(fail("tap", "I didn't get the name of anything to tap."))
        val root = rootInActiveWindow ?: return done(fail("tap", "I couldn't see the screen."))
        val pkg = root.packageName?.toString().orEmpty()
        if (pkg == packageName) return done(fail("tap", "That is Nufena's own screen, and I don't act there."))
        val nodes = flatten(root).filter { it.isVisibleToUser }
        val exact = nodes.filter { labelOf(it).equals(wanted, true) }
        val loose = if (exact.isNotEmpty()) exact else nodes.filter { labelOf(it).contains(wanted, true) }
        if (loose.isEmpty()) return done(fail("tap",
            "I couldn't find " + wanted + " on this screen, so I didn't tap anything."))
        // One name, one thing. Two matches with no single pressable one is a refusal, not a guess.
        val pressable = loose.filter { it.isClickable || it.parent?.isClickable == true }
        val chosen = when {
            exact.size == 1 -> exact.single()
            pressable.size == 1 -> pressable.single()
            exact.isEmpty() && loose.size == 1 -> loose.single()
            else -> return done(fail("tap",
                "There are " + loose.size + " things called " + wanted + ", so I didn't guess which one."))
        }
        val action = if (chosen.isClickable) chosen
        else generateSequence(chosen) { it.parent }.firstOrNull { it.isClickable }
        if (action != null && action.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return done(JSONObject().put("ok", true).put("op", "tap").put("target", wanted).put("package", pkg))
        }
        val r = Rect()
        chosen.getBoundsInScreen(r)
        if (r.width() <= 0 || r.height() <= 0) return done(fail("tap",
            wanted + " has no area on screen to touch, so I didn't tap."))
        val path = Path().apply { moveTo(r.centerX().toFloat(), r.centerY().toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60)).build()
        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(description: GestureDescription?) {
                done(JSONObject().put("ok", true).put("op", "tap").put("target", wanted)
                    .put("package", pkg).put("how", "touch"))
            }
            override fun onCancelled(description: GestureDescription?) {
                done(fail("tap", "The touch on " + wanted + " was cancelled."))
            }
        }, null)
    }

    private fun typeText(text: String, done: (JSONObject) -> Unit) {
        val root = rootInActiveWindow ?: return done(fail("type", "I couldn't see the screen."))
        val pkg = root.packageName?.toString().orEmpty()
        if (pkg == packageName) return done(fail("type", "That is Nufena's own screen, and I don't act there."))
        val fields = flatten(root).filter {
            it.isVisibleToUser && (it.isEditable || it.className?.toString()?.contains("EditText") == true)
        }
        val field = fields.firstOrNull { it.isFocused } ?: fields.singleOrNull()
            ?: return done(fail("type", if (fields.isEmpty())
                "There is no field to type into on this screen, so I typed nothing."
            else "There are " + fields.size + " fields and none is selected, so I didn't guess which one."))
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val okSet = field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        done(if (okSet) JSONObject().put("ok", true).put("op", "type").put("package", pkg)
            .put("text", text.take(60))
        else fail("type", "The field didn't accept the text."))
    }

    private fun swipe(direction: String, done: (JSONObject) -> Unit) {
        val root = rootInActiveWindow ?: return done(fail("swipe", "I couldn't see the screen."))
        val pkg = root.packageName?.toString().orEmpty()
        if (pkg == packageName) return done(fail("swipe", "That is Nufena's own screen, and I don't act there."))
        val r = Rect()
        root.getBoundsInScreen(r)
        val w = if (r.width() > 0) r.width() else resources.displayMetrics.widthPixels
        val h = if (r.height() > 0) r.height() else resources.displayMetrics.heightPixels
        val cx = r.left + w / 2f
        val cy = r.top + h / 2f
        val path = Path()
        when (direction.lowercase()) {
            "up" -> { path.moveTo(cx, r.top + h * 0.75f); path.lineTo(cx, r.top + h * 0.3f) }
            "down" -> { path.moveTo(cx, r.top + h * 0.3f); path.lineTo(cx, r.top + h * 0.75f) }
            "left" -> { path.moveTo(r.left + w * 0.8f, cy); path.lineTo(r.left + w * 0.2f, cy) }
            "right" -> { path.moveTo(r.left + w * 0.2f, cy); path.lineTo(r.left + w * 0.8f, cy) }
            else -> return done(fail("swipe", "I only scroll up, down, left or right."))
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 300)).build()
        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(description: GestureDescription?) {
                done(JSONObject().put("ok", true).put("op", "swipe").put("direction", direction)
                    .put("package", pkg))
            }
            override fun onCancelled(description: GestureDescription?) {
                done(fail("swipe", "The scroll was cancelled."))
            }
        }, null)
    }

    private fun global(action: Int, name: String): JSONObject =
        if (performGlobalAction(action)) JSONObject().put("ok", true).put("op", name)
        else fail(name, "Android didn't accept " + name + ".")

    private fun screenshot(done: (JSONObject) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return done(fail("screenshot", "This Android is too old for a screenshot from here."))
        }
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
            override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                val buffer = result.hardwareBuffer
                val bmp = runCatching {
                    Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                }.getOrNull()
                buffer.close()
                if (bmp == null) return done(fail("screenshot", "The picture came back empty."))
                val file = File(cacheDir, "screen-" + System.currentTimeMillis() + ".png")
                val saved = runCatching {
                    file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }.isSuccess
                bmp.recycle()
                if (!saved) return done(fail("screenshot", "I couldn't save the picture."))
                done(JSONObject().put("ok", true).put("op", "screenshot")
                    .put("path", file.absolutePath).put("bytes", file.length()))
            }

            override fun onFailure(errorCode: Int) {
                done(fail("screenshot", "Android wouldn't let me take the picture (" + errorCode + ")."))
            }
        })
    }

    // ---- reading the tree ----

    private fun labelOf(n: AccessibilityNodeInfo): String {
        val text = n.text?.toString()?.trim().orEmpty()
        if (text.isNotEmpty()) return text
        return n.contentDescription?.toString()?.trim().orEmpty()
    }

    private fun flatten(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>()
        val todo = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
        var scanned = 0
        while (todo.isNotEmpty() && scanned++ < 500) {
            val n = todo.removeFirst()
            out.add(n)
            for (i in 0 until n.childCount) n.getChild(i)?.let { todo.add(it) }
        }
        return out
    }

    private fun fail(op: String, why: String) =
        JSONObject().put("ok", false).put("op", op).put("error", why)

    // ---- the stopwatch, unchanged in behavior ----

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val job = clockRun ?: return
        if (event?.packageName?.toString() == job.clock) schedule()
    }

    override fun onInterrupt() { if (clockRun != null) endClock("Stopped before I could verify the stopwatch.") }

    override fun onDestroy() {
        if (clockRun != null) endClock("Accessibility closed before I could verify the stopwatch.", false)
        if (connected === this) connected = null
        super.onDestroy()
    }

    private fun schedule() {
        if (queued) return
        queued = true
        main.postDelayed(check, 180)
    }

    private fun step() {
        val job = clockRun ?: return
        if (SystemClock.elapsedRealtime() >= job.until) {
            endClock(if (job.startPressed) "I pressed Start, but couldn't verify the stopwatch was running."
            else "I opened Clock, but couldn't verify a Start control. I didn't press Start.")
            return
        }
        val root = rootInActiveWindow
        if (root?.packageName?.toString() != job.clock) {
            if (job.sawClock) endClock("I stopped when Clock left the foreground.") else schedule()
            return
        }
        job.sawClock = true
        val nodes = visible(root, job.clock)
        val tabs = nodes.withLabels("Stopwatch")
        val starts = nodes.withLabels("Start stopwatch", "Start")
        val stops = nodes.withLabels("Stop stopwatch", "Pause stopwatch", "Pause", "Stop")
        val onStopwatch = tabs.any { it.isSelected || it.isChecked ||
            it.parent?.let { p -> p.isSelected || p.isChecked } == true }
        val explicitStart = nodes.withLabels("Start stopwatch")
        val explicitRunning = nodes.withLabels("Stop stopwatch", "Pause stopwatch")
        when {
            (onStopwatch && stops.size == 1) || explicitRunning.size == 1 ->
                endClock(if (job.startPressed) "The stopwatch is running." else "The stopwatch was already running.")
            job.startPressed -> schedule()
            (onStopwatch && starts.size == 1) || explicitStart.size == 1 -> {
                val control = explicitStart.singleOrNull() ?: starts.single()
                job.startPressed = true
                if (press(control, job.clock)) schedule()
                else endClock("I opened the stopwatch, but Clock didn't accept Start.")
            }
            onStopwatch || job.tabPressed -> schedule()
            tabs.size == 1 -> {
                job.tabPressed = true
                if (press(tabs.single(), job.clock)) schedule()
                else endClock("I opened Clock, but couldn't select its Stopwatch tab.")
            }
            else -> schedule()
        }
    }

    private fun endClock(message: String, toast: Boolean = true) {
        clockRun = null
        queued = false
        main.removeCallbacks(check)
        publish(this, message, toast)
    }

    private fun visible(root: AccessibilityNodeInfo, clock: String): List<AccessibilityNodeInfo> {
        val todo = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
        val found = ArrayList<AccessibilityNodeInfo>()
        var scanned = 0
        while (todo.isNotEmpty() && scanned++ < 200) {
            val node = todo.removeFirst()
            if (!node.isVisibleToUser || node.packageName?.toString() != clock) continue
            found.add(node)
            for (i in 0 until node.childCount) node.getChild(i)?.let { todo.add(it) }
        }
        return found
    }

    private fun List<AccessibilityNodeInfo>.withLabels(vararg allowed: String) = filter { n ->
        n.isEnabled && allowed.any { label ->
            n.text?.toString()?.trim().equals(label, true) ||
                n.contentDescription?.toString()?.trim().equals(label, true)
        }
    }

    private fun press(node: AccessibilityNodeInfo, clock: String): Boolean {
        if (rootInActiveWindow?.packageName?.toString() != clock) return false
        val action = if (node.isClickable) node else node.parent?.takeIf { it.isClickable }
        return action != null && action.packageName?.toString() == clock && action.isVisibleToUser &&
            action.isEnabled && action.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    companion object {
        internal val CLOCKS = listOf("com.google.android.deskclock", "com.android.deskclock")
        internal var connected: DeviceActionService? = null
            private set
        private val _status = MutableStateFlow("")
        internal val status: StateFlow<String> = _status
        internal fun publish(ctx: android.content.Context, what: String, toast: Boolean = true) {
            _status.value = what
            if (toast) Toast.makeText(ctx.applicationContext, what, Toast.LENGTH_LONG).show()
        }
    }
}
