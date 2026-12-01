package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.engine.ColorMath
import com.example.engine.ScopeAnalyzer
import com.example.engine.formatTimecode
import com.example.model.ColorGrade
import com.example.model.WheelGrade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Cut Waiver", appName)
    }

    @Test
    fun `formatTimecode formats 30fps timecode accurately`() {
        assertEquals("00:04:15", formatTimecode(4500L, 30))
        assertEquals("01:21:00", formatTimecode(81_000L, 30))
    }

    @Test
    fun `color grade and scope analyzer process pixels`() {
        val bmp = Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(200, 100, 50))
        val graded = ColorMath.applyPrecisionGrade(
            bmp,
            ColorGrade(
                lift = WheelGrade(hueX = 0.2f, hueY = 0f, luma = 0.05f),
                saturation = 70f,
                contrast = 1.2f
            )
        )
        val scopes = ScopeAnalyzer.analyze(graded)
        assertTrue(scopes.lumaWaveform.any { it > 0f })
        assertTrue(scopes.paradeR.any { it > 0f })
        assertTrue(scopes.vectorscopeGrid.any { it > 0f })
        graded.recycle()
        bmp.recycle()
    }
}
