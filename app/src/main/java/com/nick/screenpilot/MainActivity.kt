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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider

class MainActivity : ComponentActivity() {
    private val captureConsent =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK && result.data != null) {
                val service = Intent(this, ScreenCaptureService::class.java)
                    .setAction(ScreenCaptureService.ACTION_START)
                    .putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                    .putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, result.data)
                try {
                    startForegroundService(service)
                } catch (e: Exception) {
                    RuntimeState.status.value = "Service start error: " + e.message
                }
            } else RuntimeState.status.value = "Capture permission declined"
        }

    private fun beginCapture() {
        if (ScreenCaptureService.active) return
        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val request = if (Build.VERSION.SDK_INT >= 34)
            mgr.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        else mgr.createScreenCaptureIntent()
        captureConsent.launch(request)
    }

    private fun stopCapture() {
        RuntimeState.disarm()
        val service = Intent(this, ScreenCaptureService::class.java)
            .setAction(ScreenCaptureService.ACTION_STOP)
        startService(service)
    }

    private fun openAccessibility() =
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    private fun openOverlaySettings() {
        val uri = Uri.parse("package:" + packageName)
        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, uri))
    }

    private fun exportTrainingData() {
        try {
            val file = TrainingRecorder.exportToCache(this)
            val uri = FileProvider.getUriForFile(this, packageName + ".files", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Export local training samples"))
        } catch (e: Exception) {
            RuntimeState.status.value = "Export failed: " + e.message
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFF75DDFE),
                secondary = Color(0xFF9CAFFC),
                background = Color(0xFF060F1C),
                surface = Color(0xFF18253B))) {
                ScreenPilotScreen(
                    onCapture = ::beginCapture,
                    onStop = ::stopCapture,
                    onAccessibility = ::openAccessibility,
                    onOverlay = ::openOverlaySettings,
                    onExport = ::exportTrainingData
                )
            }
        }
    }
}

@Composable
private fun ScreenPilotScreen(
    onCapture: () -> Unit,
    onStop: () -> Unit,
    onAccessibility: () -> Unit,
    onOverlay: () -> Unit,
    onExport: () -> Unit
) {
    val status by RuntimeState.status.collectAsState()
    val frames by RuntimeState.frames.collectAsState()
    val red by RuntimeState.detection.collectAsState()
    val access by RuntimeState.accessReady.collectAsState()
    val armed by RuntimeState.autoArmed.collectAsState()
    val recording by RuntimeState.recording.collectAsState()
    val sampleCount by RuntimeState.samples.collectAsState()
    val lastGesture by RuntimeState.lastGesture.collectAsState()
    var fireX by remember { mutableFloatStateOf(RuntimeState.fireX) }
    var fireY by remember { mutableFloatStateOf(RuntimeState.fireY) }
    var sensitivity by remember { mutableFloatStateOf(RuntimeState.sensitivity) }
    var scan by remember { mutableStateOf(RuntimeState.exploratoryScan) }
    val cyan = Color(0xFF75DDFE)

    Column(
        modifier = Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(
                Color(0xFF0B2944), Color(0xFF0D1229), Color(0xFF050912))))
            .verticalScroll(rememberScrollState())
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(Modifier.height(14.dp))
        Text("SCREENPILOT", style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Black, color = cyan)
        Text("AI • Visual Gameplay Lab | Prototype 0.1",
            color = Color(0xFFA9B9D0))

        GlassCard {
            Text("LIVE STATUS", fontWeight = FontWeight.Bold, color = cyan)
            Spacer(Modifier.height(8.dp))
            Text(status, style = MaterialTheme.typography.titleLarge)
            Text("Frames analyzed: " + frames, color = Color.LightGray)
            Text("Accessibility: " + if (access) "Connected" else "Not connected",
                color = Color.LightGray)
            Text("Red-region signal: " + (red?.let {
                "x=" + "%.2f".format(it.x) + " y=" + "%.2f".format(it.y) +
                    " strength=" + "%.2f".format(it.signal)
            } ?: "None"), color = Color.LightGray)
            Text("Gesture: " + lastGesture, color = Color.LightGray)
        }

        GlassCard {
            Text("1  PERMISSIONS & CAPTURE",
                color = cyan, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAccessibility, modifier = Modifier.weight(1f)) {
                    Text("Accessibility")
                }
                OutlinedButton(onClick = onOverlay, modifier = Modifier.weight(1f)) {
                    Text("Overlay")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onCapture, modifier = Modifier.weight(1f)) {
                    Text("Start Observe")
                }
                Button(onClick = onStop, modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF733A51))) {
                    Text("STOP ALL")
                }
            }
            Text("Screen consent required each session. Floating SP bubble appears while observing: tap to expand AI ON/OFF and STOP; drag to reposition.",
                style = MaterialTheme.typography.bodySmall, color = Color.LightGray)
        }

        GlassCard {
            Text("2  EXPERIMENTAL AUTO CONTROL",
                color = cyan, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("Arm gestures", fontWeight = FontWeight.SemiBold)
                    Text("Requires capture + accessibility",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.LightGray)
                }
                Switch(checked = armed, onCheckedChange = { new ->
                    if (!new) RuntimeState.disarm()
                    else if (ScreenCaptureService.active && access)
                        RuntimeState.autoArmed.value = true
                    else RuntimeState.status.value =
                        "Start capture and enable accessibility first"
                })
            }
            Text("No trained enemy model is installed. Red pixels cannot identify enemies or aim accurately. Floating SP icon: tap for AI ON/OFF + STOP.",
                style = MaterialTheme.typography.bodySmall, color = Color(0xFFFFCBBF))
            Spacer(Modifier.height(8.dp))
            Text("Camera-swipe sensitivity " + "%.2f".format(sensitivity))
            Slider(value = sensitivity,
                onValueChange = { sensitivity = it; RuntimeState.sensitivity = it },
                valueRange = .05f..1f)
            Text("Fire button X " + "%.2f".format(fireX))
            Slider(value = fireX,
                onValueChange = { fireX = it; RuntimeState.fireX = it },
                valueRange = .05f..0.95f)
            Text("Fire button Y " + "%.2f".format(fireY))
            Slider(value = fireY,
                onValueChange = { fireY = it; RuntimeState.fireY = it },
                valueRange = .05f..0.95f)
            Row(horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()) {
                Text("Exploratory camera scan", modifier = Modifier.weight(1f))
                Switch(checked = scan, onCheckedChange = {
                    scan = it; RuntimeState.exploratoryScan = it
                })
            }
            OutlinedButton(onClick = {
                TouchAccessibilityService.instance?.tap(.5f, .5f)
                    ?: run {
                        RuntimeState.status.value = "Accessibility not ready"
                    }
            }) {
                Text("Test center tap (use a harmless test screen)")
            }
        }

        GlassCard {
            Text("3  LOCAL TRAINING DATA",
                color = cyan, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("Save screenshots every 5 sec")
                    Text(sampleCount.toString() + " local samples",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.LightGray)
                }
                Switch(checked = recording, onCheckedChange = {
                    RuntimeState.recording.value = it
                })
            }
            OutlinedButton(onClick = onExport) {
                Text("Export training ZIP")
            }
            Text("Exports JPG frames and weak red-region annotations; NOT a trained model.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.LightGray)
        }

        Text("No game injection • No root • No anti-cheat bypass • Account ban risk remains.",
            color = Color(0xFFA2ADBF), style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun GlassCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .background(Color(0xB51A2A43), RoundedCornerShape(22.dp))
            .border(BorderStroke(1.dp, Color(0x4475DDFE)),
                RoundedCornerShape(22.dp))
            .padding(16.dp)
    ) {
        CompositionLocalProvider(
            LocalContentColor provides Color(0xFFF0F6FF)
        ) {
            content()
        }
    }
}
