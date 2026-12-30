package com.bdixstream.app.player

import android.content.Context
import android.os.Handler
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.VideoRendererEventListener
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegAudioRenderer
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegLibrary
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegVideoRenderer

/**
 * Custom Media3 RenderersFactory engineered for Bangladesh BDIX/CircleFTP MKV & MP4 files:
 * - Prioritizes FFmpeg software audio decoding (`FfmpegAudioRenderer`) BEFORE platform MediaCodec
 *   so Dolby Digital Plus (EAC3 5.1 / E-AC-3 JOC), AC3 5.1, DTS, DTS-HD, TrueHD, and FLAC
 *   decode reliably on EVERY Android phone (including devices without Dolby hardware licenses).
 * - Attaches a balanced 5.1 / 7.1 -> Stereo `ChannelMixingAudioProcessor` to `DefaultAudioSink`
 *   so surround sound tracks play loud, clear dialog through phone speakers & Bluetooth earbuds
 *   with zero silent channels or sink rejections.
 * - Keeps GPU hardware `MediaCodecVideoRenderer` FIRST for smooth 1080p/4K playback up to 144Hz,
 *   with `FfmpegVideoRenderer` appended as software fallback.
 */
@UnstableApi
class BdixRenderersFactory(context: Context) : DefaultRenderersFactory(context) {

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
            .setAudioProcessors(arrayOf(channelMixer))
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

    override fun buildVideoRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        eventHandler: Handler,
        eventListener: VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long,
        out: ArrayList<Renderer>
    ) {
        // Keep GPU hardware MediaCodecVideoRenderer first for smooth high-Hz playback
        super.buildVideoRenderers(
            context,
            EXTENSION_RENDERER_MODE_OFF,
            mediaCodecSelector,
            enableDecoderFallback,
            eventHandler,
            eventListener,
            allowedVideoJoiningTimeMs,
            out
        )

        // Add FFmpeg software video renderer as fallback for legacy codecs
        runCatching {
            if (FfmpegLibrary.isAvailable()) {
                out.add(
                    FfmpegVideoRenderer(
                        allowedVideoJoiningTimeMs,
                        eventHandler,
                        eventListener,
                        MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY
                    )
                )
            }
        }
    }

    companion object {
        /**
         * Builds normalized surround -> stereo downmix matrices (index = inputCh * 2 + outputCh):
         * Ensures 5.1 (EAC3/AC3/DTS), 6.1, and 7.1 (TrueHD/EAC3-JOC) center dialogue + surround
         * channels mix cleanly into 2ch stereo without clipping or AudioTrack rejection.
         */
        fun buildSurroundDownmixMatrices(): List<ChannelMixingMatrix> = listOf(
            ChannelMixingMatrix.create(1, 2),
            ChannelMixingMatrix.create(2, 2),
            // 3.0 (FL, FR, FC) -> Stereo
            ChannelMixingMatrix(
                3,
                2,
                floatArrayOf(
                    0.58f, 0.00f, // FL
                    0.00f, 0.58f, // FR
                    0.42f, 0.42f  // FC
                )
            ),
            // 4.0 (FL, FR, SL, SR) -> Stereo
            ChannelMixingMatrix(
                4,
                2,
                floatArrayOf(
                    0.55f, 0.00f, // FL
                    0.00f, 0.55f, // FR
                    0.45f, 0.00f, // SL
                    0.00f, 0.45f  // SR
                )
            ),
            // 5.0 (FL, FR, FC, SL, SR) -> Stereo
            ChannelMixingMatrix(
                5,
                2,
                floatArrayOf(
                    0.42f, 0.00f, // FL
                    0.00f, 0.42f, // FR
                    0.30f, 0.30f, // FC (clear dialogue)
                    0.28f, 0.00f, // SL
                    0.00f, 0.28f  // SR
                )
            ),
            // 5.1 (FL, FR, FC, LFE, SL, SR) -> Stereo (EAC3 5.1 / AC3 5.1 / DTS 5.1)
            ChannelMixingMatrix(
                6,
                2,
                floatArrayOf(
                    0.38f, 0.00f, // FL
                    0.00f, 0.38f, // FR
                    0.27f, 0.27f, // FC (clear dialogue)
                    0.10f, 0.10f, // LFE (balanced bass)
                    0.25f, 0.00f, // SL
                    0.00f, 0.25f  // SR
                )
            ),
            // 6.1 (FL, FR, FC, LFE, BC, SL, SR) -> Stereo
            ChannelMixingMatrix(
                7,
                2,
                floatArrayOf(
                    0.34f, 0.00f, // FL
                    0.00f, 0.34f, // FR
                    0.25f, 0.25f, // FC
                    0.09f, 0.09f, // LFE
                    0.12f, 0.12f, // BC
                    0.20f, 0.00f, // SL
                    0.00f, 0.20f  // SR
                )
            ),
            // 7.1 (FL, FR, FC, LFE, BL, BR, SL, SR) -> Stereo (EAC3-JOC / TrueHD 7.1)
            ChannelMixingMatrix(
                8,
                2,
                floatArrayOf(
                    0.32f, 0.00f, // FL
                    0.00f, 0.32f, // FR
                    0.24f, 0.24f, // FC
                    0.08f, 0.08f, // LFE
                    0.18f, 0.00f, // BL
                    0.00f, 0.18f, // BR
                    0.18f, 0.00f, // SL
                    0.00f, 0.18f  // SR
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
