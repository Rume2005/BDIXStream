package com.bdixstream.app.player

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.Renderer

/**
 * Delegating Media3 text [Renderer] wrapper that shifts subtitle presentation time dynamically
 * in microseconds for both embedded MKV/MP4 tracks and external FTP / phone-storage subtitle files.
 *
 * - Positive delay (+ms): subtitles appear LATER (passes `positionUs - delayUs` to delegate).
 * - Negative delay (-ms): subtitles appear EARLIER (passes `positionUs + |delayUs|` to delegate).
 */
@UnstableApi
class SubtitleSyncRenderer(
    private val delegate: Renderer,
    private val offsetUsProvider: () -> Long
) : Renderer by delegate {

    override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
        val adjusted = computeAdjustedPositionUs(positionUs, offsetUsProvider())
        delegate.render(adjusted, elapsedRealtimeUs)
    }

    override fun resetPosition(positionUs: Long) {
        val adjusted = computeAdjustedPositionUs(positionUs, offsetUsProvider())
        delegate.resetPosition(adjusted)
    }

    companion object {
        fun computeAdjustedPositionUs(positionUs: Long, delayUs: Long): Long {
            return (positionUs - delayUs).coerceAtLeast(0L)
        }
    }
}
