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
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView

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
    private var overlay: TextView? = null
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
                        if (capturedAspect > 0f && kotlin.math.abs(newAspect - capturedAspect) > 0.15f) {
                            RuntimeState.disarm()
                            RuntimeState.status.value = "Content resized: restart capture and recalibrate"
                        }
                    }
                }
            }, Handler(Looper.getMainLooper()))
            openCapture()
            active = true
            RuntimeState.status.value = "Observing screen"
            showStopOverlayIfAllowed()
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
        reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        workThread = HandlerThread("ScreenPilotVision").apply { start() }
        workHandler = Handler(workThread!!.looper)
        reader?.setOnImageAvailableListener({ source ->
            val frame = try { source.acquireLatestImage() } catch (_: Exception) { null }
            if (frame != null) try {
                val p = frame.planes.first()
                val red = RedRegionDetector.detect(p.buffer, frame.width, frame.height, p.rowStride, p.pixelStride)
                RuntimeState.frames.value += 1
                RuntimeState.detection.value = red
                AgentEngine.onFrame(red)
                if (RuntimeState.recording.value) TrainingRecorder.capture(this, frame, red)
            } catch (e: Exception) {
                RuntimeState.status.value = "Frame issue: " + e.javaClass.simpleName
            } finally { frame.close() }
        }, workHandler)
        virtualDisplay = projection?.createVirtualDisplay("ScreenPilotFrame",
            w, h, dm.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader!!.surface, null, workHandler)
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

    private fun showStopOverlayIfAllowed() {
        if (!Settings.canDrawOverlays(this)) return
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val view = TextView(this).apply {
            text = "■ STOP AI"
            textSize = 14f
            setTextColor(android.graphics.Color.WHITE)
            setBackgroundColor(android.graphics.Color.rgb(24, 94, 150))
            setPadding(20, 14, 20, 14)
            setOnClickListener { shutdown(); stopSelf() }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.END; x = 24; y = 100 }
        try { wm.addView(view, params); overlay = view } catch (_: Exception) { overlay = null }
    }

    private fun shutdown() {
        if (isStopping) return
        isStopping = true
        active = false
        RuntimeState.disarm()
        RuntimeState.recording.value = false
        RuntimeState.status.value = "Stopped"
        if (overlay != null) {
            try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(overlay) }
            catch (_: Exception) { }
            overlay = null
        }
        try { reader?.setOnImageAvailableListener(null, null) } catch (_: Exception) { }
        virtualDisplay?.release(); virtualDisplay = null
        reader?.close(); reader = null
        projection?.stop(); projection = null
        workThread?.quitSafely(); workThread = null
    }

    override fun onDestroy() { shutdown(); super.onDestroy() }
}
