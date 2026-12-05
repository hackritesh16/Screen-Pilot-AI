package com.nick.screenpilot

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Point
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
 * Minimal floating controller for manual relay. No autonomous aiming,
 * enemy detection or automatic shots.
 */
class FloatingControlOverlay(
    private val context: Context,
    private val onStop: () -> Unit
) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private val pad = ManualDragPad(context)
    private val bar = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(3), dp(3), dp(3), dp(3))
        background = background(Color.rgb(11, 39, 65))
    }
    private val bubble = button("◎ SP", Color.rgb(17, 109, 153))
    private val controls = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        visibility = View.GONE
    }
    private val toggle = button("DRAG OFF", Color.rgb(86, 97, 116))
    private val move = button("MOVE PAD", Color.rgb(28, 82, 107))
    private val reset = button("RELEARN", Color.rgb(74, 73, 105))
    private val stop = button("STOP", Color.rgb(153, 41, 65))
    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(10); y = dp(75) }
    private var attached = false
    private var expanded = false
    private val update = object : Runnable {
        override fun run() {
            if (!attached) return
            refresh()
            handler.postDelayed(this, 650)
        }
    }

    init {
        bar.addView(bubble)
        controls.addView(toggle)
        controls.addView(move)
        controls.addView(reset)
        controls.addView(stop)
        bar.addView(controls)
        bubble.setOnTouchListener(object : View.OnTouchListener {
            private var sx = 0f
            private var sy = 0f
            private var px = 0
            private var py = 0
            private var moved = false
            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        sx = event.rawX; sy = event.rawY
                        px = params.x; py = params.y
                        moved = false; return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - sx; val dy = event.rawY - sy
                        if (abs(dx) > dp(8) || abs(dy) > dp(8)) moved = true
                        if (moved) {
                            val screen = screenSize()
                            params.x = (px + dx.roundToInt()).coerceIn(0,
                                (screen.x - dp(75)).coerceAtLeast(0))
                            params.y = (py + dy.roundToInt()).coerceIn(0,
                                (screen.y - dp(55)).coerceAtLeast(0))
                            try { wm.updateViewLayout(bar, params) } catch (_: Exception) {}
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) v.performClick()
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> return true
                }
                return false
            }
        })
        bubble.setOnClickListener {
            expanded = !expanded
            controls.visibility = if (expanded) View.VISIBLE else View.GONE
            if (expanded) params.x = params.x.coerceAtMost(
                (screenSize().x - dp(360)).coerceAtLeast(0))
            try { wm.updateViewLayout(bar, params) } catch (_: Exception) {}
        }
        toggle.setOnClickListener {
            if (RuntimeState.autoArmed.value) RuntimeState.disarm()
            else if (TouchAccessibilityService.instance != null && ScreenCaptureService.active) {
                RuntimeState.autoArmed.value = true
                RuntimeState.status.value = "Manual bounded drag enabled"
            } else RuntimeState.status.value = "Enable Accessibility and capture first"
            refresh()
        }
        move.setOnClickListener {
            pad.moveMode = !pad.moveMode
            RuntimeState.status.value = if (pad.moveMode)
                "Place round drag pad over the game fire button, then press DONE"
            else "Manual pad position saved"
            refresh()
        }
        reset.setOnClickListener {
            RuntimeState.disarm()
            pad.limiter.reset()
            RuntimeState.status.value = "Relearn: practice 5 manual drags in Training Ground"
            refresh()
        }
        stop.setOnClickListener {
            RuntimeState.disarm()
            onStop()
        }
    }

    fun show() {
        if (attached || !Settings.canDrawOverlays(context)) return
        try {
            wm.addView(bar, params)
            attached = true
            handler.post(update)
        } catch (e: Exception) { RuntimeState.status.value = "Overlay: " + e.message }
    }

    fun dismiss() {
        attached = false
        handler.removeCallbacks(update)
        pad.hide()
        try { wm.removeViewImmediate(bar) } catch (_: Exception) {}
    }

    fun onOrientationChanged() { pad.checkRotation() }

    private fun refresh() {
        val enabled = RuntimeState.autoArmed.value
        toggle.text = if (enabled) "DRAG ON" else "DRAG OFF"
        toggle.background = background(
            if (enabled) Color.rgb(18, 123, 100) else Color.rgb(86, 97, 116))
        move.text = if (pad.moveMode) "DONE" else "MOVE PAD"
        if (enabled) {
            pad.checkRotation()
            pad.show()
        } else pad.hide()
    }

    @Suppress("DEPRECATION")
    private fun screenSize(): Point {
        val point = Point()
        wm.defaultDisplay.getRealSize(point)
        return point
    }
    private fun button(value: String, fill: Int) = TextView(context).apply {
        text = value
        setTextColor(Color.WHITE)
        textSize = 11f
        gravity = Gravity.CENTER
        setPadding(dp(10), dp(10), dp(10), dp(10))
        background = background(fill)
    }
    private fun background(fill: Int) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(16).toFloat()
        setStroke(dp(1), Color.rgb(80, 174, 206))
    }
    private fun dp(value: Int) =
        (value * context.resources.displayMetrics.density).roundToInt()
}
