package com.smartdashcam.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import java.io.File

class LiteRtEnhancer(@Suppress("UNUSED_PARAMETER") private val context: Context) {

    fun enhance(originalFile: File, outFile: File, jpegQuality: Int = 90): Boolean {
        if (!originalFile.exists()) return false
        val src = BitmapFactory.decodeFile(originalFile.absolutePath) ?: return false

        return try {
            val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val cm = ColorMatrix().apply {
                setScale(1.08f, 1.08f, 1.08f, 1f)
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(cm)
            }
            canvas.drawBitmap(src, 0f, 0f, paint)
            outFile.parentFile?.mkdirs()
            outFile.outputStream().use { fos ->
                out.compress(Bitmap.CompressFormat.JPEG, jpegQuality, fos)
            }
            out.recycle()
            src.recycle()
            true
        } catch (_: Throwable) {
            src.recycle()
            false
        }
    }

    fun close() = Unit
}
