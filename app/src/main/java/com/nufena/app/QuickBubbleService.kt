package com.nufena.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/** A visible local shortcut. It never inspects the app underneath or sends input itself. */
class QuickBubbleService : Service() {
    private var bubble: View? = null
    private lateinit var windows: WindowManager
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || !DevicePermissionGate.granted(this, DeviceAction.SHOW_FLOATING_CONTROL)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (bubble != null) return START_NOT_STICKY
        windows = getSystemService(WindowManager::class.java)
        startForeground(81, notification())
        if (!runCatching { addBubble() }.isSuccess) {
            StopwatchService.publish(this, "Android wouldn't show the floating control.", false)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Nufena floating control", NotificationManager.IMPORTANCE_LOW))
            Notification.Builder(this, CHANNEL)
        } else Notification.Builder(this)
        val dismiss = PendingIntent.getService(this, 81,
            Intent(this, QuickBubbleService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return builder.setSmallIcon(android.R.drawable.ic_menu_compass).setContentTitle("Nufena floating control is on")
            .setContentText("Tap the floating × or Stop to turn it off.").setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop", dismiss).build()).build()
    }

    private fun addBubble() {
        val p = WindowManager.LayoutParams(dp(96), dp(48),
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else legacyWindow(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = dp(8)
            y = 0
            title = "Nufena floating control"
        }
        val view = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply { setColor(0xFFEE9B00.toInt()); cornerRadius = dp(24).toFloat() }
        }
        val open = control("N", "Open Nufena quick action") { openAction() }
        view.addView(open, LinearLayout.LayoutParams(dp(48), dp(48)))
        view.addView(control("×", "Close Nufena floating control") { stopSelf() }, LinearLayout.LayoutParams(dp(48), dp(48)))
        var downX = 0f
        var downY = 0f
        var offset = 0
        var dragged = false
        val threshold = ViewConfiguration.get(this).scaledTouchSlop
        open.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; offset = p.y; dragged = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dy = e.rawY - downY
                    if (abs(dy) > threshold || abs(e.rawX - downX) > threshold) dragged = true
                    if (dragged) {
                        val limit = (resources.displayMetrics.heightPixels / 2 - dp(112)).coerceAtLeast(0)
                        p.y = (offset + dy.toInt()).coerceIn(-limit, limit)
                        runCatching { windows.updateViewLayout(view, p) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> { if (!dragged) v.performClick(); true }
                MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }
        windows.addView(view, p)
        bubble = view
        current = this
    }

    private fun showShortcut(show: Boolean) {
        bubble?.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun control(label: String, description: String, tap: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 22f
        contentDescription = description
        gravity = Gravity.CENTER
        setTextColor(Color.rgb(26, 18, 0))
        isFocusable = true
        setOnClickListener { tap() }
    }

    private fun openAction() {
        try {
            startActivity(Intent(this, QuickActionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        } catch (_: RuntimeException) {
            StopwatchService.publish(this, "Android blocked the quick action window. Open Nufena to continue.")
        }
    }

    override fun onDestroy() {
        bubble?.let { runCatching { windows.removeView(it) } }
        bubble = null
        if (current === this) current = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun legacyWindow() = WindowManager.LayoutParams.TYPE_PHONE
    private fun dp(value: Int) = (value * resources.displayMetrics.density + .5f).toInt()
    companion object {
        private var current: QuickBubbleService? = null
        internal fun quickActionForeground(visible: Boolean) { current?.showShortcut(!visible) }
        private const val CHANNEL = "nufena_quick_bubble"
        private const val STOP = "com.nufena.app.stop_quick_bubble"
    }
}
