package com.nick.screenpilot

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.util.DisplayMetrics
import android.view.WindowManager

/** MediaProjection requires foreground service and fresh screen consent each session. */
class ScreenCaptureService : Service() {
    companion object {
        const val ACTION_START = "com.nick.screenpilot.START"
        const val ACTION_STOP = "com.nick.screenpilot.STOP"
        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_RESULT_DATA = "resultData"
        private const val CHANNEL = "screenpilot_capture"
        private const val NOTIFICATION_ID = 101
        @Volatile var active = false
    }

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var workThread: HandlerThread? = null
    private var workHandler: Handler? = null
    private var floating: FloatingControlOverlay? = null
    private var isStopping = false
    private var capturedAspect = 0f

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown(); stopSelf(); return START_NOT_STICKY
        }
        if (intent?.action != ACTION_START || active) return START_NOT_STICKY
        createChannel()
        startForeground(NOTIFICATION_ID, makeNotification())
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        @Suppress("DEPRECATION")
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= 33)
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        else intent.getParcelableExtra(EXTRA_RESULT_DATA)
        if (resultCode != Activity.RESULT_OK || resultData == null) {
            RuntimeState.status.value = "Capture permission missing"
            stopSelf(); return START_NOT_STICKY
        }
        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, resultData)
            projection?.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { shutdown(); stopSelf() }
                override fun onCapturedContentResize(width: Int, height: Int) {
                    if (active && width > 0 && height > 0) {
                        val newAspect = width.toFloat() / height
                        resizeCapture(width, height)
                        floating?.onOrientationChanged()
                        if (capturedAspect > 0f && kotlin.math.abs(newAspect - capturedAspect) > 0.15f) {
                            RuntimeState.disarm()
                            RuntimeState.status.value = "Rotation detected: check HUD calibration, then arm again"
                        }
                        capturedAspect = newAspect
                    }
                }
            }, Handler(Looper.getMainLooper()))
            openCapture()
            active = true
            RuntimeState.status.value = "Observing screen"
            floating = FloatingControlOverlay(this) { shutdown(); stopSelf() }
            floating?.show()
        } catch (e: Exception) {
            RuntimeState.status.value = "Capture error: " + e.javaClass.simpleName + ": " + e.message
            shutdown(); stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun openCapture() {
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(dm)
        capturedAspect = dm.widthPixels.toFloat() / dm.heightPixels
        val scale = (640f / dm.widthPixels).coerceAtMost(1f)
        val w = (dm.widthPixels * scale).toInt().coerceAtLeast(16)
        val h = (dm.heightPixels * scale).toInt().coerceAtLeast(16)
        workThread = HandlerThread("ScreenPilotVision").apply { start() }
        workHandler = Handler(workThread!!.looper)
        reader = makeReader(w, h)
        virtualDisplay = projection?.createVirtualDisplay("ScreenPilotFrame",
            w, h, dm.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader!!.surface, null, workHandler)
    }

    private fun makeReader(w: Int, h: Int): ImageReader {
        return ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2).also { source ->
            source.setOnImageAvailableListener({ input ->
                val frame = try { input.acquireLatestImage() } catch (_: Exception) { null }
                if (frame != null) try {
                    val p = frame.planes.first()
                    val red = RedRegionDetector.detect(
                        p.buffer, frame.width, frame.height, p.rowStride, p.pixelStride)
                    RuntimeState.frames.value += 1
                    RuntimeState.detection.value = red
                    // Observation only. No automatic firing or aiming from red pixels.
                    if (RuntimeState.recording.value) TrainingRecorder.capture(this, frame, red)
                } catch (e: Exception) {
                    RuntimeState.status.value = "Frame issue: " + e.javaClass.simpleName
                } finally { frame.close() }
            }, workHandler)
        }
    }

    /** Resize the existing virtual display on game landscape transitions (API 34+: a token
     * cannot call createVirtualDisplay twice). Disarm on rotation until HUD is rechecked. */
    private fun resizeCapture(contentW: Int, contentH: Int) {
        if (contentW < 16 || contentH < 16 || isStopping) return
        val scale = (640f / contentW).coerceAtMost(1f)
        val newW = (contentW * scale).toInt().coerceAtLeast(16)
        val newH = (contentH * scale).toInt().coerceAtLeast(16)
        if (reader?.width == newW && reader?.height == newH) return
        val existing = virtualDisplay ?: return
        try {
            val updated = makeReader(newW, newH)
            val old = reader
            reader = updated
            existing.resize(newW, newH, resources.displayMetrics.densityDpi)
            existing.surface = updated.surface
            old?.setOnImageAvailableListener(null, null)
            old?.close()
        } catch (e: Exception) {
            RuntimeState.disarm()
            RuntimeState.status.value = "Capture resize failed: " + e.message
        }
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(
            CHANNEL, "Active screen capture", NotificationManager.IMPORTANCE_LOW))
    }

    private fun makeNotification(): Notification {
        val stop = Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP)
        val pendingStop = PendingIntent.getService(this, 0, stop,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("ScreenPilot AI observing")
            .setContentText("Capture active — tap STOP to stop and disarm")
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "STOP", pendingStop).build())
            .build()
    }

    private fun shutdown() {
        if (isStopping) return
        isStopping = true
        active = false
        RuntimeState.disarm()
        RuntimeState.recording.value = false
        RuntimeState.status.value = "Stopped"
        floating?.dismiss()
        floating = null
        try { reader?.setOnImageAvailableListener(null, null) } catch (_: Exception) { }
        virtualDisplay?.release(); virtualDisplay = null
        reader?.close(); reader = null
        projection?.stop(); projection = null
        workThread?.quitSafely(); workThread = null
    }

    override fun onDestroy() { shutdown(); super.onDestroy() }
}
