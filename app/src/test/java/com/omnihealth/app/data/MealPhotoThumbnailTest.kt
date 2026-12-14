package com.omnihealth.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class MealPhotoThumbnailTest {
    @Test
    fun sampleFactorsRemainPowersOfTwoAndDownsampleLargeFrames() {
        assertEquals(1, MealPhotoThumbnail.calculateSample(512, 512))
        assertEquals(2, MealPhotoThumbnail.calculateSample(1024, 1024))
        assertEquals(8, MealPhotoThumbnail.calculateSample(4096, 4096))
    }
}
