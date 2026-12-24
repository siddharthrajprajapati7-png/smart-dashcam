package com.smartdashcam.ui.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.io.File

@Composable
fun GalleryScreen(
    journeyDirs: List<File>,
    onBack: () -> Unit,
    onPrune: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFF0B0F14)).padding(16.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onBack) { Text("Back", color = Color(0xFF93C5FD)) }
            TextButton(onClick = onPrune) { Text("Clear Old", color = Color(0xFFF87171)) }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(journeyDirs, key = { it.name }) { dir ->
                val mp4Count = File(dir, "videos").listFiles()?.size ?: 0
                val origCount = File(dir, "originals").listFiles()?.size ?: 0
                Column(modifier = Modifier.fillMaxWidth().background(Color(0xFF131A22)).padding(14.dp)) {
                    Text("Journey ${dir.name}", color = Color.White)
                    Text("Photos: $origCount  •  MP4s: $mp4Count", color = Color(0xFF9CA3AF))
                }
            }
        }
    }
}
