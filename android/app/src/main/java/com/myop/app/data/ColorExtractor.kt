package com.myop.app.data

import android.graphics.BitmapFactory
import android.graphics.Color

object ColorExtractor {
    private const val SAMPLE_PX = 64
    private const val HUE_BUCKETS = 18

    fun seedColor(path: String): Int? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= SAMPLE_PX && bounds.outHeight / (sample * 2) >= SAMPLE_PX) {
            sample *= 2
        }
        val bitmap = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null

        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        bitmap.recycle()

        val weight = DoubleArray(HUE_BUCKETS)
        val hueSum = DoubleArray(HUE_BUCKETS)
        val satSum = DoubleArray(HUE_BUCKETS)
        val valSum = DoubleArray(HUE_BUCKETS)
        val hsv = FloatArray(3)
        var visible = 0
        var brightness = 0.0

        for (pixel in pixels) {
            if (Color.alpha(pixel) < 128) continue
            Color.colorToHSV(pixel, hsv)
            visible++
            brightness += hsv[2]
            if (hsv[1] < 0.2f || hsv[2] < 0.2f) continue
            val w = (hsv[1] * hsv[2]).toDouble()
            val bucket = (hsv[0] / 20f).toInt().coerceIn(0, HUE_BUCKETS - 1)
            weight[bucket] += w
            hueSum[bucket] += hsv[0] * w
            satSum[bucket] += hsv[1] * w
            valSum[bucket] += hsv[2] * w
        }
        if (visible == 0) return null

        var best = 0
        for (i in 1 until HUE_BUCKETS) if (weight[i] > weight[best]) best = i

        if (weight[best] < visible * 0.02) {
            return Color.HSVToColor(floatArrayOf(0f, 0f, (brightness / visible).toFloat()))
        }

        val hue = (hueSum[best] / weight[best]).toFloat()
        val saturation = (satSum[best] / weight[best]).toFloat()
        val value = (valSum[best] / weight[best]).toFloat()
        return Color.HSVToColor(floatArrayOf(hue, saturation, value))
    }
}
