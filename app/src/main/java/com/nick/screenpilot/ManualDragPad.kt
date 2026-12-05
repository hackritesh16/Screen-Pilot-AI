package com.nick.screenpilot

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Captures manual drags ONLY inside its own overlay, then replays a
 * bounded drag to the game after finger-up. This cannot stop a touch
 * already going directly to Free Fire, and it is not real-time aiming.
 */
class ManualDragPad(private val context: Context) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private val prefs = context.getSharedPreferences("screenpilot_drag", Context.MODE_PRIVATE)
    val limiter = DragLimiter(context)
    private val boxSize = dp(92)
    private var added = false
    private var replaying = false
    private var screenWidth = 1
    private var screenHeight = 1
    private var fingerStartX = 0f
    private var fingerStartY = 0f
    private var fingerDownAt = 0L
    private var originX = 0
    private var originY = 0
    var moveMode = false
        set(value) {
            field = value
            surface.text = if (value) "MOVE\nPAD" else "DRAG\nPAD"
        }

    private val surface = TextView(context).apply {
        text = "DRAG\nPAD"
        textSize = 11f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            setColor(Color.argb(190, 23, 89, 130))
            setStroke(dp(2), Color.rgb(124, 235, 255))
            cornerRadius = dp(46).toFloat()
        }
    }
    private val params = WindowManager.LayoutParams(
        boxSize, boxSize, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }

    init {
        updateSize()
        RuntimeState.fireX = prefs.getFloat("fire_x", .85f)
        RuntimeState.fireY = prefs.getFloat("fire_y", .72f)
        surface.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    fingerStartX = e.rawX; fingerStartY = e.rawY
                    fingerDownAt = e.eventTime
                    originX = params.x; originY = params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (moveMode) {
                        params.x = (originX + (e.rawX - fingerStartX).roundToInt())
                            .coerceIn(0, (screenWidth - boxSize).coerceAtLeast(0))
                        params.y = (originY + (e.rawY - fingerStartY).roundToInt())
                            .coerceIn(0, (screenHeight - boxSize).coerceAtLeast(0))
                        if (added) try { wm.updateViewLayout(surface, params) }
                        catch (_: Exception) { }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moveMode) savePosition()
                    else replay(fingerStartY - e.rawY, e.rawX - fingerStartX,
                        e.eventTime - fingerDownAt)
                    true
                }
                MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }
    }

    fun show() {
        if (added || replaying) return
        updateSize()
        place()
        try { wm.addView(surface, params); added = true }
        catch (e: Exception) { RuntimeState.status.value = "Drag pad: " + e.message }
    }

    fun hide() {
        if (!added) return
        added = false
        try { wm.removeViewImmediate(surface) } catch (_: Exception) { }
    }

    fun checkRotation() {
        val w = screenWidth; val h = screenHeight
        updateSize()
        if (w != screenWidth || h != screenHeight) {
            place()
            if (added) try { wm.updateViewLayout(surface, params) }
            catch (_: Exception) { }
        }
    }

    private fun replay(upDistance: Float, dx: Float, heldMillis: Long) {
        if (!RuntimeState.autoArmed.value || replaying) return
        val service = TouchAccessibilityService.instance ?: run {
            RuntimeState.status.value = "Accessibility permission required"; return
        }
        val density = context.resources.displayMetrics.density
        val amount = upDistance.coerceAtLeast(0f)
        if (amount >= dp(15) && limiter.count < 5) {
            limiter.observe(amount / density)
            RuntimeState.status.value = "Learning manual drag " + limiter.count + "/5"
        }
        val maxUp = limiter.cap(amount, density)
        val x1 = params.x + boxSize / 2f
        val y1 = params.y + boxSize / 2f
        val x2 = (x1 + dx.coerceIn(-dp(50).toFloat(), dp(50).toFloat()))
            .coerceIn(1f, (screenWidth - 2).toFloat().coerceAtLeast(1f))
        val y2 = (y1 - maxUp)
            .coerceIn(1f, (screenHeight - 2).toFloat().coerceAtLeast(1f))
        replaying = true
        hide() // Gesture would otherwise hit this overlay again.
        service.relaySwipe(x1, y1, x2, y2, heldMillis.coerceIn(90L, 400L)) { ok ->
            replaying = false
            RuntimeState.lastGesture.value = if (ok) "Bounded drag dispatched" else "Gesture blocked"
            if (RuntimeState.autoArmed.value) show()
        }
        handler.postDelayed({
            if (replaying) {
                replaying = false
                if (RuntimeState.autoArmed.value) show()
            }
        }, 1000L)
    }

    private fun savePosition() {
        RuntimeState.fireX = ((params.x + boxSize / 2f) / screenWidth).coerceIn(.01f, .99f)
        RuntimeState.fireY = ((params.y + boxSize / 2f) / screenHeight).coerceIn(.01f, .99f)
        prefs.edit().putFloat("fire_x", RuntimeState.fireX)
            .putFloat("fire_y", RuntimeState.fireY).apply()
        RuntimeState.status.value = "Fire button position saved"
    }

    private fun place() {
        params.x = (screenWidth * RuntimeState.fireX - boxSize / 2f).roundToInt()
            .coerceIn(0, (screenWidth - boxSize).coerceAtLeast(0))
        params.y = (screenHeight * RuntimeState.fireY - boxSize / 2f).roundToInt()
            .coerceIn(0, (screenHeight - boxSize).coerceAtLeast(0))
    }

    @Suppress("DEPRECATION")
    private fun updateSize() {
        val point = Point()
        wm.defaultDisplay.getRealSize(point)
        screenWidth = point.x.coerceAtLeast(1)
        screenHeight = point.y.coerceAtLeast(1)
    }

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()
}
