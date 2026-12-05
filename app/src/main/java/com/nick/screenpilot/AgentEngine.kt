package com.nick.screenpilot

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * Experimental heuristic control only. This cannot identify enemy players
 * and must not be described as reliable Free Fire automation.
 */
object AgentEngine {
    private var lastActionMs = 0L
    private var consecutiveRedFrames = 0
    private var emptyFrames = 0
    private val handler = Handler(Looper.getMainLooper())

    @Synchronized fun reset() {
        consecutiveRedFrames = 0
        emptyFrames = 0
        lastActionMs = 0
    }

    @Synchronized fun onFrame(red: RedSignal?) {
        if (!RuntimeState.autoArmed.value) return
        val svc = TouchAccessibilityService.instance ?: run { RuntimeState.disarm(); return }
        val now = SystemClock.elapsedRealtime()
        if (red != null && red.signal >= .15f) {
            consecutiveRedFrames++
            emptyFrames = 0
            if (consecutiveRedFrames >= 3 && now - lastActionMs >= 1500L) {
                lastActionMs = now
                val dx = ((red.x - 0.5f) * RuntimeState.sensitivity).coerceIn(-.15f, .15f)
                val dy = ((red.y - 0.5f) * RuntimeState.sensitivity).coerceIn(-.15f, .15f)
                svc.swipe(.50f, .50f, .50f + dx, .50f + dy, 240, auto = true)
                handler.postDelayed({
                    if (RuntimeState.autoArmed.value && TouchAccessibilityService.instance === svc) {
                        svc.tap(RuntimeState.fireX, RuntimeState.fireY, auto = true)
                    }
                }, 350)
            }
        } else {
            consecutiveRedFrames = 0
            emptyFrames++
            if (RuntimeState.exploratoryScan && emptyFrames >= 20 && now - lastActionMs >= 3500L) {
                lastActionMs = now
                emptyFrames = 0
                svc.swipe(.64f, .49f, .72f, .49f, 280, auto = true)
            }
        }
    }
}
