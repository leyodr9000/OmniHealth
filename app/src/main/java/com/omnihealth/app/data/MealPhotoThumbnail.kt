package com.omnihealth.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/** Decodes bounded-size thumbnails only; source bytes and dimensions are checked before allocation. */
internal object MealPhotoThumbnail {
    const val MAX_DIMENSION = 12_000
    const val MAX_PIXELS = 40_000_000L
    const val TARGET_DIMENSION = 512

    fun decode(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0 || width > MAX_DIMENSION || height > MAX_DIMENSION || width.toLong() * height > MAX_PIXELS) return null
        val sample = calculateSample(width, height)
        return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        })
    }

    fun calculateSample(width: Int, height: Int): Int {
        require(width > 0 && height > 0)
        var sample = 1
        while (width / (sample * 2) >= TARGET_DIMENSION && height / (sample * 2) >= TARGET_DIMENSION) sample *= 2
        return sample
    }
}
