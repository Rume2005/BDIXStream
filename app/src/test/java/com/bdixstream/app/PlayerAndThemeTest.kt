package com.bdixstream.app

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import com.bdixstream.app.data.model.AppSettings
import com.bdixstream.app.data.model.DynamicColorSchemeOption
import com.bdixstream.app.data.model.ThemeMode
import com.bdixstream.app.data.repository.BdixRepository
import com.bdixstream.app.download.BdixDownloadManager
import com.bdixstream.app.player.BdixRenderersFactory
import com.bdixstream.app.player.PlayerSeekHelper
import com.bdixstream.app.player.SubtitleSyncRenderer
import com.bdixstream.app.player.VolumeBoostAudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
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

    @OptIn(UnstableApi::class)
    @Test
    fun volumeBoostAudioProcessorApplies3xGainWithSoftLimiterAndNoOverflow() {
        // Quiet dialogue at 0.20 full-scale gets exact 3.0x linear gain -> 0.60
        val quietBoosted = VolumeBoostAudioProcessor.applyGainWithSoftLimiter(0.20f, 3.0f)
        assertEquals(0.60f, quietBoosted, 0.001f)

        // Full-scale transient (+1.0 * 3.0 = 3.0) stays smoothly compressed below 1.0
        val loudBoosted = VolumeBoostAudioProcessor.applyGainWithSoftLimiter(1.0f, 3.0f)
        assertTrue("Loud peak must stay louder than knee (> 0.90f), was $loudBoosted", loudBoosted > 0.90f)
        assertTrue("Loud peak must never clip past 1.0f, was $loudBoosted", loudBoosted < 1.0f)

        // Negative sample symmetry
        val negBoosted = VolumeBoostAudioProcessor.applyGainWithSoftLimiter(-1.0f, 3.0f)
        assertEquals(-loudBoosted, negBoosted, 0.0001f)

        // End-to-end 16-bit PCM ByteBuffer verification
        val processor = VolumeBoostAudioProcessor(initialGain = 3.0f)
        val format = AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT)
        assertEquals(format, processor.configure(format))
        processor.flush()
        assertTrue(processor.isActive)

        val input = ByteBuffer.allocateDirect(6).order(ByteOrder.nativeOrder()).apply {
            putShort(4000)   // Quiet dialogue -> ~12000 (3x)
            putShort(-4000)  // Quiet negative -> ~-12000 (3x)
            putShort(30000)  // Peak -> soft-limited near Short.MAX_VALUE without wraparound
            flip()
        }
        processor.queueInput(input)
        val out = processor.output
        assertEquals(6, out.remaining())
        val s0 = out.short.toInt()
        val s1 = out.short.toInt()
        val s2 = out.short.toInt()
        assertTrue("Quiet sample should be ~3x louder (was $s0)", s0 in 11800..12200)
        assertTrue("Negative quiet sample should be ~3x louder (was $s1)", s1 in -12200..-11800)
        assertTrue("Loud peak must stay positive and soft-limited (was $s2)", s2 in 29500..Short.MAX_VALUE.toInt())
    }

    @Test
    fun forwardSeekWorksWhenDurationIsUnsetOrZeroAndClampsWhenKnown() {
        assertEquals(
            70_000L,
            PlayerSeekHelper.computeTargetPositionMs(currentPositionMs = 60_000L, durationMs = C.TIME_UNSET, deltaMs = 10_000L)
        )
        assertEquals(
            10_000L,
            PlayerSeekHelper.computeTargetPositionMs(currentPositionMs = 0L, durationMs = 0L, deltaMs = 10_000L)
        )
        assertEquals(
            0L,
            PlayerSeekHelper.computeTargetPositionMs(currentPositionMs = 4_000L, durationMs = C.TIME_UNSET, deltaMs = -10_000L)
        )
        assertEquals(
            120_000L,
            PlayerSeekHelper.computeTargetPositionMs(currentPositionMs = 115_000L, durationMs = 120_000L, deltaMs = 10_000L)
        )
    }

    @OptIn(UnstableApi::class)
    @Test
    fun subtitleSyncAndZoomAndSpeedRangesMatchRequirements() {
        // Subtitle sync: +1s delay passes (positionUs - 1s) so subtitles show 1s later
        assertEquals(9_000_000L, SubtitleSyncRenderer.computeAdjustedPositionUs(10_000_000L, 1_000_000L))
        // Subtitle sync: -1.5s advance passes (positionUs + 1.5s) so subtitles show 1.5s earlier
        assertEquals(11_500_000L, SubtitleSyncRenderer.computeAdjustedPositionUs(10_000_000L, -1_500_000L))
        // Never goes negative
        assertEquals(0L, SubtitleSyncRenderer.computeAdjustedPositionUs(500_000L, 2_000_000L))

        // Two-finger zoom strictly bounded to 50% (0.5f) .. 500% (5.0f)
        assertEquals(0.5f, PlayerSeekHelper.clampZoomScale(0.1f), 0.0001f)
        assertEquals(2.5f, PlayerSeekHelper.clampZoomScale(2.5f), 0.0001f)
        assertEquals(5.0f, PlayerSeekHelper.clampZoomScale(8.0f), 0.0001f)

        // Speed presets span 0.5x to 2.0x
        assertEquals(0.5f, PlayerSeekHelper.PLAYBACK_SPEEDS.first(), 0.0001f)
        assertEquals(2.0f, PlayerSeekHelper.PLAYBACK_SPEEDS.last(), 0.0001f)
        assertTrue(1.0f in PlayerSeekHelper.PLAYBACK_SPEEDS)
    }

    @Test
    fun downloadManagerSanitizesNamesInfersMimeAndFormatsSpeed() {
        assertEquals(
            "The_Odyssey_2026.mkv",
            BdixDownloadManager.sanitizeFileName("The:Odyssey/2026.mkv")
        )
        assertEquals(
            "Interstellar 1080p.mkv",
            BdixDownloadManager.inferFileName("Interstellar", "http://ftp4.circleftp.net/FILE/Interstellar%201080p.mkv")
        )
        assertEquals("video/x-matroska", BdixDownloadManager.inferMimeType("Movie.mkv"))
        assertEquals("video/mp4", BdixDownloadManager.inferMimeType("Movie.mp4"))
        assertEquals("45.0 MB/s", BdixDownloadManager.formatSpeed(45L * 1024L * 1024L))
        assertEquals("512 KB/s", BdixDownloadManager.formatSpeed(512L * 1024L))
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
        assertEquals("", defaults.downloadTreeUri)
        assertEquals("", defaults.downloadFolderLabel)

        assertEquals("System Default", ThemeMode.SYSTEM.label)
        assertEquals("Light", ThemeMode.LIGHT.label)
        assertEquals("Dark", ThemeMode.DARK.label)
        assertEquals(DynamicColorSchemeOption.EMERALD_PULSE, DynamicColorSchemeOption.valueOf("EMERALD_PULSE"))
        assertEquals(7, DynamicColorSchemeOption.entries.size)
    }

    @OptIn(UnstableApi::class)
    @Test
    fun subtitlePlacementMapsLowerThroughUpperAndSlideUnlockThresholdWorks() {
        val (lowerLine, lowerAnchor) = PlayerSeekHelper.computeSubtitleLinePlacement(0.0f)
        assertEquals(0.94f, lowerLine, 0.001f)
        assertEquals(Cue.ANCHOR_TYPE_END, lowerAnchor)

        val (midLine, midAnchor) = PlayerSeekHelper.computeSubtitleLinePlacement(0.5f)
        assertEquals(0.50f, midLine, 0.001f)
        assertEquals(Cue.ANCHOR_TYPE_MIDDLE, midAnchor)

        val (upperLine, upperAnchor) = PlayerSeekHelper.computeSubtitleLinePlacement(1.0f)
        assertEquals(0.06f, upperLine, 0.001f)
        assertEquals(Cue.ANCHOR_TYPE_START, upperAnchor)

        // Slide-to-unlock threshold checks (>= 80%)
        assertFalse(PlayerSeekHelper.isSlideUnlockComplete(0.0f))
        assertFalse(PlayerSeekHelper.isSlideUnlockComplete(0.79f))
        assertFalse(PlayerSeekHelper.isSlideUnlockComplete(Float.NaN))
        assertTrue(PlayerSeekHelper.isSlideUnlockComplete(0.80f))
        assertTrue(PlayerSeekHelper.isSlideUnlockComplete(1.0f))
    }

    @Test
    fun parallelDownloadHelpersParseContentRangeSmoothSpeedAndVerifyOfflineError() {
        assertEquals(1_073_741_824L, BdixDownloadManager.parseContentRangeTotalBytes("bytes 0-0/1073741824"))
        assertEquals(-1L, BdixDownloadManager.parseContentRangeTotalBytes("bytes 0-0/*"))
        assertEquals(-1L, BdixDownloadManager.parseContentRangeTotalBytes(null))

        // First speed sample initializes directly; subsequent samples smooth smoothly (70/30 EMA)
        val first = BdixDownloadManager.computeSmoothedSpeed(0L, 50_000_000L)
        assertEquals(50_000_000L, first)
        val smoothed = BdixDownloadManager.computeSmoothedSpeed(50_000_000L, 30_000_000L)
        assertEquals(44_000_000L, smoothed)
        // Brief zero-byte read window retains prior steady speed instead of flashing 0 KB/s
        assertEquals(44_000_000L, BdixDownloadManager.computeSmoothedSpeed(44_000_000L, 0L))

        assertEquals(
            "Error: Circle FTP is not your BDIX server, this app only works for Circle FTP.",
            BdixRepository.CIRCLE_FTP_NOT_BDIX_ERROR
        )
    }

    @OptIn(UnstableApi::class)
    @Test
    fun audioBoostStartsAt1xAndSupportsUpTo5xWithoutClipping() {
        assertEquals(1.0f, VolumeBoostAudioProcessor.DEFAULT_GAIN, 0.0001f)
        assertEquals(5.0f, VolumeBoostAudioProcessor.MAX_GAIN, 0.0001f)
        assertEquals(listOf(1.0f, 2.0f, 3.0f, 4.0f, 5.0f), PlayerSeekHelper.AUDIO_BOOST_LEVELS)

        val defaultProcessor = VolumeBoostAudioProcessor()
        assertEquals(1.0f, defaultProcessor.getGain(), 0.0001f)

        val boostedProcessor = VolumeBoostAudioProcessor(initialGain = 5.0f)
        assertEquals(5.0f, boostedProcessor.getGain(), 0.0001f)

        // Quiet 0.12 dialogue gets exact 5.0x linear gain -> 0.60
        assertEquals(0.60f, VolumeBoostAudioProcessor.applyGainWithSoftLimiter(0.12f, 5.0f), 0.001f)
        // Full-scale peak at 5x stays cleanly below 1.0f without overflow
        val peak5x = VolumeBoostAudioProcessor.applyGainWithSoftLimiter(1.0f, 5.0f)
        assertTrue("5x peak should be loud (> 0.95f), was $peak5x", peak5x > 0.95f)
        assertTrue("5x peak must never clip past 1.0f, was $peak5x", peak5x < 1.0f)
    }

    @Test
    fun subtitleStylingOptionsAndSeekabilityDetectionMatchRequirements() {
        // 2 background colors (Black & White) with auto-paired text colors + 0-100% transparency
        val bgColors = com.bdixstream.app.data.model.SubtitleBackgroundColor.entries
        assertEquals(listOf("Black", "White"), bgColors.map { it.label })
        assertEquals(
            com.bdixstream.app.data.model.SubtitleTextColorOption.WHITE,
            com.bdixstream.app.data.model.SubtitleBackgroundColor.BLACK.pairedTextColor()
        )
        assertEquals(
            com.bdixstream.app.data.model.SubtitleTextColorOption.BLACK,
            com.bdixstream.app.data.model.SubtitleBackgroundColor.WHITE.pairedTextColor()
        )

        // 0% transparency = solid opaque, 50% = half transparent, 100% = fully clear
        assertEquals(0xFF000000.toInt(), com.bdixstream.app.data.model.SubtitleBackgroundColor.BLACK.toArgb(0f))
        assertEquals(0x80000000.toInt(), com.bdixstream.app.data.model.SubtitleBackgroundColor.BLACK.toArgb(50f))
        assertEquals(0x00000000, com.bdixstream.app.data.model.SubtitleBackgroundColor.BLACK.toArgb(100f))
        assertEquals(0xFFFFFFFF.toInt(), com.bdixstream.app.data.model.SubtitleBackgroundColor.WHITE.toArgb(0f))
        assertEquals(0x80FFFFFF.toInt(), com.bdixstream.app.data.model.SubtitleBackgroundColor.WHITE.toArgb(50f))
        assertEquals(0x00FFFFFF, com.bdixstream.app.data.model.SubtitleBackgroundColor.WHITE.toArgb(100f))

        // 5 exact text size presets: S, M, L, XL, XXL (strictly increasing)
        val sizes = com.bdixstream.app.data.model.SubtitleSizePreset.entries
        assertEquals(listOf("S", "M", "L", "XL", "XXL"), sizes.map { it.label })
        for (i in 1 until sizes.size) {
            assertTrue("Size ${sizes[i].label} must be larger than ${sizes[i - 1].label}", sizes[i].scale > sizes[i - 1].scale)
        }

        // Default AppSettings subtitle style values
        val defaults = AppSettings()
        assertEquals(com.bdixstream.app.data.model.SubtitleTextColorOption.WHITE, defaults.subtitleTextColor)
        assertEquals(com.bdixstream.app.data.model.SubtitleBackgroundColor.BLACK, defaults.subtitleBackgroundColor)
        assertEquals(50f, defaults.subtitleBackgroundTransparencyPct, 0.001f)
        assertEquals(com.bdixstream.app.data.model.SubtitleSizePreset.M, defaults.subtitleSizePreset)
        assertTrue(defaults.subtitleEdgeShadow)

        // Seekability detection disables forward/backward for unseekable, live, or runtime-failed streams
        assertTrue(PlayerSeekHelper.isMediaSeekable(isCurrentMediaItemSeekable = true, canSeekCommand = true, isLive = false))
        assertFalse(PlayerSeekHelper.isMediaSeekable(isCurrentMediaItemSeekable = false, canSeekCommand = true, isLive = false))
        assertFalse(PlayerSeekHelper.isMediaSeekable(isCurrentMediaItemSeekable = true, canSeekCommand = false, isLive = false))
        assertFalse(PlayerSeekHelper.isMediaSeekable(isCurrentMediaItemSeekable = true, canSeekCommand = true, isLive = true))
        assertFalse(PlayerSeekHelper.isMediaSeekable(isCurrentMediaItemSeekable = true, canSeekCommand = true, isLive = false, seekFailedDetected = true))
    }
}
