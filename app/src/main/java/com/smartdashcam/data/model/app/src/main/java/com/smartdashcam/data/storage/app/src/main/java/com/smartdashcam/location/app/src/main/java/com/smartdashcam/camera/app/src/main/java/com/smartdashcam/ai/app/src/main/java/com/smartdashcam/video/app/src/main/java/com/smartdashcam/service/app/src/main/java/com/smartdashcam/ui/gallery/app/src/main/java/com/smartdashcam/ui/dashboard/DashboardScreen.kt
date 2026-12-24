package com.smartdashcam.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.smartdashcam.data.model.PowerMode
import com.smartdashcam.service.DashcamRuntimeState

@Composable
fun DashboardScreen(
    state: DashcamRuntimeState,
    usedStorageMb: Long,
    onToggleRecording: () -> Unit,
    onSelectMode: (PowerMode) -> Unit,
    onOpenGallery: () -> Unit
) {
    val bg = Color(0xFF0B0F14)
    val card = Color(0xFF131A22)
    val accent = if (state.isRecording) Color(0xFFEF4444) else Color(0xFF10B981)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .padding(20.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("SMART DASHCAM", color = Color.White, style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onOpenGallery) { Text("Gallery", color = Color(0xFF93C5FD)) }
            }

            Row(
                modifier = Modifier.fillMaxWidth().background(card).padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StatusChip("BAT", "${state.batteryPercent}%")
                StatusChip("GPS", if (state.telemetry.hasFix) "LOCK" else "SEARCH")
                StatusChip("THERMAL", if (state.isThermalThrottled) "WARM" else "OK")
                StatusChip("USED", "${usedStorageMb} MB")
            }

            Column(modifier = Modifier.fillMaxWidth().background(card).padding(18.dp)) {
                Text(
                    text = "%.1f km/h".format(state.telemetry.speedKmh),
                    color = Color.White,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.displaySmall
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Frames: ${state.framesCaptured}  •  Duration: ${"%02d:%02d".format(state.elapsedSeconds / 60, state.elapsedSeconds % 60)}",
                    color = Color(0xFF9CA3AF)
                )
                if (state.telemetry.hasFix) {
                    Text(
                        text = "%.5f, %.5f".format(state.telemetry.lat, state.telemetry.lng),
                        color = Color(0xFF6B7280),
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PowerMode.entries.forEach { mode ->
                    FilterChip(
                        selected = state.powerMode == mode,
                        onClick = { onSelectMode(mode) },
                        label = { Text(mode.name) }
                    )
                }
            }
        }

        Button(
            onClick = onToggleRecording,
            colors = ButtonDefaults.buttonColors(containerColor = accent),
            modifier = Modifier.fillMaxWidth().height(60.dp)
        ) {
            Text(if (state.isRecording) "STOP RECORDING" else "START RECORDING", color = Color.White)
        }
    }
}

@Composable
private fun StatusChip(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Color(0xFF9CA3AF), style = MaterialTheme.typography.labelSmall)
        Text(value, color = Color.White, fontFamily = FontFamily.Monospace)
    }
}
