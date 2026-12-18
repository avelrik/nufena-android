package com.nufena.app

import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.os.Looper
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
    private val main = Handler(Looper.getMainLooper())
    private val ops by lazy { getSystemService(AppOpsManager::class.java) }
    private var stopping = false
    private val watch = AppOpsManager.OnOpChangedListener { _, pkg ->
        if (pkg == packageName) main.post { checkOverlay() }
    }
    private val tick = object : Runnable {
        override fun run() {
            if (!checkOverlay()) return
            main.postDelayed(this, 1000)
        }
    }
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || !DevicePermissionGate.granted(this, DeviceAction.SHOW_FLOATING_CONTROL)) {
            stopOverlay()
            return START_NOT_STICKY
        }
        if (bubble != null) return START_NOT_STICKY
        windows = getSystemService(WindowManager::class.java)
        _failure.value = ""
        startForeground(81, notification())
        if (!runCatching { addBubble() }.isSuccess) {
            _failure.value = "Android wouldn't show the floating control. The in-app stopwatch still works."
            stopOverlay()
        } else {
            runCatching { ops.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, watch) }
            main.postDelayed(tick, 1000)
        }
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Nufena floating control", NotificationManager.IMPORTANCE_LOW))
            Notification.Builder(this, CHANNEL)
        } else Notification.Builder(this)
        return builder.setSmallIcon(android.R.drawable.ic_menu_compass).setContentTitle("Nufena floating control")
            .setContentText("To turn it off, tap × on the pill or use Nufena Settings.")
            .setOngoing(true).build()
    }

    private fun checkOverlay(): Boolean {
        if (stopping) return false
        if (!DevicePermissionGate.granted(this, DeviceAction.SHOW_FLOATING_CONTROL) || bubble?.isAttachedToWindow != true) {
            stopOverlay()
            return false
        }
        return true
    }

    private fun stopOverlay() {
        stopping = true
        _active.value = false
        main.removeCallbacks(tick)
        bubble?.let { runCatching { windows.removeView(it) } }
        bubble = null
        stopSelf()
    }

    private fun addBubble() {
        val p = WindowManager.LayoutParams(dp(108), dp(48),
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else legacyWindow(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = dp(8)
            y = 0
            title = "Nufena floating control"
        }
        val threshold = ViewConfiguration.get(this).scaledTouchSlop
        val view = object : LinearLayout(this) {
            private var downY = 0f
            private var offset = 0
            private var dragging = false

            private fun begin(event: MotionEvent) {
                downY = event.rawY
                offset = p.y
                dragging = false
            }

            private fun move(event: MotionEvent): Boolean {
                val dy = event.rawY - downY
                if (!dragging && abs(dy) <= threshold) return false
                dragging = true
                val limit = (resources.displayMetrics.heightPixels / 2 - dp(112)).coerceAtLeast(0)
                p.y = (offset + dy.toInt()).coerceIn(-limit, limit)
                runCatching { windows.updateViewLayout(this, p) }
                return true
            }

            // Keep an ordinary down/up on N or × as a child click; steal only a real drag.
            override fun onInterceptTouchEvent(event: MotionEvent): Boolean = when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { begin(event); false }
                MotionEvent.ACTION_MOVE -> move(event)
                else -> dragging
            }

            // The gap and pill surface own their own touches, so both are drag handles too.
            override fun onTouchEvent(event: MotionEvent): Boolean = when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { begin(event); true }
                MotionEvent.ACTION_MOVE -> { move(event); true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { dragging = false; true }
                else -> true
            }
        }.apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply { setColor(0xFFEE9B00.toInt()); cornerRadius = dp(24).toFloat() }
        }
        view.addView(control("N", "Open Nufena quick action") { openAction() }, LinearLayout.LayoutParams(dp(48), dp(48)))
        view.addView(View(this).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(dp(12), dp(48)))
        view.addView(control("×", "Close Nufena floating control") { stopOverlay() }, LinearLayout.LayoutParams(dp(48), dp(48)))
        bubble = view
        current = this
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (!stopping && DevicePermissionGate.granted(this@QuickBubbleService, DeviceAction.SHOW_FLOATING_CONTROL)) _active.value = true
            }
            override fun onViewDetachedFromWindow(v: View) {
                _active.value = false
                if (!stopping) main.post { stopOverlay() }
            }
        })
        windows.addView(view, p)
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
            DeviceActionService.publish(this, "Android blocked the quick action window. Open Nufena to continue.")
        }
    }

    override fun onDestroy() {
        stopping = true
        main.removeCallbacksAndMessages(null)
        runCatching { ops.stopWatchingMode(watch) }
        bubble?.let { runCatching { windows.removeView(it) } }
        bubble = null
        if (current === this) {
            current = null
            _active.value = false
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun legacyWindow() = WindowManager.LayoutParams.TYPE_PHONE
    private fun dp(value: Int) = (value * resources.displayMetrics.density + .5f).toInt()
    companion object {
        private var current: QuickBubbleService? = null
        private val _active = kotlinx.coroutines.flow.MutableStateFlow(false)
        internal val active: kotlinx.coroutines.flow.StateFlow<Boolean> = _active
        private val _failure = kotlinx.coroutines.flow.MutableStateFlow("")
        internal val failure: kotlinx.coroutines.flow.StateFlow<String> = _failure
        internal fun recheck() {
            val service = current ?: return
            // Activity resume can race the initial WindowManager attachment. Reject a lost grant
            // immediately, but let the attach callback and watchdog settle a new window.
            if (!DevicePermissionGate.granted(service, DeviceAction.SHOW_FLOATING_CONTROL) ||
                (_active.value && service.bubble?.isAttachedToWindow != true)) service.stopOverlay()
        }
        internal fun quickActionForeground(visible: Boolean) { current?.showShortcut(!visible) }
        private const val CHANNEL = "nufena_quick_bubble"
        private const val STOP = "com.nufena.app.stop_quick_bubble"
    }
}
