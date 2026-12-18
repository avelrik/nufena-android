package com.nufena.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.nufena.app.QuickBubbleService

@Composable
internal fun BubblePilot() {
    val ctx = LocalContext.current
    var notice by remember { mutableStateOf("") }
    val start: () -> Unit = {
        if (Settings.canDrawOverlays(ctx)) {
            notice = runCatching {
                ContextCompat.startForegroundService(ctx, Intent(ctx, QuickBubbleService::class.java))
                "Use N to open the shortcut. Tap × to turn it off."
            }.getOrElse { "Android wouldn't start the floating control. The in-app stopwatch still works." }
        } else notice = "Floating access wasn't enabled. The in-app stopwatch still works."
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { start() }
    Column(Modifier.padding(top = 18.dp)) {
        Text("Floating control", style = MaterialTheme.typography.titleMedium)
        Text("Show a small shortcut over other apps. Tap N to type an action or × to stop it. Android only asks for this access when you turn it on.", Modifier.padding(top = 6.dp))
        Button(onClick = {
            if (Settings.canDrawOverlays(ctx)) start() else runCatching {
                request.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
            }.onFailure { notice = "Android couldn't open floating access settings. The in-app stopwatch still works." }
        }, modifier = Modifier.padding(top = 8.dp)) { Text("Turn on floating control") }
        TextButton(onClick = {
            ctx.stopService(Intent(ctx, QuickBubbleService::class.java))
            notice = "Floating control is off."
        }) { Text("Turn it off") }
        if (notice.isNotBlank()) Text(notice, color = SecondaryInk)
    }
}
