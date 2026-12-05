package com.nick.screenpilot

import java.nio.ByteBuffer
import kotlin.math.min

/**
 * Placeholder detector, NOT an enemy classifier or actual trained AI.
 * Returns a weighted centroid of saturated red pixels from a sampled buffer.
 */
object RedRegionDetector {
    fun detect(
        data: ByteBuffer, width: Int, height: Int, rowStride: Int,
        pixelStride: Int, step: Int = 6
    ): RedSignal? {
        if (width < 12 || height < 12 || pixelStride < 3 || rowStride <= 0) return null
        var xSum = 0L; var ySum = 0L; var hits = 0
        val left = width / 8; val right = width * 7 / 8
        val top = height / 9; val bottom = height * 7 / 9
        val stride = step.coerceAtLeast(1)
        for (y in top until bottom step stride) {
            for (x in left until right step stride) {
                val pos = y * rowStride + x * pixelStride
                if (pos + 2 >= data.limit()) continue
                val r = data.get(pos).toInt() and 255
                val g = data.get(pos + 1).toInt() and 255
                val b = data.get(pos + 2).toInt() and 255
                if (r > 180 && r > g + 80 && r > b + 65) {
                    hits++; xSum += x; ySum += y
                }
            }
        }
        if (hits < 8) return null
        return RedSignal(
            x = (xSum.toFloat() / hits / width).coerceIn(0f, 1f),
            y = (ySum.toFloat() / hits / height).coerceIn(0f, 1f),
            signal = min(1f, hits / 90f), count = hits
        )
    }
}
