package com.nick.screenpilot

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer

class RedRegionDetectorTest {
    @Test fun seesRedPatch() {
        val w = 120; val h = 90
        val buf = ByteBuffer.allocate(w * h * 4)
        for (y in 0 until h) for (x in 0 until w) {
            val p = (y * w + x) * 4
            if (x in 40..80 && y in 25..55) {
                buf.put(p, 255.toByte()); buf.put(p + 1, 10); buf.put(p + 2, 10)
            } else {
                buf.put(p, 20); buf.put(p + 1, 20); buf.put(p + 2, 20)
            }
            buf.put(p + 3, 255.toByte())
        }
        val found = requireNotNull(RedRegionDetector.detect(buf, w, h, w * 4, 4, 2))
        assertTrue(found.x in 0.4f..0.6f)
        assertTrue(found.y in 0.3f..0.6f)
    }
    @Test fun ignoresBlackScreen() {
        val w = 120; val h = 90
        assertNull(RedRegionDetector.detect(ByteBuffer.allocate(w * h * 4), w, h, w * 4, 4))
    }
}
