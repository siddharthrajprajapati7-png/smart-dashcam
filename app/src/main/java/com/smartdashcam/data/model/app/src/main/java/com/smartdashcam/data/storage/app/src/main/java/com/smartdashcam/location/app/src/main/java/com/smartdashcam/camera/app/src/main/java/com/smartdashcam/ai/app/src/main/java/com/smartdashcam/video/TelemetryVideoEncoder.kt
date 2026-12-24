package com.smartdashcam.video

import android.graphics.*
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import com.smartdashcam.data.model.CapturedFrameRecord
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TelemetryVideoEncoder {

    fun encodeJourneyMp4(
        frames: List<CapturedFrameRecord>,
        outputFile: File,
        width: Int = 1280,
        height: Int = 720,
        fps: Int = 6,
        includeSpeedOverlay: Boolean = true
    ): Boolean {
        if (frames.isEmpty()) return false
        outputFile.parentFile?.mkdirs()

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 3_500_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val inputSurface = encoder.createInputSurface()
        encoder.start()

        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val bufferInfo = MediaCodec.BufferInfo()
        var trackIndex = -1
        var muxerStarted = false

        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val textBgPaint = Paint().apply {
            color = Color.argb(165, 10, 14, 20)
            style = Paint.Style.FILL
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 26f
            typeface = Typeface.MONOSPACE
        }

        try {
            for (frame in frames) {
                val bmp = BitmapFactory.decodeFile(frame.originalPath) ?: continue
                val canvas = inputSurface.lockCanvas(null)
                try {
                    val scaled = Bitmap.createScaledBitmap(bmp, width, height, true)
                    canvas.drawBitmap(scaled, 0f, 0f, null)
                    scaled.recycle()

                    val ts = sdf.format(Date(frame.capturedAtMs))
                    val gps = if (frame.lat != null && frame.lng != null) {
                        "%.5f, %.5f".format(frame.lat, frame.lng)
                    } else "NO GPS"
                    val speedPart = if (includeSpeedOverlay) {
                        " | %.1f km/h".format((frame.speedMps ?: 0f) * 3.6f)
                    } else ""
                    val hud = " $ts | $gps$speedPart "

                    val textW = textPaint.measureText(hud)
                    canvas.drawRect(16f, height - 64f, 16f + textW + 16f, height - 16f, textBgPaint)
                    canvas.drawText(hud, 24f, height - 30f, textPaint)
                } finally {
                    inputSurface.unlockCanvasAndPost(canvas)
                    bmp.recycle()
                }

                drainEncoder(encoder, muxer, bufferInfo, endOfStream = false, onTrackReady = {
                    trackIndex = it
                    muxer.start()
                    muxerStarted = true
                }, currentTrack = { trackIndex }, isStarted = { muxerStarted })
            }

            encoder.signalEndOfInputStream()
            drainEncoder(encoder, muxer, bufferInfo, endOfStream = true, onTrackReady = {
                trackIndex = it
                muxer.start()
                muxerStarted = true
            }, currentTrack = { trackIndex }, isStarted = { muxerStarted })
            return muxerStarted
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            runCatching { inputSurface.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    private fun drainEncoder(
        encoder: MediaCodec,
        muxer: MediaMuxer,
        info: MediaCodec.BufferInfo,
        endOfStream: Boolean,
        onTrackReady: (Int) -> Unit,
        currentTrack: () -> Int,
        isStarted: () -> Boolean
    ) {
        while (true) {
            val outIndex = encoder.dequeueOutputBuffer(info, 10_000L)
            when {
                outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!endOfStream) break
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val idx = muxer.addTrack(encoder.outputFormat)
                    onTrackReady(idx)
                }
                outIndex >= 0 -> {
                    val encoded = encoder.getOutputBuffer(outIndex)
                    if (encoded != null && info.size > 0 && isStarted()) {
                        encoded.position(info.offset)
                        encoded.limit(info.offset + info.size)
                        muxer.writeSampleData(currentTrack(), encoded, info)
                    }
                    encoder.releaseOutputBuffer(outIndex, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
                else -> break
            }
        }
    }
}
