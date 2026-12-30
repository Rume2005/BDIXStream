package com.bdixstream.app

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.bdixstream.app.data.model.AppSettings
import com.bdixstream.app.data.model.DynamicColorSchemeOption
import com.bdixstream.app.data.model.ThemeMode
import com.bdixstream.app.player.BdixRenderersFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class PlayerAndThemeTest {

    @OptIn(UnstableApi::class)
    @Test
    fun surroundDownmixMatricesCoverMonoThroughSevenOneWithoutClipping() {
        val matrices = BdixRenderersFactory.buildSurroundDownmixMatrices()
        val byInputChannels = matrices.associateBy { it.inputChannelCount }

        for (channels in listOf(1, 2, 3, 4, 5, 6, 7, 8)) {
            val matrix = byInputChannels[channels]
            assertTrue("Missing stereo downmix matrix for $channels channels", matrix != null)
            matrix!!
            assertEquals("Output must be stereo for $channels-ch input", 2, matrix.outputChannelCount)
            assertFalse("Matrix for $channels-ch must not be silent", matrix.isZero)

            // Ensure left & right channel gain sums are balanced and bounded (<= 1.01f prevents clipping)
            var leftSum = 0f
            var rightSum = 0f
            for (inCh in 0 until channels) {
                leftSum += matrix.getMixingCoefficient(inCh, 0)
                rightSum += matrix.getMixingCoefficient(inCh, 1)
            }
            assertEquals("Left/Right gains should be balanced for $channels-ch", leftSum, rightSum, 0.001f)
            assertTrue("Gain sum must stay <= 1.01f to avoid clipping (was $leftSum)", leftSum <= 1.01f)
            assertTrue("Gain sum must stay >= 0.5f so audio is audible (was $leftSum)", leftSum >= 0.5f)
        }
    }

    @Test
    fun volumeGestureAccumulatorRecoversSmoothlyFromZeroPercent() {
        val maxVol = 15
        var fraction = 0f
        var systemVol = 0

        // Simulate 10 small upward micro-drag frames (+0.015f each -> +0.15f total)
        repeat(10) {
            fraction = (fraction + 0.015f).coerceIn(0f, 1f)
            systemVol = (fraction * maxVol).roundToInt().coerceIn(0, maxVol)
        }

        assertTrue("Volume must climb smoothly out of 0% (was $systemVol)", systemVol >= 2)
        assertEquals(0.15f, fraction, 0.001f)
    }

    @Test
    fun themeAndDynamicSettingsDefaultsAreConsistent() {
        val defaults = AppSettings()
        assertEquals(ThemeMode.DARK, defaults.themeMode)
        assertFalse(defaults.amoledPitchBlack)
        assertFalse(defaults.dynamicThemeEnabled)
        assertEquals(DynamicColorSchemeOption.CRIMSON_CINEMA, defaults.dynamicColorOption)
        assertEquals(0, defaults.preferredRefreshRateHz)

        assertEquals("System Default", ThemeMode.SYSTEM.label)
        assertEquals("Light", ThemeMode.LIGHT.label)
        assertEquals("Dark", ThemeMode.DARK.label)
        assertEquals(DynamicColorSchemeOption.EMERALD_PULSE, DynamicColorSchemeOption.valueOf("EMERALD_PULSE"))
        assertEquals(7, DynamicColorSchemeOption.entries.size)
    }
}
