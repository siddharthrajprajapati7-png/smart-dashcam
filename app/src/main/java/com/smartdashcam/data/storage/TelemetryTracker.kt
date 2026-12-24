package com.smartdashcam.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import com.google.android.gms.location.*
import com.smartdashcam.data.model.PowerMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.*

data class LiveTelemetry(
    val lat: Double? = null,
    val lng: Double? = null,
    val speedKmh: Float = 0f,
    val speedMps: Float = 0f,
    val bearing: Float = 0f,
    val accuracyMeters: Float? = null,
    val hasFix: Boolean = false
)

class TelemetryTracker(context: Context) {
    private val client = LocationServices.getFusedLocationProviderClient(context)
    private val _telemetry = MutableStateFlow(LiveTelemetry())
    val telemetry: StateFlow<LiveTelemetry> = _telemetry

    private var lastLocation: Location? = null
    private var totalDistanceMeters: Double = 0.0
    private var maxSpeedMps: Float = 0f
    private var onPoint: ((Location) -> Unit)? = null

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            val prev = lastLocation
            if (prev != null && loc.accuracy <= 35f) {
                val delta = haversineMeters(prev.latitude, prev.longitude, loc.latitude, loc.longitude)
                if (delta in 1.5..500.0) {
                    totalDistanceMeters += delta
                }
            }
            lastLocation = loc
            val speed = if (loc.hasSpeed() && loc.speed >= 0.4f) loc.speed else 0f
            if (speed > maxSpeedMps) maxSpeedMps = speed

            _telemetry.value = LiveTelemetry(
                lat = loc.latitude,
                lng = loc.longitude,
                speedMps = speed,
                speedKmh = speed * 3.6f,
                bearing = if (loc.hasBearing()) loc.bearing else 0f,
                accuracyMeters = loc.accuracy,
                hasFix = true
            )
            onPoint?.invoke(loc)
        }
    }

    @SuppressLint("MissingPermission")
    fun start(mode: PowerMode, onLocationRecorded: ((Location) -> Unit)? = null) {
        onPoint = onLocationRecorded
        totalDistanceMeters = 0.0
        maxSpeedMps = 0f
        lastLocation = null

        val interval = when (mode) {
            PowerMode.ECO -> 4_000L
            PowerMode.BALANCED -> 1_500L
            PowerMode.HIGH_QUALITY -> 1_000L
        }
        val priority = when (mode) {
            PowerMode.ECO -> Priority.PRIORITY_BALANCED_POWER_ACCURACY
            else -> Priority.PRIORITY_HIGH_ACCURACY
        }

        val request = LocationRequest.Builder(priority, interval)
            .setMinUpdateIntervalMillis(interval / 2)
            .build()

        client.requestLocationUpdates(request, callback, Looper.getMainLooper())
    }

    fun stop() {
        client.removeLocationUpdates(callback)
    }

    fun distanceMeters(): Double = totalDistanceMeters
    fun maxSpeedMps(): Float = maxSpeedMps

    private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(a))
    }
}
