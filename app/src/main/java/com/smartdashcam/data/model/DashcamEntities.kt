package com.smartdashcam.data.model

enum class PowerMode(
    val burstCount: Int,
    val intervalMs: Long,
    val jpegQuality: Int,
    val deferAiOnBattery: Boolean
) {
    ECO(2, 8_000L, 75, true),
    BALANCED(3, 5_000L, 88, false),
    HIGH_QUALITY(3, 5_000L, 96, false)
}

enum class JourneyStatus { RECORDING, COMPLETED, INTERRUPTED }

data class JourneyRecord(
    val id: String,
    val startTimeMs: Long,
    val endTimeMs: Long? = null,
    val distanceMeters: Double = 0.0,
    val maxSpeedMps: Float = 0f,
    val status: JourneyStatus = JourneyStatus.RECORDING,
    val powerMode: PowerMode = PowerMode.BALANCED,
    val videoPath: String? = null
)

data class CapturedFrameRecord(
    val journeyId: String,
    val capturedAtMs: Long,
    val burstIndex: Int,
    val originalPath: String,
    val lat: Double?,
    val lng: Double?,
    val speedMps: Float?,
    val sizeBytes: Long
)

