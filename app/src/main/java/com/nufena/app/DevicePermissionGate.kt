package com.nufena.app

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat

/** Closed list. Typed text and the worker cannot name a permission or open Settings. */
internal enum class DevicePermission { CLOCK_ACCESSIBILITY, FLOATING_CONTROL, NOTIFICATIONS, MICROPHONE, ONE_FILE, ONE_PHOTO }

internal enum class DeviceAction(
    val needs: DevicePermission?,
    val blocked: String? = null,
) {
    OPEN_CLOCK(null),
    START_STOPWATCH(DevicePermission.CLOCK_ACCESSIBILITY, "I opened Clock. I couldn't start the stopwatch because Accessibility wasn't enabled."),
    PHONE_ACTION(DevicePermission.CLOCK_ACCESSIBILITY, "I didn't touch anything, because the phone-actions switch wasn't on."),
    SHOW_FLOATING_CONTROL(DevicePermission.FLOATING_CONTROL, "Floating access wasn't enabled. The in-app stopwatch still works."),
    READ_MICROPHONE(DevicePermission.MICROPHONE, "Microphone access wasn't enabled. You can still type."),
    SEND_PROGRESS_NOTIFICATION(DevicePermission.NOTIFICATIONS, "Notifications weren't enabled. Progress is still available in Nufena."),
    CHOOSE_FILE(DevicePermission.ONE_FILE, "No file was selected. You can still send a question."),
    CHOOSE_PHOTO(DevicePermission.ONE_PHOTO, "No photo was selected. You can still send a question."),
}

internal object DevicePermissionGate {
    fun granted(ctx: Context, action: DeviceAction): Boolean = when (action.needs) {
        null -> true
        DevicePermission.CLOCK_ACCESSIBILITY -> {
            val manager = ctx.getSystemService(AccessibilityManager::class.java)
            val target = ComponentName(ctx, DeviceActionService::class.java)
            manager?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)?.any { info ->
                val service = info.resolveInfo?.serviceInfo ?: return@any false
                ComponentName(service.packageName, service.name) == target
            } == true
        }
        DevicePermission.FLOATING_CONTROL -> Settings.canDrawOverlays(ctx)
        DevicePermission.NOTIFICATIONS -> Build.VERSION.SDK_INT < 33 || has(ctx, Manifest.permission.POST_NOTIFICATIONS)
        DevicePermission.MICROPHONE -> has(ctx, Manifest.permission.RECORD_AUDIO)
        // These are item-specific. Acceptance has to come from the current picker result, not a blanket grant.
        DevicePermission.ONE_FILE, DevicePermission.ONE_PHOTO -> false
    }

    fun settingsFor(ctx: Context, action: DeviceAction): Intent? = when (action.needs) {
        DevicePermission.CLOCK_ACCESSIBILITY -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        DevicePermission.FLOATING_CONTROL -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
        else -> null
    }

    private fun has(ctx: Context, permission: String) =
        ContextCompat.checkSelfPermission(ctx, permission) == PackageManager.PERMISSION_GRANTED
}
