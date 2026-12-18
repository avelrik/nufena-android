package com.nufena.app.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nufena.app.DeviceAction
import com.nufena.app.DeviceActionService
import com.nufena.app.DevicePermissionGate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * The phone-actions panel. Every button here says what it is about to do in the same sentence the
 * service receives, so what the person reads and what the phone does are the same thing.
 */
@Composable
internal fun PhoneActionsPilot(showOutcome: Boolean = true) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by DeviceActionService.status.collectAsState()
    var explain by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var result by remember { mutableStateOf("") }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val then = pending
        pending = null
        if (then != null) {
            scope.launch {
                // Settings result codes are not permission results. Check the service Android enabled.
                repeat(8) {
                    if (DevicePermissionGate.granted(context, DeviceAction.PHONE_ACTION) && DeviceActionService.connected == null) delay(175)
                }
                then()
            }
        }
    }
    // Ask for the switch at the moment a step needs it, never before.
    fun need(action: () -> Unit) {
        if (DevicePermissionGate.granted(context, DeviceAction.PHONE_ACTION) && DeviceActionService.connected != null) {
            action()
            return
        }
        pending = action
        explain = "PHONE"
    }
    fun run(op: String, args: JSONObject, say: String) {
        val svc = DeviceActionService.connected
        if (svc == null) {
            result = "The phone-actions switch is off, so nothing happened."
            return
        }
        result = ""
        svc.submit(op, args, say) { out -> result = describe(out) }
    }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 18.dp)) {
        Text("Phone actions", style = MaterialTheme.typography.titleMedium, color = Ink)
        Text("Nufena can look at the screen and do one thing at a time: open an app, tap something by name, type into a field, scroll, go back or home. Each step is said before it happens, and a step it cannot do exactly is not done at all.",
            modifier = Modifier.padding(top = 6.dp), color = SecondaryInk)

        var app by remember { mutableStateOf("Chrome") }
        var target by remember { mutableStateOf("") }
        var typing by remember { mutableStateOf("") }

        OutlinedTextField(value = app, onValueChange = { if (it.length <= 40) app = it }, singleLine = true,
            label = { Text("App") }, modifier = Modifier.padding(top = 12.dp))
        Button(onClick = { need { run("open", JSONObject().put("app", app), "Opening " + app + ".") } },
            modifier = Modifier.padding(top = 6.dp)) { Text("Open app") }

        Button(onClick = { need { run("read", JSONObject(), "Looking at the screen.") } },
            modifier = Modifier.padding(top = 6.dp)) { Text("Read the screen") }

        OutlinedTextField(value = target, onValueChange = { if (it.length <= 60) target = it }, singleLine = true,
            label = { Text("Tap something by its name") }, modifier = Modifier.padding(top = 12.dp))
        Button(onClick = { need { run("tap", JSONObject().put("target", target), "Tapping " + target + ".") } },
            modifier = Modifier.padding(top = 6.dp)) { Text("Tap it") }

        OutlinedTextField(value = typing, onValueChange = { if (it.length <= 200) typing = it }, singleLine = true,
            label = { Text("Type this into the field") }, modifier = Modifier.padding(top = 12.dp))
        Button(onClick = { need { run("type", JSONObject().put("text", typing), "Typing that into the field.") } },
            modifier = Modifier.padding(top = 6.dp)) { Text("Type it") }

        Row(Modifier.padding(top = 6.dp)) {
            Button(onClick = { need { run("swipe", JSONObject().put("direction", "up"), "Scrolling down the page.") } }) { Text("Scroll down") }
            TextButton(onClick = { need { run("swipe", JSONObject().put("direction", "down"), "Scrolling back up.") } }) { Text("Scroll up") }
        }
        Row {
            Button(onClick = { need { run("back", JSONObject(), "Going back.") } }) { Text("Back") }
            TextButton(onClick = { need { run("home", JSONObject(), "Going to the home screen.") } }) { Text("Home") }
        }
        TextButton(onClick = { need { run("screenshot", JSONObject(), "Taking a picture of the screen.") } }) { Text("Take a picture of the screen") }

        if (showOutcome && status.isNotBlank()) Text(status, modifier = Modifier.padding(top = 8.dp), color = SecondaryInk)
        if (result.isNotBlank()) Text(result, modifier = Modifier.padding(top = 8.dp), color = Ink)

        StopwatchSection(need = { need(it) })
    }

    val why = explain
    if (why != null) AlertDialog(
        onDismissRequest = { explain = null; pending = null },
        title = { Text("Let Nufena do this on your phone?") },
        text = { Text("Android asks you to turn on Nufena phone actions in Accessibility settings. Nufena uses it to look at the screen and do the one thing you asked, when you ask. If you don't turn it on, Nufena can still answer and make files, but it cannot touch your phone.") },
        confirmButton = {
            TextButton(onClick = {
                explain = null
                runCatching {
                    settings.launch(checkNotNull(DevicePermissionGate.settingsFor(context, DeviceAction.PHONE_ACTION)))
                }.onFailure { pending = null }
            }) { Text("Open Accessibility settings") }
        },
        dismissButton = { TextButton(onClick = { explain = null; pending = null }) { Text("Not now") } },
    )
}

/** The stopwatch action that shipped in 2.2.0, kept exactly as it was proven. */
@Composable
internal fun StopwatchPilot(showOutcome: Boolean = true) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by DeviceActionService.status.collectAsState()
    var explain by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf(false) }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (pending) {
            pending = false
            scope.launch {
                repeat(8) {
                    if (DevicePermissionGate.granted(context, DeviceAction.START_STOPWATCH) && DeviceActionService.connected == null) delay(175)
                }
                openClock(context, allowPress = DevicePermissionGate.granted(context, DeviceAction.START_STOPWATCH))
            }
        }
    }
    Column(Modifier.padding(top = 18.dp)) {
        Text("Clock stopwatch", style = MaterialTheme.typography.titleMedium, color = Ink)
        Text("Open Clock and press Start on its stopwatch.",
            modifier = Modifier.padding(top = 6.dp), color = SecondaryInk)
        Button(onClick = {
            if (DevicePermissionGate.granted(context, DeviceAction.START_STOPWATCH) && DeviceActionService.connected != null) openClock(context, allowPress = true)
            else if (clockIntent(context) == null) DeviceActionService.publish(context, "I couldn't find a supported Clock app.", false)
            else explain = true
        }, enabled = !pending, modifier = Modifier.padding(top = 8.dp)) { Text("Start stopwatch") }
        if (showOutcome && status.isNotBlank()) Text(status, modifier = Modifier.padding(top = 8.dp), color = SecondaryInk)
    }
    if (explain) AlertDialog(
        onDismissRequest = { explain = false },
        title = { Text("Let Nufena press Start in Clock?") },
        text = { Text("Android asks you to turn on Nufena phone actions in Accessibility settings. Nufena uses this to find and press Start in Clock, only when you ask. If you don't turn it on, Nufena can open Clock without touching it.") },
        confirmButton = {
            TextButton(onClick = {
                explain = false
                pending = true
                runCatching { settings.launch(checkNotNull(DevicePermissionGate.settingsFor(context, DeviceAction.START_STOPWATCH))) }.onFailure {
                    pending = false
                    openClock(context, allowPress = false)
                }
            }) { Text("Open Accessibility settings") }
        },
        dismissButton = { TextButton(onClick = { explain = false; openClock(context, allowPress = false) }) { Text("Open Clock only") } },
    )
}

@Composable
private fun StopwatchSection(need: (() -> Unit) -> Unit) {
    val context = LocalContext.current
    var told by remember { mutableStateOf(false) }
    Column(Modifier.padding(top = 20.dp)) {
        Text("Clock stopwatch", style = MaterialTheme.typography.titleMedium, color = Ink)
        Text("Open Clock and press Start on its stopwatch.",
            modifier = Modifier.padding(top = 6.dp), color = SecondaryInk)
        Button(onClick = {
            need {
                if (clockIntent(context) == null) {
                    DeviceActionService.publish(context, "I couldn't find a supported Clock app.", false)
                } else {
                    told = true
                    openClock(context, allowPress = true)
                }
            }
        }, modifier = Modifier.padding(top = 8.dp)) { Text("Start stopwatch") }
        if (told) Text("Clock is opening.", modifier = Modifier.padding(top = 6.dp), color = SecondaryInk)
    }
}

private fun describe(out: JSONObject): String {
    if (!out.optBoolean("ok")) return out.optString("error").ifEmpty { "That step did not work." }
    return when (out.optString("op")) {
        "open" -> "Opened " + out.optString("app") + "."
        "read" -> {
            val items = out.optJSONArray("items")
            val labels = ArrayList<String>()
            if (items != null) for (i in 0 until items.length() && labels.size < 12) {
                val l = items.optJSONObject(i)?.optString("label").orEmpty()
                if (l.isNotEmpty()) labels.add(l)
            }
            "Screen: " + out.optString("package") + ". " + (items?.length() ?: 0) + " things on it: " + labels.joinToString(" | ")
        }
        "tap" -> "Tapped " + out.optString("target") + "."
        "type" -> "Typed into the field."
        "swipe" -> "Scrolled " + out.optString("direction") + "."
        "back" -> "Went back."
        "home" -> "Went to the home screen."
        "screenshot" -> "Saved a picture of the screen (" + (out.optLong("bytes") / 1024) + " KB)."
        else -> "Done."
    }
}

private fun clockIntent(ctx: Context) = DeviceActionService.CLOCKS.firstNotNullOfOrNull { pkg ->
    ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { pkg to it }
}

private fun openClock(ctx: Context, allowPress: Boolean) {
    val (pkg, intent) = clockIntent(ctx) ?: run {
        DeviceActionService.publish(ctx, "I couldn't find a supported Clock app.", false)
        return
    }
    val service = if (allowPress) DeviceActionService.connected else null
    val armed = service?.arm(pkg) == true
    try {
        ctx.startActivity(intent)
    } catch (_: android.content.ActivityNotFoundException) {
        if (armed) service?.abandon("Clock couldn't open.") else DeviceActionService.publish(ctx, "Clock couldn't open.", false)
        return
    } catch (_: SecurityException) {
        if (armed) service?.abandon("Android wouldn't open Clock.") else DeviceActionService.publish(ctx, "Android wouldn't open Clock.", false)
        return
    }
    if (!armed) {
        DeviceActionService.publish(ctx, if (!allowPress) checkNotNull(DeviceAction.START_STOPWATCH.blocked)
            else "I opened Clock, but couldn't start a new stopwatch action. The service may still be starting.")
    }
}
