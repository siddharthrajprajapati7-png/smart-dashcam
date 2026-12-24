package com.smartdashcam

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smartdashcam.data.storage.StorageManager
import com.smartdashcam.service.DashcamForegroundService
import com.smartdashcam.ui.dashboard.DashboardScreen
import com.smartdashcam.ui.gallery.GalleryScreen

class MainActivity : ComponentActivity() {

    private var showGallery by mutableStateOf(false)
    private lateinit var storageManager: StorageManager

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val off = intent?.action == Intent.ACTION_SCREEN_OFF
            sendServiceIntent(DashcamForegroundService.ACTION_SCREEN_STATE) {
                putExtra(DashcamForegroundService.EXTRA_SCREEN_OFF, off)
            }
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants[Manifest.permission.CAMERA] == true) {
            startDashcam()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        storageManager = StorageManager(this)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        registerReceiver(screenReceiver, filter)

        setContent {
            val state by DashcamForegroundService.state.collectAsStateWithLifecycle()

            if (showGallery) {
                GalleryScreen(
                    journeyDirs = storageManager.listJourneys(),
                    onBack = { showGallery = false },
                    onPrune = { storageManager.pruneOldestJourneys(0L, keepJourneyId = state.journeyId) }
                )
            } else {
                DashboardScreen(
                    state = state,
                    usedStorageMb = storageManager.totalUsedBytes() / (1024 * 1024),
                    onToggleRecording = {
                        if (state.isRecording) {
                            sendServiceIntent(DashcamForegroundService.ACTION_STOP)
                        } else {
                            permissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.CAMERA,
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.POST_NOTIFICATIONS
                                )
                            )
                        }
                    },
                    onSelectMode = { mode ->
                        sendServiceIntent(DashcamForegroundService.ACTION_SET_MODE) {
                            putExtra(DashcamForegroundService.EXTRA_MODE, mode.name)
                        }
                    },
                    onOpenGallery = { showGallery = true }
                )
            }
        }
    }

    private fun startDashcam() {
        val mode = DashcamForegroundService.state.value.powerMode
        sendServiceIntent(DashcamForegroundService.ACTION_START) {
            putExtra(DashcamForegroundService.EXTRA_MODE, mode.name)
        }
    }

    private fun sendServiceIntent(action: String, extras: Intent.() -> Unit = {}) {
        val intent = Intent(this, DashcamForegroundService::class.java).apply {
            this.action = action
            extras()
        }
        startForegroundService(intent)
    }

    override fun onDestroy() {
        unregisterReceiver(screenReceiver)
        super.onDestroy()
    }
}
