package com.bdixstream.app.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * Real-time PCM 16-bit audio gain booster with C1-smooth soft-knee limiting.
 * - Default gain is 3.0x (300% louder) so quiet movie dialogue & 5.1 downmixes sound loud and clear
 *   on phone speakers and headphones without harsh digital clipping.
 * - Supports live, stutter-free switching up to 5.0x (1x, 2x, 3x, 4x, 5x) during playback.
 */
@UnstableApi
class VolumeBoostAudioProcessor(
    initialGain: Float = DEFAULT_GAIN
) : BaseAudioProcessor() {

    @Volatile
    private var gain: Float = initialGain.coerceIn(MIN_GAIN, MAX_GAIN)

    fun getGain(): Float = gain

    fun setGain(newGain: Float) {
        gain = newGain.coerceIn(MIN_GAIN, MAX_GAIN)
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val position = inputBuffer.position()
        val limit = inputBuffer.limit()
        val byteCount = limit - position
        if (byteCount <= 0) return

        val activeGain = gain
        val output = replaceOutputBuffer(byteCount)

        if (activeGain <= 1.001f) {
            output.put(inputBuffer)
            output.flip()
            return
        }

        var idx = position
        val evenLimit = position + (byteCount and 1.inv())
        while (idx < evenLimit) {
            val raw = inputBuffer.getShort(idx).toFloat() / 32768f
            val limited = applyGainWithSoftLimiter(raw, activeGain)
            val pcm = (limited * 32767f)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
            output.putShort(pcm)
            idx += 2
        }
        if (idx < limit) {
            output.put(inputBuffer.get(idx))
        }

        inputBuffer.position(limit)
        output.flip()
    }

    companion object {
        const val MIN_GAIN = 1.0f
        const val DEFAULT_GAIN = 3.0f
        const val MAX_GAIN = 5.0f

        private const val KNEE_THRESHOLD = 0.78f
        private const val KNEE_HEADROOM = 1.0f - KNEE_THRESHOLD

        /**
         * Applies exact linear [gain] below the soft-knee threshold (`0.78` full-scale)
         * and smoothly compresses peaks above `0.78` asymptotically toward `1.0` so dialogue
         * can be boosted up to 5x louder without square-wave clipping or overflow.
         */
        fun applyGainWithSoftLimiter(normalizedSample: Float, gain: Float): Float {
            val boosted = normalizedSample * gain
            val magnitude = abs(boosted)
            if (magnitude <= KNEE_THRESHOLD) return boosted
            val excess = (magnitude - KNEE_THRESHOLD) / KNEE_HEADROOM
            val compressed = KNEE_THRESHOLD + KNEE_HEADROOM * (excess / (1.0f + excess))
            return if (boosted >= 0f) compressed else -compressed
        }
    }
}
