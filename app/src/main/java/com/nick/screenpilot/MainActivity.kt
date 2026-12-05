package com.nick.screenpilot

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** First session: Android requires overlay + Accessibility + screen-sharing consent. */
class MainActivity : ComponentActivity() {
    private val screenConsent =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK && result.data != null) {
                val i = Intent(this, ScreenCaptureService::class.java)
                    .setAction(ScreenCaptureService.ACTION_START)
                    .putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                    .putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, result.data)
                try { startForegroundService(i) }
                catch (e: Exception) { RuntimeState.status.value = "Start error: " + e.message }
            } else RuntimeState.status.value = "Screen consent declined"
        }

    private fun start() {
        if (TouchAccessibilityService.instance == null) {
            RuntimeState.status.value = "Enable ScreenPilot accessibility, then return"
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            RuntimeState.status.value = "Allow overlay once, then return"
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + packageName)))
            return
        }
        if (ScreenCaptureService.active) {
            RuntimeState.status.value = "Already observing — open the floating SP menu"
            return
        }
        val projection = getSystemService(Context.MEDIA_PROJECTION_SERVICE)
            as MediaProjectionManager
        val intent = if (Build.VERSION.SDK_INT >= 34)
            projection.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        else projection.createScreenCaptureIntent()
        screenConsent.launch(intent)
    }

    private fun stop() {
        RuntimeState.disarm()
        startService(Intent(this, ScreenCaptureService::class.java)
            .setAction(ScreenCaptureService.ACTION_STOP))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFF64D8FE), background = Color(0xFF050D1D))) {
                val status by RuntimeState.status.collectAsState()
                val count by RuntimeState.trainingCount.collectAsState()
                val limit by RuntimeState.dragLimitDp.collectAsState()
                val lastGesture by RuntimeState.lastGesture.collectAsState()

                Column(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(Color(0xFF0D2F4B),
                            Color(0xFF070E24), Color(0xFF030713))))
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("SCREENPILOT", style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Black, color = Color(0xFF73DEFF))
                    Spacer(Modifier.height(8.dp))
                    Text("MANUAL DRAG LAB", style = MaterialTheme.typography.titleMedium,
                        color = Color(0xFFA5B4DB))
                    Spacer(Modifier.height(32.dp))
                    Button(onClick = { start() }, modifier = Modifier.fillMaxWidth()
                        .height(64.dp), shape = RoundedCornerShape(20.dp)) {
                        Text("START SESSION", style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = { stop() }, modifier = Modifier.fillMaxWidth()) {
                        Text("STOP ALL")
                    }
                    Spacer(Modifier.height(22.dp))
                    Text(status, color = Color.White)
                    Spacer(Modifier.height(8.dp))
                    Text("Learning drags: " + count + "/5 | Learned cap: " +
                        "%.0f".format(limit) + " dp", color = Color(0xFFAFC0D8))
                    Text("Last gesture: " + lastGesture, color = Color(0xFFAFC0D8))
                    Spacer(Modifier.height(18.dp))
                    Text("IN GAME: Tap floating SP → DRAG ON. Move round PAD over your fire button once. Drag on PAD. First 5 upward drags train the distance. Later drags are capped and replayed after finger release.",
                        style = MaterialTheme.typography.bodyMedium, color = Color.White)
                    Spacer(Modifier.height(14.dp))
                    Text("Experimental relay, NOT real-time head detection or automatic headshot lock. Android may block injected touches. Game rules may prohibit third-party gameplay assistance.",
                        style = MaterialTheme.typography.bodySmall, color = Color(0xFFFFC9B7))
                }
            }
        }
    }
}
