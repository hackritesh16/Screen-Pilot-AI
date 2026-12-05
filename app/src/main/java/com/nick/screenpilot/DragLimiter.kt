package com.nick.screenpilot

import android.content.Context
import kotlin.math.roundToInt

/** Learns manual finger travel only. Does not detect heads or game sensitivity. */
class DragLimiter(context: Context) {
    private val prefs = context.getSharedPreferences("screenpilot_drag", Context.MODE_PRIVATE)
    private val recent = mutableListOf<Float>()
    var count = prefs.getInt("count", 0)
        private set
    var limitDp = prefs.getFloat("limit_dp", 88f)
        private set

    init {
        RuntimeState.trainingCount.value = count
        RuntimeState.dragLimitDp.value = limitDp
    }

    fun observe(distanceDp: Float) {
        if (count >= 5 || distanceDp !in 15f..300f) return
        recent.add(distanceDp)
        count++
        limitDp = DragMath.median(recent).coerceIn(25f, 200f)
        prefs.edit().putInt("count", count).putFloat("limit_dp", limitDp).apply()
        RuntimeState.trainingCount.value = count
        RuntimeState.dragLimitDp.value = limitDp
    }

    fun cap(distancePx: Float, density: Float) =
        DragMath.cap(distancePx, limitDp * density)

    fun reset() {
        count = 0
        limitDp = 88f
        recent.clear()
        prefs.edit().clear().apply()
        RuntimeState.trainingCount.value = 0
        RuntimeState.dragLimitDp.value = limitDp
    }
}

object DragMath {
    fun median(input: List<Float>): Float {
        if (input.isEmpty()) return 0f
        val sorted = input.sorted()
        val m = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[m] else (sorted[m - 1] + sorted[m]) / 2f
    }
    fun cap(distance: Float, maximum: Float): Float =
        distance.coerceAtLeast(0f).coerceAtMost(maximum.coerceAtLeast(0f))
}
