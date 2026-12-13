package com.example.stationops.data.util

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Test

class ImageCompressorTest {

    @Test
    fun testSampleSize_largeImage8000px_returnsFour() {
        val sampleSize = ImageCompressor.calculateSampleSize(8000, 6000)
        // 8000 / 4 = 2000 <= 2560 (2048 * 1.25)
        assertEquals(4, sampleSize)
    }

    @Test
    fun testSampleSize_mediumImage3000px_returnsTwo() {
        val sampleSize = ImageCompressor.calculateSampleSize(3000, 2000)
        // 3000 / 2 = 1500 <= 2560
        assertEquals(2, sampleSize)
    }

    @Test
    fun testSampleSize_smallImage2000px_returnsOne() {
        val sampleSize = ImageCompressor.calculateSampleSize(2000, 1500)
        // 2000 <= 2560 -> 1
        assertEquals(1, sampleSize)
    }

    @Test
    fun testDetermineCompressFormat_hasAlpha_returnsPng() {
        val (format, quality) = ImageCompressor.determineCompressFormatAndQuality(hasAlpha = true)
        assertEquals(Bitmap.CompressFormat.PNG, format)
        assertEquals(100, quality)
    }
}
