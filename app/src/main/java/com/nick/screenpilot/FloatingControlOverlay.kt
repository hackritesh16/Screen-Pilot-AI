package com.nick.screenpilot

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Small draggable floating launcher. Tap SP to expand, then arm/disarm
 * or stop. Screen recording still needs the user to consent inside the app.
 * Visibility is limited to an active observation session.
 */
class FloatingControlOverlay(
    private val context: Context,
    private val onStop: () -> Unit
) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private val root = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(4), dp(4), dp(4), dp(4))
        background = rounded(Color.rgb(15, 38, 66), 24)
    }
    private val logo = label("◎ SP", Color.WHITE, Color.rgb(21, 114, 165))
    private val controls = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.GONE
    }
    private val toggle = label("AI OFF", Color.WHITE, Color.rgb(90, 101, 122))
    private val detail = TextView(context).apply {
        text = "RED\nONLY"
        setTextColor(Color.rgb(220, 233, 248))
        textSize = 10f
        gravity = Gravity.CENTER
        setPadding(dp(5), 0, dp(5), 0)
    }
    private val stopButton = label("STOP", Color.WHITE, Color.rgb(167, 50, 75))
    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = dp(14)
        y = dp(130)
    }
    private var attached = false
    private var expanded = false

    private val refreshTask = object : Runnable {
        override fun run() {
            if (!attached) return
            val armed = RuntimeState.autoArmed.value
            toggle.text = if (armed) "AI ON" else "AI OFF"
            toggle.background = rounded(
                if (armed) Color.rgb(11, 127, 106) else Color.rgb(90, 101, 122), 18)
            detail.text = if (RuntimeState.detection.value != null) "RED\nFOUND" else "RED\nONLY"
            handler.postDelayed(this, 500L)
        }
    }

    init {
        root.addView(logo)
        controls.addView(detail)
        controls.addView(toggle)
        controls.addView(stopButton)
        root.addView(controls)

        logo.setOnTouchListener(object : View.OnTouchListener {
            private var downRawX = 0f
            private var downRawY = 0f
            private var originX = 0
            private var originY = 0
            private var dragging = false
            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downRawX = event.rawX
                        downRawY = event.rawY
                        originX = params.x
                        originY = params.y
                        dragging = false
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downRawX
                        val dy = event.rawY - downRawY
                        if (abs(dx) > dp(7) || abs(dy) > dp(7)) dragging = true
                        if (dragging) {
                            params.x = (originX + dx.roundToInt()).coerceIn(0, maxX())
                            params.y = (originY + dy.roundToInt()).coerceIn(0, maxY())
                            updatePosition()
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!dragging) {
                            v.performClick()
                            setExpanded(!expanded)
                        }
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> return true
                }
                return false
            }
        })
        logo.setOnClickListener { setExpanded(!expanded) }
        toggle.setOnClickListener {
            if (RuntimeState.autoArmed.value) {
                RuntimeState.disarm()
            } else if (ScreenCaptureService.active &&
                TouchAccessibilityService.instance != null) {
                RuntimeState.autoArmed.value = true
                RuntimeState.status.value = "Experimental RED-only gestures ON"
            } else {
                RuntimeState.status.value = "Start capture and enable Accessibility first"
                detail.text = "NO\nACCESS"
            }
            refreshTask.run()
        }
        stopButton.setOnClickListener {
            RuntimeState.disarm()
            onStop()
        }
    }

    fun show() {
        if (attached || !Settings.canDrawOverlays(context)) return
        try {
            wm.addView(root, params)
            attached = true
            handler.post(refreshTask)
        } catch (_: Exception) {
            RuntimeState.status.value = "Could not show floating control (overlay permission)"
        }
    }

    fun dismiss() {
        attached = false
        handler.removeCallbacks(refreshTask)
        try { wm.removeView(root) } catch (_: Exception) { }
    }

    private fun setExpanded(open: Boolean) {
        expanded = open
        controls.visibility = if (open) View.VISIBLE else View.GONE
        if (open) params.x = params.x.coerceIn(0, maxX())
        updatePosition()
    }

    private fun maxX(): Int {
        val screenW = context.resources.displayMetrics.widthPixels
        // Keep the full expanded panel accessible when opened on the right edge.
        val panelW = if (expanded) dp(275) else dp(72)
        return (screenW - panelW).coerceAtLeast(0)
    }
    private fun maxY() = (context.resources.displayMetrics.heightPixels - dp(90)).coerceAtLeast(0)
    private fun updatePosition() {
        if (attached) try { wm.updateViewLayout(root, params) } catch (_: Exception) { }
    }
    private fun label(text: String, color: Int, backgroundColor: Int) = TextView(context).apply {
        this.text = text
        textSize = 12f
        setTextColor(color)
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = rounded(backgroundColor, 18)
    }
    private fun rounded(color: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
        setStroke(dp(1), Color.rgb(82, 171, 207))
    }
    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).roundToInt()
}
