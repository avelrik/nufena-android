package com.nufena.app.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import com.nufena.app.StopwatchService
import com.nufena.app.DeviceAction
import com.nufena.app.DevicePermissionGate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun StopwatchPilot(showOutcome: Boolean = true) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by StopwatchService.status.collectAsState()
    var explain by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf(false) }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (pending) {
            pending = false
            scope.launch {
                // Settings result codes are not permission results. Check the service Android actually enabled.
                repeat(8) {
                    if (DevicePermissionGate.granted(context, DeviceAction.START_STOPWATCH) && StopwatchService.connected == null) delay(175)
                }
                openClock(context, allowPress = DevicePermissionGate.granted(context, DeviceAction.START_STOPWATCH))
            }
        }
    }
    Column(Modifier.padding(top = 18.dp)) {
        Text("Clock stopwatch", style = MaterialTheme.typography.titleMedium, color = Ink)
        Text("Open Clock and press Start on its stopwatch. No other phone actions are available here.",
            modifier = Modifier.padding(top = 6.dp), color = SecondaryInk)
        Button(onClick = {
            if (DevicePermissionGate.granted(context, DeviceAction.START_STOPWATCH) && StopwatchService.connected != null) openClock(context, allowPress = true)
            else if (clockIntent(context) == null) StopwatchService.publish(context, "I couldn't find a supported Clock app.", false)
            else explain = true
        }, enabled = !pending, modifier = Modifier.padding(top = 8.dp)) { Text("Start stopwatch") }
        if (showOutcome && status.isNotBlank()) Text(status, modifier = Modifier.padding(top = 8.dp), color = SecondaryInk)
    }
    if (explain) AlertDialog(
        onDismissRequest = { explain = false },
        title = { Text("Let Nufena press Start in Clock?") },
        text = { Text("Android asks you to enable the Nufena stopwatch pilot in Accessibility settings. Nufena uses this to find and press Start in Clock, only when you ask. If you don't enable it, Nufena can open Clock without touching it.") },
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

private fun clockIntent(ctx: Context) = StopwatchService.CLOCKS.firstNotNullOfOrNull { pkg ->
    ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { pkg to it }
}

private fun openClock(ctx: Context, allowPress: Boolean) {
    val (pkg, intent) = clockIntent(ctx) ?: run {
        StopwatchService.publish(ctx, "I couldn't find a supported Clock app.", false)
        return
    }
    val service = if (allowPress) StopwatchService.connected else null
    val armed = service?.arm(pkg) == true
    try {
        ctx.startActivity(intent)
    } catch (_: android.content.ActivityNotFoundException) {
        if (armed) service?.abandon("Clock couldn't open.") else StopwatchService.publish(ctx, "Clock couldn't open.", false)
        return
    } catch (_: SecurityException) {
        if (armed) service?.abandon("Android wouldn't open Clock.") else StopwatchService.publish(ctx, "Android wouldn't open Clock.", false)
        return
    }
    if (!armed) {
        StopwatchService.publish(ctx, if (!allowPress) checkNotNull(DeviceAction.START_STOPWATCH.blocked)
            else "I opened Clock, but couldn't start a new stopwatch action. The service may still be starting.")
    }
}
