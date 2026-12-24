package com.smartdashcam.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.smartdashcam.ai.LiteRtEnhancer
import com.smartdashcam.camera.BurstCaptureController
import com.smartdashcam.data.model.CapturedFrameRecord
import com.smartdashcam.data.model.PowerMode
import com.smartdashcam.data.storage.StorageManager
import com.smartdashcam.location.LiveTelemetry
import com.smartdashcam.location.TelemetryTracker
import com.smartdashcam.video.TelemetryVideoEncoder
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.util.UUID

data class DashcamRuntimeState(
    val isRecording: Boolean = false,
    val journeyId: String? = null,
    val elapsedSeconds: Long = 0L,
    val framesCaptured: Int = 0,
    val powerMode: PowerMode = PowerMode.BALANCED,
    val isScreenOff: Boolean = false,
    val isThermalThrottled: Boolean = false,
    val batteryPercent: Int = 100,
    val telemetry: LiveTelemetry = LiveTelemetry()
)

class DashcamForegroundService : LifecycleService() {

    private lateinit var burstController: BurstCaptureController
    private lateinit var telemetryTracker: TelemetryTracker
    private lateinit var storageManager: StorageManager
    private lateinit var enhancer: LiteRtEnhancer

    private var captureJob: Job? = null
    private var timerJob: Job? = null
    private var aiJob: Job? = null
    private var activeJourneyId: String? = null
    private val frameRecords = mutableListOf<CapturedFrameRecord>()

    override fun onCreate() {
        super.onCreate()
        createChannel()
        storageManager = StorageManager(this)
        enhancer = LiteRtEnhancer(this)
        burstController = BurstCaptureController(this)
        telemetryTracker = TelemetryTracker(this)
        observeThermal()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_START -> {
                val mode = PowerMode.valueOf(intent.getStringExtra(EXTRA_MODE) ?: PowerMode.BALANCED.name)
                startRecording(mode)
            }
            ACTION_STOP -> stopRecording()
            ACTION_SET_MODE -> {
                val mode = PowerMode.valueOf(intent.getStringExtra(EXTRA_MODE) ?: PowerMode.BALANCED.name)
                if (_state.value.isRecording) {
                    stopRecording(stitchVideo = true)
                    startRecording(mode)
                } else {
                    _state.value = _state.value.copy(powerMode = mode)
                }
            }
            ACTION_SCREEN_STATE -> {
                val off = intent.getBooleanExtra(EXTRA_SCREEN_OFF, false)
                _state.value = _state.value.copy(isScreenOff = off)
            }
        }
        return START_STICKY
    }

    private fun startRecording(mode: PowerMode) {
        if (_state.value.isRecording) return
        val journeyId = UUID.randomUUID().toString().take(8)
        activeJourneyId = journeyId
        frameRecords.clear()
        val folders = storageManager.journeyDirs(journeyId)

        startForeground(NOTIF_ID, buildNotification("Recording (${mode.name}) • 00:00"))

        lifecycleScope.launch {
            burstController.bindRearCamera(this@DashcamForegroundService, mode.jpegQuality)
            telemetryTracker.start(mode) { loc ->
                val line = "${System.currentTimeMillis()},${loc.latitude},${loc.longitude},${loc.speed}\n"
                File(folders.logs, "telemetry.csv").appendText(line)
            }

            _state.value = DashcamRuntimeState(
                isRecording = true,
                journeyId = journeyId,
                powerMode = mode,
                isScreenOff = _state.value.isScreenOff,
                batteryPercent = readBatteryPercent()
            )

            timerJob = launch {
                while (isActive) {
                    delay(1_000L)
                    val cur = _state.value
                    val nextSec = cur.elapsedSeconds + 1
                    _state.value = cur.copy(
                        elapsedSeconds = nextSec,
                        telemetry = telemetryTracker.telemetry.value,
                        batteryPercent = readBatteryPercent()
                    )
                    updateNotification(
                        "Recording (${cur.powerMode.name}) • ${formatDuration(nextSec)} • %.1f km/h".format(
                            telemetryTracker.telemetry.value.speedKmh
                        )
                    )
                }
            }

            captureJob = launch {
                while (isActive) {
                    val now = System.currentTimeMillis()
                    val currentMode = _state.value.powerMode
                    val shots = burstController.captureBurst(
                        count = currentMode.burstCount,
                        outputDir = folders.originals,
                        timestampMs = now
                    )
                    val loc = telemetryTracker.telemetry.value
                    for ((idx, file) in shots) {
                        frameRecords.add(
                            CapturedFrameRecord(
                                journeyId = journeyId,
                                capturedAtMs = now,
                                burstIndex = idx,
                                originalPath = file.absolutePath,
                                lat = loc.lat,
                                lng = loc.lng,
                                speedMps = if (loc.hasFix) loc.speedMps else null,
                                sizeBytes = file.length()
                            )
                        )
                    }
                    _state.value = _state.value.copy(
                        framesCaptured = _state.value.framesCaptured + shots.size
                    )
                    delay(currentMode.intervalMs)
                }
            }

            aiJob = launch(Dispatchers.Default) {
                while (isActive) {
                    delay(6_000L)
                    val st = _state.value
                    if (st.isThermalThrottled || st.powerMode.deferAiOnBattery) continue
                    val snapshot = frameRecords.toList()
                    for (rec in snapshot) {
                        val orig = File(rec.originalPath)
                        val enh = File(folders.enhanced, orig.name)
                        if (!enh.exists() && orig.exists()) {
                            enhancer.enhance(orig, enh, st.powerMode.jpegQuality)
                        }
                    }
                }
            }
        }
    }

    private fun stopRecording(stitchVideo: Boolean = true) {
        captureJob?.cancel()
        timerJob?.cancel()
        aiJob?.cancel()
        telemetryTracker.stop()
        burstController.unbind()

        val journeyId = activeJourneyId
        activeJourneyId = null
        val snapshot = frameRecords.toList()
        frameRecords.clear()

        if (journeyId != null && stitchVideo) {
            CoroutineScope(Dispatchers.IO).launch {
                val folders = storageManager.journeyDirs(journeyId)
                val mp4 = File(folders.videos, "journey_$journeyId.mp4")
                TelemetryVideoEncoder().encodeJourneyMp4(snapshot, mp4)
                storageManager.pruneOldestJourneys(4L * 1024 * 1024 * 1024, keepJourneyId = null)
            }
        }

        _state.value = DashcamRuntimeState(powerMode = _state.value.powerMode)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun observeThermal() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = getSystemService(PowerManager::class.java)
            pm?.addThermalStatusListener { status ->
                _state.value = _state.value.copy(isThermalThrottled = status >= PowerManager.THERMAL_STATUS_MODERATE)
            }
        }
    }

    private fun readBatteryPercent(): Int {
        val bm = getSystemService(BatteryManager::class.java)
        return bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100) ?: 100
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "Smart Dashcam Recording", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    private fun buildNotification(text: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("SmartDashcam Active")
            .setContentText(text)
            .setOngoing(true)
            .build()

    private fun updateNotification(text: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(text))
    }

    private fun formatDuration(sec: Long): String = "%02d:%02d".format(sec / 60, sec % 60)

    override fun onDestroy() {
        telemetryTracker.stop()
        burstController.unbind()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "dashcam_recording"
        const val NOTIF_ID = 1001
        const val ACTION_START = "com.smartdashcam.START"
        const val ACTION_STOP = "com.smartdashcam.STOP"
        const val ACTION_SET_MODE = "com.smartdashcam.SET_MODE"
        const val ACTION_SCREEN_STATE = "com.smartdashcam.SCREEN_STATE"
        const val EXTRA_MODE = "mode"
        const val EXTRA_SCREEN_OFF = "screen_off"

        private val _state = MutableStateFlow(DashcamRuntimeState())
        val state: StateFlow<DashcamRuntimeState> = _state
    }
}
