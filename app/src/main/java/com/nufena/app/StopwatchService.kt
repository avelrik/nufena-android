package com.nufena.app

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

/** One local action. Nothing calls this service from the worker, chat body, network or a raw gesture. */
class StopwatchService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private data class Run(val clock: String, val until: Long, var sawClock: Boolean = false,
        var tabPressed: Boolean = false, var startPressed: Boolean = false)
    private var run: Run? = null
    private var queued = false
    private val check = Runnable { queued = false; step() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        connected = this
    }

    // Called by the in-process foreground button after the grant is rechecked and before Clock opens.
    internal fun arm(clock: String): Boolean {
        if (clock !in CLOCKS || run != null) return false
        run = Run(clock, SystemClock.elapsedRealtime() + 8_000)
        publish(this, "Looking for the stopwatch in Clock…", false)
        schedule()
        return true
    }

    internal fun abandon(message: String) = end(message, false)

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.packageName?.toString() == run?.clock && run != null) schedule()
    }

    override fun onInterrupt() { if (run != null) end("Stopped before I could verify the stopwatch.") }
    override fun onDestroy() {
        if (run != null) end("Accessibility closed before I could verify the stopwatch.", false)
        if (connected === this) connected = null
        super.onDestroy()
    }

    private fun schedule() {
        if (queued) return
        queued = true
        main.postDelayed(check, 180)
    }

    private fun step() {
        val job = run ?: return
        if (SystemClock.elapsedRealtime() >= job.until) {
            end(if (job.startPressed) "I pressed Start, but couldn't verify the stopwatch was running."
                else "I opened Clock, but couldn't verify a Start control. I didn't press Start.")
            return
        }
        val root = rootInActiveWindow
        if (root?.packageName?.toString() != job.clock) {
            if (job.sawClock) end("I stopped when Clock left the foreground.") else schedule()
            return
        }
        job.sawClock = true
        val nodes = visible(root, job.clock)
        val tabs = nodes.withLabels("Stopwatch")
        val starts = nodes.withLabels("Start stopwatch", "Start")
        val stops = nodes.withLabels("Stop stopwatch", "Pause stopwatch", "Pause", "Stop")
        // An explicit selected stopwatch tab (or the stopwatch-specific button label) is required.
        // A generic Start in Timer or Alarm is never enough.
        val onStopwatch = tabs.any { it.isSelected || it.isChecked ||
            it.parent?.let { p -> p.isSelected || p.isChecked } == true }
        val explicitStart = nodes.withLabels("Start stopwatch")
        val explicitRunning = nodes.withLabels("Stop stopwatch", "Pause stopwatch")
        when {
            (onStopwatch && stops.size == 1) || explicitRunning.size == 1 ->
                end(if (job.startPressed) "The stopwatch is running." else "The stopwatch was already running.")
            job.startPressed -> schedule() // Verify only; do not press Start a second time.
            (onStopwatch && starts.size == 1) || explicitStart.size == 1 -> {
                val control = explicitStart.singleOrNull() ?: starts.single()
                job.startPressed = true
                if (press(control, job.clock)) schedule()
                else end("I opened the stopwatch, but Clock didn't accept Start.")
            }
            onStopwatch || job.tabPressed -> schedule()
            tabs.size == 1 -> {
                job.tabPressed = true
                if (press(tabs.single(), job.clock)) schedule()
                else end("I opened Clock, but couldn't select its Stopwatch tab.")
            }
            else -> schedule()
        }
    }

    private fun end(message: String, toast: Boolean = true) {
        run = null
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
            n.text?.toString()?.trim().equals(label, true) || n.contentDescription?.toString()?.trim().equals(label, true)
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
        internal var connected: StopwatchService? = null
            private set
        private val _status = kotlinx.coroutines.flow.MutableStateFlow("")
        internal val status: kotlinx.coroutines.flow.StateFlow<String> = _status
        internal fun publish(ctx: Context, what: String, toast: Boolean = true) {
            _status.value = what
            if (toast) Toast.makeText(ctx.applicationContext, what, Toast.LENGTH_LONG).show()
        }
    }
}
