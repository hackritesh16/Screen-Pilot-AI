package com.nick.screenpilot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent

/** Enabled manually through Android Accessibility settings. */
class TouchAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    companion object {
        @Volatile var instance: TouchAccessibilityService? = null
            private set
    }

    override fun onServiceConnected() {
        instance = this
        RuntimeState.accessReady.value = true
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() { RuntimeState.disarm() }
    override fun onDestroy() {
        if (instance === this) instance = null
        RuntimeState.accessReady.value = false
        RuntimeState.disarm()
        super.onDestroy()
    }

    fun tap(xNormalized: Float, yNormalized: Float, auto: Boolean = false) {
        if (auto && !RuntimeState.autoArmed.value) return
        handler.post {
            if (auto && !RuntimeState.autoArmed.value) return@post
            val (x, y) = screenPoint(xNormalized, yNormalized)
            val path = Path().apply { moveTo(x, y) }
            dispatch("tap", GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, 65)).build())
        }
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 250, auto: Boolean = false) {
        if (auto && !RuntimeState.autoArmed.value) return
        handler.post {
            if (auto && !RuntimeState.autoArmed.value) return@post
            val (startX, startY) = screenPoint(x1, y1)
            val (endX, endY) = screenPoint(x2, y2)
            val path = Path().apply { moveTo(startX, startY); lineTo(endX, endY) }
            dispatch("swipe", GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs)).build())
        }
    }


    /** Replays a manually captured swipe after finger release; no live touch interception. */
    fun relaySwipe(
        x1: Float, y1: Float, x2: Float, y2: Float,
        duration: Long, completed: (Boolean) -> Unit
    ) {
        handler.post {
            if (!RuntimeState.autoArmed.value) {
                completed(false)
                return@post
            }
            val path = Path().apply {
                moveTo(x1, y1)
                if (kotlin.math.abs(x2 - x1) > 2f || kotlin.math.abs(y2 - y1) > 2f) {
                    lineTo(x2, y2)
                }
            }
            val gesture = GestureDescription.Builder().addStroke(
                GestureDescription.StrokeDescription(path, 0,
                    duration.coerceIn(65L, 450L))
            ).build()
            val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    completed(true)
                }
                override fun onCancelled(gestureDescription: GestureDescription?) {
                    completed(false)
                }
            }, handler)
            if (!accepted) completed(false)
        }
    }

    private fun dispatch(label: String, gesture: GestureDescription) {
        val ok = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                RuntimeState.lastGesture.value = label + " completed"
            }
            override fun onCancelled(gestureDescription: GestureDescription?) {
                RuntimeState.lastGesture.value = label + " cancelled"
            }
        }, handler)
        if (!ok) RuntimeState.lastGesture.value = label + " rejected by Android"
    }

    private fun screenPoint(nx: Float, ny: Float): Pair<Float, Float> {
        val dm = resources.displayMetrics
        return nx.coerceIn(0f, 1f) * dm.widthPixels to ny.coerceIn(0f, 1f) * dm.heightPixels
    }
}
