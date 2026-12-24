package com.smartdashcam.data.storage

import android.content.Context
import java.io.File

class StorageManager(private val context: Context) {
    private val rootDir: File by lazy {
        File(context.getExternalFilesDir(null) ?: context.filesDir, "SmartDashcam").apply { mkdirs() }
    }

    fun journeyDirs(journeyId: String): JourneyFolders {
        val base = File(rootDir, "journeys/$journeyId")
        val originals = File(base, "originals").apply { mkdirs() }
        val enhanced = File(base, "enhanced").apply { mkdirs() }
        val videos = File(base, "videos").apply { mkdirs() }
        val logs = File(base, "logs").apply { mkdirs() }
        return JourneyFolders(base, originals, enhanced, videos, logs)
    }

    fun listJourneys(): List<File> {
        val dir = File(rootDir, "journeys")
        if (!dir.exists()) return emptyList()
        return dir.listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }

    fun totalUsedBytes(): Long = walkBytes(rootDir)

    fun pruneOldestJourneys(targetMaxBytes: Long, keepJourneyId: String?) {
        val dir = File(rootDir, "journeys")
        if (!dir.exists()) return
        val dirs = dir.listFiles()
            ?.filter { it.isDirectory && it.name != keepJourneyId }
            ?.sortedBy { it.lastModified() }
            ?: return

        var current = walkBytes(rootDir)
        for (item in dirs) {
            if (current <= targetMaxBytes) break
            val freed = walkBytes(item)
            item.deleteRecursively()
            current -= freed
        }
    }

    private fun walkBytes(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { walkBytes(it) } ?: 0L
    }

    data class JourneyFolders(
        val base: File,
        val originals: File,
        val enhanced: File,
        val videos: File,
        val logs: File
    )
}
