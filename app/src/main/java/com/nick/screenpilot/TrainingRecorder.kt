package com.nick.screenpilot

import android.content.Context
import android.graphics.Bitmap
import android.media.Image
import android.os.SystemClock
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Stores local screenshots and weak heuristic annotations, NOT enemy labels. */
object TrainingRecorder {
    private var lastSaveAt = 0L
    @Synchronized fun capture(context: Context, image: Image, red: RedSignal?) {
        if (!RuntimeState.recording.value) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastSaveAt < 5000L) return
        lastSaveAt = now
        val plane = image.planes.firstOrNull() ?: return
        val w = image.width; val h = image.height
        val data = plane.buffer
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val offset = y * plane.rowStride + x * plane.pixelStride
                if (offset + 2 >= data.limit()) continue
                val r = data.get(offset).toInt() and 255
                val g = data.get(offset + 1).toInt() and 255
                val b = data.get(offset + 2).toInt() and 255
                pixels[y * w + x] = (255 shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        val bmp = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        val folder = File(context.filesDir, "samples").apply { mkdirs() }
        val label = System.currentTimeMillis().toString()
        FileOutputStream(File(folder, label + ".jpg")).use { bmp.compress(Bitmap.CompressFormat.JPEG, 72, it) }
        bmp.recycle()
        val meta = JSONObject().put("timestamp", label)
            .put("annotation_type", "weak_heuristic_red_pixels_not_enemy_ground_truth")
        if (red != null) meta.put("red_x", red.x).put("red_y", red.y).put("signal", red.signal)
        File(folder, label + ".json").writeText(meta.toString())
        RuntimeState.samples.value = (folder.listFiles()?.size ?: 0) / 2
    }

    fun exportToCache(context: Context): File {
        val source = File(context.filesDir, "samples")
        val folder = File(context.cacheDir, "exports").apply { mkdirs() }
        val target = File(folder, "ScreenPilot-samples.zip")
        ZipOutputStream(FileOutputStream(target)).use { zip ->
            source.listFiles()?.filter { it.isFile }?.sortedBy { it.name }?.forEach { file ->
                zip.putNextEntry(ZipEntry(file.name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return target
    }
}
