package com.autoenhance.cam

import android.graphics.*
import android.os.SystemClock

data class EnhanceResult(
    val enhancedBitmap: Bitmap,
    val totalMs: Long,
    val colorMs: Long,
    val sharpMs: Long
)

object ImageEnhancer {

    fun enhance(original: Bitmap): EnhanceResult {
        val startTotal = SystemClock.elapsedRealtime()

        // 1. Auto-Contrast, Exposure & Color Vibrancy
        val t1 = SystemClock.elapsedRealtime()
        val colorBitmap = applyColorAndContrast(original)
        val colorMs = SystemClock.elapsedRealtime() - t1

        // 2. Crisp Detail Sharpening (Unsharp-style 3x3 Kernel)
        val t2 = SystemClock.elapsedRealtime()
        val finalBitmap = applySharpen(colorBitmap)
        val sharpMs = SystemClock.elapsedRealtime() - t2

        val totalMs = SystemClock.elapsedRealtime() - startTotal
        return EnhanceResult(finalBitmap, totalMs, colorMs, sharpMs)
    }

    private fun applyColorAndContrast(src: Bitmap): Bitmap {
        val output = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Slight contrast + exposure boost for DSLR-like punch
        val contrast = 1.16f
        val brightness = -10f
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, brightness,
                0f, contrast, 0f, 0f, brightness,
                0f, 0f, contrast, 0f, brightness,
                0f, 0f, 0f, 1f, 0f
            )
        )

        // Rich saturation without blowing out skin tones
        val satMatrix = ColorMatrix()
        satMatrix.setSaturation(1.22f)

        val combined = ColorMatrix()
        combined.postConcat(contrastMatrix)
        combined.postConcat(satMatrix)

        paint.colorFilter = ColorMatrixColorFilter(combined)
        canvas.drawBitmap(src, 0f, 0f, paint)
        return output
    }

    private fun applySharpen(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        val outPixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        // Copy borders as-is
        System.arraycopy(pixels, 0, outPixels, 0, pixels.size)

        // Mild sharpening kernel: [0, -0.3, 0; -0.3, 2.2, -0.3; 0, -0.3, 0]
        val center = 2.2f
        val edge = -0.3f

        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                val c = pixels[i]
                val up = pixels[i - w]
                val dn = pixels[i + w]
                val lf = pixels[i - 1]
                val rt = pixels[i + 1]

                val r = ((Color.red(c) * center) + (Color.red(up) + Color.red(dn) + Color.red(lf) + Color.red(rt)) * edge).toInt().coerceIn(0, 255)
                val g = ((Color.green(c) * center) + (Color.green(up) + Color.green(dn) + Color.green(lf) + Color.green(rt)) * edge).toInt().coerceIn(0, 255)
                val b = ((Color.blue(c) * center) + (Color.blue(up) + Color.blue(dn) + Color.blue(lf) + Color.blue(rt)) * edge).toInt().coerceIn(0, 255)

                outPixels[i] = Color.argb(255, r, g, b)
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPixels, 0, w, 0, 0, w, h)
        return out
    }
}
