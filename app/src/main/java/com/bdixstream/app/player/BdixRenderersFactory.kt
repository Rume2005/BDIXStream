package com.bdixstream.app.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.text.TextOutput

/**
 * Custom Media3 RenderersFactory engineered for Bangladesh BDIX/CircleFTP MKV & MP4 files:
 * - Uses official 16 KB page-aligned Media3 FFmpeg audio decoder (`androidx.media3.decoder.ffmpeg`)
 *   FIRST before platform MediaCodec so Dolby Digital Plus (EAC3 5.1 / E-AC-3 JOC), AC3 5.1, DTS,
 *   DTS-HD, TrueHD, and FLAC decode reliably on Android 7 through Android 17.
 * - Chains a dialogue-enhanced 5.1 / 7.1 -> Stereo `ChannelMixingAudioProcessor` followed by
 *   `VolumeBoostAudioProcessor` (3.0x default loud boost with soft limiter) on `DefaultAudioSink`.
 * - Wraps text renderers with `SubtitleSyncRenderer` for real-time subtitle sync offset adjustment.
 * - Keeps GPU hardware `MediaCodecVideoRenderer` for smooth 1080p/4K playback up to 144Hz.
 */
@UnstableApi
class BdixRenderersFactory(
    context: Context,
    private val volumeBoostProcessor: VolumeBoostAudioProcessor = VolumeBoostAudioProcessor(),
    private val subtitleDelayMsProvider: () -> Long = { 0L }
) : DefaultRenderersFactory(context) {

    init {
        setEnableDecoderFallback(true)
        setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink {
        val channelMixer = createSurroundDownmixProcessor()
        return DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(false)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessors(arrayOf(channelMixer, volumeBoostProcessor))
            .build()
    }

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>
    ) {
        // Place FFmpeg audio renderer FIRST so EAC3 5.1 / AC3 / DTS / TrueHD never hit
        // broken/silent vendor MediaCodec passthrough decoders on Android phones.
        val ffmpegLoaded = runCatching {
            if (FfmpegLibrary.isAvailable()) {
                out.add(FfmpegAudioRenderer(eventHandler, eventListener, audioSink))
                true
            } else false
        }.getOrDefault(false)

        super.buildAudioRenderers(
            context,
            EXTENSION_RENDERER_MODE_OFF,
            mediaCodecSelector,
            enableDecoderFallback,
            audioSink,
            eventHandler,
            eventListener,
            out
        )

        if (!ffmpegLoaded) {
            runCatching {
                out.add(FfmpegAudioRenderer(eventHandler, eventListener, audioSink))
            }
        }
    }

    override fun buildTextRenderers(
        context: Context,
        output: TextOutput,
        outputLooper: Looper,
        extensionRendererMode: Int,
        out: ArrayList<Renderer>
    ) {
        val rawTextRenderers = ArrayList<Renderer>()
        super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, rawTextRenderers)
        rawTextRenderers.forEach { renderer ->
            out.add(SubtitleSyncRenderer(renderer) { subtitleDelayMsProvider() * 1_000L })
        }
    }

    companion object {
        /**
         * Builds dialogue-enhanced surround -> stereo downmix matrices (index = inputCh * 2 + outputCh):
         * Ensures 5.1 (EAC3/AC3/DTS), 6.1, and 7.1 (TrueHD/EAC3-JOC) center dialogue + surround
         * channels mix cleanly into 2ch stereo before the 3x VolumeBoostAudioProcessor.
         */
        fun buildSurroundDownmixMatrices(): List<ChannelMixingMatrix> = listOf(
            ChannelMixingMatrix.create(1, 2),
            ChannelMixingMatrix.create(2, 2),
            // 3.0 (FL, FR, FC) -> Stereo
            ChannelMixingMatrix(
                3,
                2,
                floatArrayOf(
                    0.55f, 0.00f, // FL
                    0.00f, 0.55f, // FR
                    0.45f, 0.45f  // FC (clear dialogue)
                )
            ),
            // 4.0 (FL, FR, SL, SR) -> Stereo
            ChannelMixingMatrix(
                4,
                2,
                floatArrayOf(
                    0.56f, 0.00f, // FL
                    0.00f, 0.56f, // FR
                    0.44f, 0.00f, // SL
                    0.00f, 0.44f  // SR
                )
            ),
            // 5.0 (FL, FR, FC, SL, SR) -> Stereo
            ChannelMixingMatrix(
                5,
                2,
                floatArrayOf(
                    0.40f, 0.00f, // FL
                    0.00f, 0.40f, // FR
                    0.36f, 0.36f, // FC (clear dialogue)
                    0.24f, 0.00f, // SL
                    0.00f, 0.24f  // SR
                )
            ),
            // 5.1 (FL, FR, FC, LFE, SL, SR) -> Stereo (EAC3 5.1 / AC3 5.1 / DTS 5.1)
            ChannelMixingMatrix(
                6,
                2,
                floatArrayOf(
                    0.36f, 0.00f, // FL
                    0.00f, 0.36f, // FR
                    0.34f, 0.34f, // FC (strong center dialogue)
                    0.10f, 0.10f, // LFE (balanced bass)
                    0.20f, 0.00f, // SL
                    0.00f, 0.20f  // SR
                )
            ),
            // 6.1 (FL, FR, FC, LFE, BC, SL, SR) -> Stereo
            ChannelMixingMatrix(
                7,
                2,
                floatArrayOf(
                    0.32f, 0.00f, // FL
                    0.00f, 0.32f, // FR
                    0.31f, 0.31f, // FC
                    0.09f, 0.09f, // LFE
                    0.12f, 0.12f, // BC
                    0.16f, 0.00f, // SL
                    0.00f, 0.16f  // SR
                )
            ),
            // 7.1 (FL, FR, FC, LFE, BL, BR, SL, SR) -> Stereo (EAC3-JOC / TrueHD 7.1)
            ChannelMixingMatrix(
                8,
                2,
                floatArrayOf(
                    0.30f, 0.00f, // FL
                    0.00f, 0.30f, // FR
                    0.30f, 0.30f, // FC
                    0.08f, 0.08f, // LFE
                    0.16f, 0.00f, // BL
                    0.00f, 0.16f, // BR
                    0.16f, 0.00f, // SL
                    0.00f, 0.16f  // SR
                )
            )
        )

        fun createSurroundDownmixProcessor(): ChannelMixingAudioProcessor {
            val processor = ChannelMixingAudioProcessor()
            buildSurroundDownmixMatrices().forEach { matrix ->
                processor.putChannelMixingMatrix(matrix)
            }
            return processor
        }
    }
}
