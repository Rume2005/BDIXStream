package com.bdixstream.app.player

import android.app.PictureInPictureParams
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultAllocator
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.extractor.ts.TsExtractor
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.bdixstream.app.BdixStreamApplication
import com.bdixstream.app.data.local.EpisodeEntity
import com.bdixstream.app.data.model.AppSettings
import com.bdixstream.app.data.model.ExternalTrack
import com.bdixstream.app.data.model.ThemeMode
import com.bdixstream.app.data.remote.BdixNetworkFactory
import com.bdixstream.app.ui.DisplayRefreshRateHelper
import com.bdixstream.app.ui.components.CastBottomSheet
import com.bdixstream.app.ui.theme.BdixColors
import com.bdixstream.app.ui.theme.BdixStreamTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.util.Locale
import kotlin.math.roundToInt

class PlayerActivity : ComponentActivity() {

    private var exoPlayer: ExoPlayer? = null
    private var mediaId: String = ""
    private var currentEpisodeId: String? = null
    private var seriesEpisodes: List<EpisodeEntity> = emptyList()
    private var preferredRefreshRateHz: Int = 0
    private val trackJson = Json { ignoreUnknownKeys = true }

    @OptIn(UnstableApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enterImmersiveMode()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val appContainer = (application as BdixStreamApplication).container
        lifecycleScope.launch {
            val prefs = appContainer.settingsStore.getSettings()
            preferredRefreshRateHz = prefs.preferredRefreshRateHz
            DisplayRefreshRateHelper.applyRefreshRate(this@PlayerActivity, preferredRefreshRateHz)
        }
        mediaId = intent.getStringExtra(EXTRA_MEDIA_ID).orEmpty()
        currentEpisodeId = intent.getStringExtra(EXTRA_EPISODE_ID)
        val initialTitle = intent.getStringExtra(EXTRA_TITLE) ?: "Streamer"
        val initialSubtitleText = intent.getStringExtra(EXTRA_SUBTITLE_TEXT).orEmpty()
        val initialStreamUrl = intent.getStringExtra(EXTRA_STREAM_URL).orEmpty()
        val initialSubTracksJson = intent.getStringExtra(EXTRA_SUBTITLE_TRACKS_JSON) ?: "[]"
        val initialAudioTracksJson = intent.getStringExtra(EXTRA_AUDIO_TRACKS_JSON) ?: "[]"
        val initialPositionMs = intent.getLongExtra(EXTRA_START_POSITION_MS, 0L)
        val qualityBadge = intent.getStringExtra(EXTRA_QUALITY).orEmpty()

        // Uncapped gigabit bandwidth meter so Media3 never throttles bitrate or adaptive tracks on BDIX
        val bandwidthMeter = DefaultBandwidthMeter.Builder(this)
            .setInitialBitrateEstimate(1_000_000_000L)
            .build()

        val initialSubTracks = runCatching { trackJson.decodeFromString<List<ExternalTrack>>(initialSubTracksJson) }.getOrDefault(emptyList())
        val initialAudioTracks = runCatching { trackJson.decodeFromString<List<ExternalTrack>>(initialAudioTracksJson) }.getOrDefault(emptyList())

        val httpFactory = OkHttpDataSource.Factory(appContainer.streamingHttpClient)
            .setUserAgent(BdixNetworkFactory.USER_AGENT)
            .setTransferListener(bandwidthMeter)
        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)

        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
            .setMp4ExtractorFlags(Mp4Extractor.FLAG_WORKAROUND_IGNORE_EDIT_LISTS)
            .setTsExtractorFlags(
                DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                    DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
            )
            .setTsExtractorTimestampSearchBytes(TsExtractor.DEFAULT_TIMESTAMP_SEARCH_BYTES * 4)

        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)

        // Official 16 KB FFmpeg audio decoder (EAC3 5.1 / E-AC-3 JOC / AC3 / DTS / TrueHD) + 5.1->Stereo + 3x loud boost
        val volumeBoostProcessor = VolumeBoostAudioProcessor(VolumeBoostAudioProcessor.DEFAULT_GAIN)
        val renderersFactory = BdixRenderersFactory(this, volumeBoostProcessor)

        // Uncapped bandwidth load control: ZERO byte ceiling (C.LENGTH_UNSET), 256 KB allocator chunks,
        // fast 1s startup, and up to 120s read-ahead buffer at full BDIX line speed
        val loadControl = DefaultLoadControl.Builder()
            .setAllocator(DefaultAllocator(true, 256 * 1024))
            .setBufferDurationsMs(
                /* minBufferMs = */ 30_000,
                /* maxBufferMs = */ 120_000,
                /* bufferForPlaybackMs = */ 1_000,
                /* bufferForPlaybackAfterRebufferMs = */ 2_000
            )
            .setTargetBufferBytes(C.LENGTH_UNSET)
            .setBackBuffer(15_000, true)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        // Uncapped bitrate + allow multi-channel EAC3 5.1 / E-AC-3 JOC / AC3 / DTS tracks
        val trackSelector = DefaultTrackSelector(this).apply {
            parameters = buildUponParameters()
                .setMaxVideoBitrate(Int.MAX_VALUE)
                .setMaxAudioBitrate(Int.MAX_VALUE)
                .setForceHighestSupportedBitrate(true)
                .setExceedAudioConstraintsIfNecessary(true)
                .setExceedRendererCapabilitiesIfNecessary(true)
                .setAllowAudioMixedChannelCountAdaptiveness(true)
                .setAllowAudioMixedMimeTypeAdaptiveness(true)
                .build()
        }

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setTrackSelector(trackSelector)
            .setBandwidthMeter(bandwidthMeter)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .build().apply {
                // Fast, responsive keyframe seeking for large BDIX MKV/MP4/TS files (e.g. Odyssey 2026)
                setSeekParameters(SeekParameters.CLOSEST_SYNC)
            }

        exoPlayer = player

        setContent {
            val prefs by appContainer.settingsStore.settingsFlow.collectAsState(initial = AppSettings())
            BdixStreamTheme(
                themeMode = ThemeMode.DARK,
                amoledPitchBlack = prefs.amoledPitchBlack,
                dynamicThemeEnabled = prefs.dynamicThemeEnabled,
                dynamicColorOption = prefs.dynamicColorOption
            ) {
            val scope = rememberCoroutineScope()
            val castState by appContainer.castManager.state.collectAsState()
            var showCastSheet by remember { mutableStateOf(false) }
            var audioBoostGain by remember { mutableFloatStateOf(volumeBoostProcessor.getGain()) }

            var displayTitle by remember { mutableStateOf(initialTitle) }
            var displaySubtitle by remember { mutableStateOf(initialSubtitleText) }
            var activeStreamUrl by remember { mutableStateOf(initialStreamUrl) }
            var resolvedPlayableUrl by remember { mutableStateOf(initialStreamUrl) }
            var fallbackStreamUrl by remember { mutableStateOf<String?>(null) }
            var usedFallbackForCurrent by remember { mutableStateOf(false) }
            var ftpSubtitles by remember { mutableStateOf(initialSubTracks) }
            var ftpAudioTracks by remember { mutableStateOf(initialAudioTracks) }
            var selectedExternalAudioUrl by remember { mutableStateOf<String?>(null) }
            var nextEpisode by remember { mutableStateOf<EpisodeEntity?>(null) }
            var resolvingStatus by remember { mutableStateOf<String?>("Connecting to CircleFTP / BDIX server...") }
            var customError by remember { mutableStateOf<String?>(null) }

            fun resolveLocalProxy(url: String): String =
                if (url.startsWith("ftp://", ignoreCase = true)) appContainer.ftpProxy.registerFtpUrl(url)
                else BdixNetworkFactory.normalizeMediaUrl(url)

            fun buildConfiguredMediaItem(videoUrl: String, subs: List<ExternalTrack>): MediaItem {
                val builder = MediaItem.Builder().setUri(Uri.parse(videoUrl))
                if (subs.isNotEmpty()) {
                    val configs = subs.mapIndexed { idx, track ->
                        val resolvedSub = resolveLocalProxy(track.url)
                        val mime = when {
                            track.mimeType.isNotBlank() -> track.mimeType
                            resolvedSub.endsWith(".vtt", true) -> MimeTypes.TEXT_VTT
                            resolvedSub.endsWith(".ass", true) || resolvedSub.endsWith(".ssa", true) -> MimeTypes.TEXT_SSA
                            else -> MimeTypes.APPLICATION_SUBRIP
                        }
                        MediaItem.SubtitleConfiguration.Builder(Uri.parse(resolvedSub))
                            .setId("ftp_sub_$idx")
                            .setMimeType(mime)
                            .setLabel(track.label)
                            .setLanguage(languageToIsoCode(track.language))
                            .setSelectionFlags(if (idx == 0) C.SELECTION_FLAG_DEFAULT else 0)
                            .build()
                    }
                    builder.setSubtitleConfigurations(configs)
                }
                return builder.build()
            }

            fun loadPlayerSource(
                videoUrl: String,
                subs: List<ExternalTrack>,
                externalAudioTrack: ExternalTrack?,
                resumeMs: Long
            ) {
                val mediaItem = buildConfiguredMediaItem(videoUrl, subs)
                if (externalAudioTrack == null) {
                    selectedExternalAudioUrl = null
                    player.setMediaItem(mediaItem)
                } else {
                    selectedExternalAudioUrl = externalAudioTrack.url
                    val resolvedAudioUrl = resolveLocalProxy(externalAudioTrack.url)
                    val videoSource = mediaSourceFactory.createMediaSource(mediaItem)
                    val audioSource = ProgressiveMediaSource.Factory(dataSourceFactory, extractorsFactory)
                        .createMediaSource(MediaItem.fromUri(Uri.parse(resolvedAudioUrl)))
                    val merged = MergingMediaSource(true, videoSource, audioSource)
                    player.setMediaSource(merged)
                }
                player.prepare()
                if (resumeMs > 2_000L) {
                    player.seekTo(resumeMs)
                }
                player.playWhenReady = true
            }

            fun playSourceAsync(
                url: String,
                knownSubs: List<ExternalTrack>,
                knownAudios: List<ExternalTrack>,
                resumeMs: Long
            ) {
                scope.launch {
                    customError = null
                    usedFallbackForCurrent = false
                    fallbackStreamUrl = null
                    resolvingStatus = "Connecting to CircleFTP / BDIX stream..."

                    // If launched directly from Home/Hero with a preloaded `circleftp://resolve?...`
                    // or `/api/posts/{id}` link, hydrate the real CircleFTP stream & episodes first!
                    var targetInputUrl = url
                    val isCirclePlaceholder = com.bdixstream.app.data.remote.CircleFtpApi.isCircleResolveUrl(url) ||
                        url.contains("/api/posts/", ignoreCase = true)
                    if (mediaId.isNotBlank() && isCirclePlaceholder) {
                        val hydrated = runCatching {
                            appContainer.repository.ensureRealTimeDetailsLoaded(mediaId)
                        }.getOrNull()
                        if (hydrated != null &&
                            !com.bdixstream.app.data.remote.CircleFtpApi.isCircleResolveUrl(hydrated.streamUrl) &&
                            !hydrated.streamUrl.contains("/api/posts/", ignoreCase = true)
                        ) {
                            targetInputUrl = hydrated.streamUrl
                            activeStreamUrl = hydrated.streamUrl
                            val eps = appContainer.repository.getEpisodesForSeries(mediaId)
                            if (eps.isNotEmpty()) {
                                seriesEpisodes = eps
                                if (currentEpisodeId.isNullOrBlank()) {
                                    currentEpisodeId = eps.first().id
                                    displaySubtitle = "${eps.first().episodeCode} • ${eps.first().title}"
                                    nextEpisode = eps.getOrNull(1)
                                }
                            }
                        }
                    }

                    val preflight = appContainer.repository.resolvePlayableStream(targetInputUrl, knownSubs, knownAudios)
                    val targetUrl = preflight.playableUrl
                    val allSubs = preflight.subtitleTracks
                    val allAudios = preflight.audioTracks

                    if (preflight.diagnosticNote != null && (
                            targetUrl.endsWith("/") ||
                                targetUrl.contains("/api/posts/", ignoreCase = true) ||
                                com.bdixstream.app.data.remote.CircleFtpApi.isCircleResolveUrl(targetUrl)
                            )
                    ) {
                        resolvingStatus = null
                        customError = "${preflight.diagnosticNote}\nSource: http://new.circleftp.net/"
                        return@launch
                    }

                    val finalVideoUrl = resolveLocalProxy(targetUrl)
                    val finalFallback = preflight.fallbackUrl?.let { resolveLocalProxy(it) }?.takeIf { it != finalVideoUrl }
                    resolvedPlayableUrl = finalVideoUrl
                    fallbackStreamUrl = finalFallback
                    ftpSubtitles = allSubs
                    ftpAudioTracks = allAudios
                    resolvingStatus = null

                    loadPlayerSource(
                        videoUrl = finalVideoUrl,
                        subs = allSubs,
                        externalAudioTrack = null,
                        resumeMs = resumeMs
                    )
                }
            }

            LaunchedEffect(Unit) {
                playSourceAsync(initialStreamUrl, initialSubTracks, initialAudioTracks, initialPositionMs)
                if (mediaId.isNotBlank() && !currentEpisodeId.isNullOrBlank()) {
                    seriesEpisodes = appContainer.repository.getEpisodesForSeries(mediaId)
                    val curIdx = seriesEpisodes.indexOfFirst { it.id == currentEpisodeId }
                    if (curIdx >= 0 && curIdx + 1 < seriesEpisodes.size) {
                        nextEpisode = seriesEpisodes[curIdx + 1]
                    }
                }
            }

            LaunchedEffect(player) {
                while (true) {
                    delay(8_000L)
                    saveProgress(player)
                }
            }

            BdixCinemaPlayerScreen(
                player = player,
                title = displayTitle,
                subtitle = displaySubtitle,
                quality = qualityBadge,
                resolvingStatus = resolvingStatus,
                externalError = customError,
                isCastConnected = castState.connectedDevice != null,
                audioBoostGain = audioBoostGain,
                ftpAudioTracks = ftpAudioTracks,
                ftpSubtitleTracks = ftpSubtitles,
                selectedExternalAudioUrl = selectedExternalAudioUrl,
                nextEpisode = nextEpisode,
                onCycleAudioBoost = {
                    val nextGain = when {
                        audioBoostGain >= 2.9f -> 1.0f
                        audioBoostGain < 1.5f -> 2.0f
                        else -> 3.0f
                    }
                    volumeBoostProcessor.setGain(nextGain)
                    audioBoostGain = nextGain
                    nextGain
                },
                onTryFallbackStream = {
                    val alt = fallbackStreamUrl
                    if (!usedFallbackForCurrent && !alt.isNullOrBlank() && alt != resolvedPlayableUrl) {
                        usedFallbackForCurrent = true
                        resolvedPlayableUrl = alt
                        val curPos = player.currentPosition.coerceAtLeast(0L)
                        loadPlayerSource(
                            videoUrl = alt,
                            subs = ftpSubtitles,
                            externalAudioTrack = null,
                            resumeMs = curPos
                        )
                        true
                    } else {
                        false
                    }
                },
                onSelectExternalAudio = { extAudio ->
                    val curPos = player.currentPosition.coerceAtLeast(0L)
                    loadPlayerSource(
                        videoUrl = resolvedPlayableUrl,
                        subs = ftpSubtitles,
                        externalAudioTrack = extAudio,
                        resumeMs = curPos
                    )
                },
                onBack = {
                    saveProgress(player)
                    finish()
                },
                onRetry = {
                    playSourceAsync(activeStreamUrl, ftpSubtitles, ftpAudioTracks, player.currentPosition.coerceAtLeast(0L))
                },
                onCopyUrl = {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Streamer URL", resolvedPlayableUrl))
                    Toast.makeText(this, "Copied stream URL", Toast.LENGTH_SHORT).show()
                },
                onNextEpisode = { ep ->
                    saveProgress(player)
                    currentEpisodeId = ep.id
                    displaySubtitle = "${ep.episodeCode} • ${ep.title}"
                    activeStreamUrl = ep.streamUrl
                    playSourceAsync(ep.streamUrl, ep.subtitleTracks(), ep.audioTracks(), ep.lastPositionMs)
                    val nextIdx = seriesEpisodes.indexOfFirst { it.id == ep.id } + 1
                    nextEpisode = seriesEpisodes.getOrNull(nextIdx)
                },
                onOpenCast = {
                    showCastSheet = true
                    scope.launch { appContainer.castManager.discoverDevices() }
                },
                onEnterPip = { enterPipIfSupported() },
                onBeginGesture = { beginGestureAdjust() },
                onEndGesture = { endGestureAdjust() },
                onAdjustBrightness = { delta -> adjustBrightness(delta) },
                onAdjustVolume = { delta -> adjustVolume(delta) }
            )

            if (showCastSheet) {
                CastBottomSheet(
                    castState = castState,
                    activeTitle = displayTitle,
                    activeStreamUrl = resolvedPlayableUrl,
                    onRefreshDevices = { scope.launch { appContainer.castManager.discoverDevices() } },
                    onSelectAndCast = { dev ->
                        scope.launch {
                            val ok = appContainer.castManager.castMedia(dev, displayTitle, resolvedPlayableUrl)
                            if (ok) player.pause()
                        }
                    },
                    onStopCast = { scope.launch { appContainer.castManager.stopCasting() } },
                    onOpenSystemCast = { appContainer.castManager.openAndroidSystemCast(this) },
                    onDismiss = { showCastSheet = false }
                )
            }
            }
        }
    }

    private var gestureVolumeFraction: Float = -1f
    private var gestureBrightnessFraction: Float = -1f

    override fun onResume() {
        super.onResume()
        DisplayRefreshRateHelper.applyRefreshRate(this, preferredRefreshRateHz)
    }

    override fun onPause() {
        super.onPause()
        exoPlayer?.let {
            saveProgress(it)
            if (!isInPictureInPictureMode) {
                it.pause()
            }
        }
    }

    override fun onDestroy() {
        exoPlayer?.let {
            saveProgress(it)
            it.release()
        }
        exoPlayer = null
        super.onDestroy()
    }

    private fun saveProgress(player: ExoPlayer) {
        if (mediaId.isBlank()) return
        val pos = player.currentPosition.coerceAtLeast(0L)
        val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        if (pos <= 0L) return
        val repo = (application as BdixStreamApplication).container.repository
        lifecycleScope.launch {
            repo.savePlaybackProgress(mediaId, currentEpisodeId, pos, dur)
        }
    }

    private fun enterImmersiveMode() {
        runCatching {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val lp = window.attributes
                lp.layoutInDisplayCutoutMode =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    } else {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                window.attributes = lp
            }
            WindowInsetsControllerCompat(window, window.decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
    }

    private fun enterPipIfSupported() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            }
        }
    }

    private fun beginGestureAdjust() {
        runCatching {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            gestureVolumeFraction = (curVol.toFloat() / maxVol.toFloat()).coerceIn(0f, 1f)

            val curBright = window.attributes.screenBrightness
            gestureBrightnessFraction = if (curBright < 0f) 0.5f else curBright.coerceIn(0.05f, 1f)
        }
    }

    private fun endGestureAdjust() {
        gestureVolumeFraction = -1f
        gestureBrightnessFraction = -1f
    }

    private fun adjustBrightness(delta: Float): Float {
        if (gestureBrightnessFraction < 0f) beginGestureAdjust()
        gestureBrightnessFraction = (gestureBrightnessFraction + delta).coerceIn(0.05f, 1.0f)
        runCatching {
            val lp = window.attributes
            lp.screenBrightness = gestureBrightnessFraction
            window.attributes = lp
        }
        return gestureBrightnessFraction
    }

    private fun adjustVolume(delta: Float): Float {
        return runCatching {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            if (gestureVolumeFraction < 0f) {
                val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                gestureVolumeFraction = (curVol.toFloat() / maxVol.toFloat()).coerceIn(0f, 1f)
            }
            gestureVolumeFraction = (gestureVolumeFraction + delta).coerceIn(0f, 1f)
            val targetStep = (gestureVolumeFraction * maxVol).roundToInt().coerceIn(0, maxVol)
            if (targetStep > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && audioManager.isStreamMute(AudioManager.STREAM_MUSIC)) {
                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
            }
            if (audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) != targetStep) {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetStep, 0)
            }
            gestureVolumeFraction
        }.getOrDefault(gestureVolumeFraction.coerceIn(0f, 1f))
    }

    companion object {
        private const val EXTRA_MEDIA_ID = "media_id"
        private const val EXTRA_EPISODE_ID = "episode_id"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_SUBTITLE_TEXT = "subtitle_text"
        private const val EXTRA_STREAM_URL = "stream_url"
        private const val EXTRA_SUBTITLE_TRACKS_JSON = "subtitle_tracks_json"
        private const val EXTRA_AUDIO_TRACKS_JSON = "audio_tracks_json"
        private const val EXTRA_START_POSITION_MS = "start_position_ms"
        private const val EXTRA_QUALITY = "quality"

        fun createIntent(
            context: Context,
            mediaId: String,
            title: String,
            streamUrl: String,
            subtitleText: String = "",
            subtitleTracksJson: String = "[]",
            audioTracksJson: String = "[]",
            episodeId: String? = null,
            startPositionMs: Long = 0L,
            quality: String? = null
        ): Intent = Intent(context, PlayerActivity::class.java).apply {
            putExtra(EXTRA_MEDIA_ID, mediaId)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_STREAM_URL, streamUrl)
            putExtra(EXTRA_SUBTITLE_TEXT, subtitleText)
            putExtra(EXTRA_SUBTITLE_TRACKS_JSON, subtitleTracksJson)
            putExtra(EXTRA_AUDIO_TRACKS_JSON, audioTracksJson)
            putExtra(EXTRA_EPISODE_ID, episodeId)
            putExtra(EXTRA_START_POSITION_MS, startPositionMs)
            putExtra(EXTRA_QUALITY, quality)
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun BdixCinemaPlayerScreen(
    player: ExoPlayer,
    title: String,
    subtitle: String,
    quality: String,
    resolvingStatus: String?,
    externalError: String?,
    isCastConnected: Boolean,
    audioBoostGain: Float,
    ftpAudioTracks: List<ExternalTrack>,
    ftpSubtitleTracks: List<ExternalTrack>,
    selectedExternalAudioUrl: String?,
    nextEpisode: EpisodeEntity?,
    onCycleAudioBoost: () -> Float,
    onTryFallbackStream: () -> Boolean,
    onSelectExternalAudio: (ExternalTrack?) -> Unit,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onCopyUrl: () -> Unit,
    onNextEpisode: (EpisodeEntity) -> Unit,
    onOpenCast: () -> Unit,
    onEnterPip: () -> Unit,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onAdjustBrightness: (Float) -> Float,
    onAdjustVolume: (Float) -> Float
) {
    var controlsVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var playerError by remember { mutableStateOf<String?>(null) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPosition by remember { mutableFloatStateOf(0f) }

    var speedIndex by remember { mutableIntStateOf(1) }
    val speeds = remember { listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var currentTracks by remember { mutableStateOf(Tracks.EMPTY) }
    var hudMessage by remember { mutableStateOf<String?>(null) }
    var hudIsBrightness by remember { mutableStateOf(false) }

    val displayError = externalError ?: playerError
    val latestTryFallback by androidx.compose.runtime.rememberUpdatedState(onTryFallbackStream)

    fun seekByDelta(deltaMs: Long) {
        val rawDur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: durationMs
        val target = PlayerSeekHelper.computeTargetPositionMs(
            currentPositionMs = player.currentPosition,
            durationMs = rawDur,
            deltaMs = deltaMs
        )
        player.seekTo(target)
        currentPosMs = target
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }

            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    playerError = null
                    val d = player.duration
                    if (d != C.TIME_UNSET && d > 0L) durationMs = d
                    currentPosMs = player.currentPosition.coerceAtLeast(0L)
                }
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                val d = player.duration
                if (d != C.TIME_UNSET && d > 0L) {
                    durationMs = d
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (!isScrubbing) {
                    currentPosMs = newPosition.positionMs.coerceAtLeast(0L)
                }
            }

            override fun onTracksChanged(tracks: Tracks) { currentTracks = tracks }

            override fun onPlayerError(error: PlaybackException) {
                if (latestTryFallback()) {
                    isBuffering = true
                    playerError = null
                    hudIsBrightness = false
                    hudMessage = "Switching to CircleFTP Direct IP..."
                    return
                }
                isBuffering = false
                val cause = error.cause
                val detail = when (cause) {
                    is HttpDataSource.InvalidResponseCodeException ->
                        "HTTP ${cause.responseCode} from BDIX server (${cause.responseMessage ?: "Stream refused"})"
                    is HttpDataSource.HttpDataSourceException ->
                        "Unable to connect to BDIX stream: ${cause.cause?.message ?: cause.message ?: "Check BDIX Wi-Fi"}"
                    else ->
                        error.localizedMessage ?: "Playback codec/stream error (${error.errorCodeName})"
                }
                playerError = detail
                controlsVisible = true
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(player) {
        while (true) {
            if (!isScrubbing) {
                currentPosMs = player.currentPosition.coerceAtLeast(0L)
                val d = player.duration
                if (d != C.TIME_UNSET && d > 0L) {
                    durationMs = d
                }
            }
            delay(400L)
        }
    }

    LaunchedEffect(controlsVisible, isPlaying) {
        if (controlsVisible && isPlaying && displayError == null && resolvingStatus == null) {
            delay(4_000L)
            controlsVisible = false
        }
    }

    LaunchedEffect(hudMessage) {
        if (hudMessage != null) {
            delay(1_100L)
            hudMessage = null
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = false
                    this.resizeMode = resizeMode
                    setKeepContentOnPlayerReset(true)
                }
            },
            update = { view -> view.resizeMode = resizeMode },
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible },
                        onDoubleTap = { offset ->
                            if (offset.x < size.width / 2f) {
                                seekByDelta(-10_000L)
                                hudIsBrightness = false
                                hudMessage = "-10s"
                            } else {
                                seekByDelta(+10_000L)
                                hudIsBrightness = false
                                hudMessage = "+10s"
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { onBeginGesture() },
                        onDragEnd = { onEndGesture() },
                        onDragCancel = { onEndGesture() }
                    ) { change, dragAmount ->
                        change.consume()
                        val delta = -dragAmount / (size.height.coerceAtLeast(1) * 0.85f)
                        if (change.position.x < size.width / 2f) {
                            val level = onAdjustBrightness(delta)
                            hudIsBrightness = true
                            hudMessage = "Brightness ${(level * 100f).roundToInt()}%"
                        } else {
                            val level = onAdjustVolume(delta)
                            hudIsBrightness = false
                            hudMessage = "Volume ${(level * 100f).roundToInt()}%"
                        }
                    }
                }
        )

        if ((isBuffering || resolvingStatus != null) && displayError == null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.align(Alignment.Center)
            ) {
                CircularProgressIndicator(color = BdixColors.Crimson, modifier = Modifier.size(44.dp))
                if (resolvingStatus != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(resolvingStatus, color = Color.White, fontSize = 12.sp)
                }
            }
        }

        if (hudMessage != null) {
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 72.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    if (hudMessage!!.startsWith("Brightness") || hudMessage!!.startsWith("Volume") || hudMessage!!.startsWith("Audio")) {
                        Icon(
                            imageVector = if (hudIsBrightness) Icons.Default.Brightness6 else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = null,
                            tint = BdixColors.ImdbGold,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(hudMessage.orEmpty(), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }
        }

        // Built-in player error card (no VLC / external app!)
        if (displayError != null) {
            Surface(
                color = Color(0xF0141923),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 28.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(20.dp)) {
                    Text("Unable to Connect to Stream", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(displayError, color = Color(0xFFB0B8C8), fontSize = 12.sp)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(onClick = {
                            playerError = null
                            onRetry()
                        }) {
                            Text("Retry Stream", color = BdixColors.CrimsonSoft, fontWeight = FontWeight.Bold)
                        }
                        TextButton(onClick = onCopyUrl) {
                            Text("Copy URL", color = Color.White)
                        }
                    }
                }
            }
        }

        // Cinema Overlay Controls
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.78f),
                            0.3f to Color.Transparent,
                            0.7f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.85f)
                        )
                    )
            ) {
                // Top Control Bar: Back, Title, 3x Boost, Speed, Audio Picker, Subtitle Picker, Aspect, PiP, Cast
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (subtitle.isNotBlank() || quality.isNotBlank()) {
                            Text(
                                text = listOf(subtitle, quality).filter { it.isNotBlank() }.joinToString(" • "),
                                color = Color(0xFFCBD5E1),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // 3x Audio Boost Control (defaults to 3x = 300% louder)
                    val boostLabel = "${audioBoostGain.roundToInt()}x"
                    val isBoosted = audioBoostGain > 1.05f
                    TextButton(onClick = {
                        val next = onCycleAudioBoost()
                        hudIsBrightness = false
                        hudMessage = if (next > 1.05f) {
                            "Audio Boost ${next.roundToInt()}x (${(next * 100).roundToInt()}%)"
                        } else {
                            "Audio Normal (1x)"
                        }
                    }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Audio Boost",
                            tint = if (isBoosted) BdixColors.ImdbGold else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = boostLabel,
                            color = if (isBoosted) BdixColors.ImdbGold else Color.White,
                            fontWeight = if (isBoosted) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 12.sp
                        )
                    }

                    TextButton(onClick = {
                        speedIndex = (speedIndex + 1) % speeds.size
                        player.playbackParameters = PlaybackParameters(speeds[speedIndex])
                    }) {
                        Icon(Icons.Default.Speed, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("${speeds[speedIndex]}x", color = Color.White, fontSize = 12.sp)
                    }

                    // Dedicated Multi-Audio Track Picker
                    IconButton(onClick = { showAudioDialog = true }) {
                        Icon(
                            imageVector = Icons.Default.Audiotrack,
                            contentDescription = "Audio Tracks",
                            tint = if (selectedExternalAudioUrl != null) BdixColors.ImdbGold else Color.White
                        )
                    }

                    // Dedicated Multi-Subtitle Track Picker
                    IconButton(onClick = { showSubtitleDialog = true }) {
                        Icon(
                            imageVector = Icons.Default.Subtitles,
                            contentDescription = "Subtitles",
                            tint = if (ftpSubtitleTracks.isNotEmpty()) BdixColors.ImdbGold else Color.White
                        )
                    }

                    IconButton(onClick = {
                        resizeMode = when (resizeMode) {
                            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                        hudMessage = when (resizeMode) {
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
                            AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Fill"
                            else -> "Fit"
                        }
                    }) {
                        Icon(Icons.Default.AspectRatio, contentDescription = "Aspect", tint = Color.White)
                    }

                    IconButton(onClick = onEnterPip) {
                        Icon(Icons.Default.PictureInPictureAlt, contentDescription = "PiP", tint = Color.White)
                    }

                    // Top-right Cast button
                    IconButton(onClick = onOpenCast) {
                        Icon(
                            imageVector = if (isCastConnected) Icons.Default.CastConnected else Icons.Default.Cast,
                            contentDescription = "Cast to TV",
                            tint = if (isCastConnected) BdixColors.Emerald else Color.White
                        )
                    }
                }

                // Center Transport Buttons
                if (!isBuffering && resolvingStatus == null && displayError == null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(32.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        IconButton(
                            onClick = { seekByDelta(-10_000L) },
                            modifier = Modifier.size(50.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape)
                        ) {
                            Icon(Icons.Default.Replay10, contentDescription = "-10s", tint = Color.White, modifier = Modifier.size(28.dp))
                        }

                        IconButton(
                            onClick = { if (player.isPlaying) player.pause() else player.play() },
                            modifier = Modifier.size(64.dp).background(BdixColors.Crimson, CircleShape)
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(36.dp)
                            )
                        }

                        IconButton(
                            onClick = { seekByDelta(+10_000L) },
                            modifier = Modifier.size(50.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape)
                        ) {
                            Icon(Icons.Default.Forward10, contentDescription = "+10s", tint = Color.White, modifier = Modifier.size(28.dp))
                        }
                    }
                }

                // Bottom Seek Bar + Next Episode
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    val hasKnownDuration = durationMs > 0L
                    val safeDuration = durationMs.coerceAtLeast(1L)
                    val sliderVal = when {
                        isScrubbing -> scrubPosition
                        hasKnownDuration -> (currentPosMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                        else -> 0f
                    }

                    Slider(
                        value = sliderVal,
                        enabled = hasKnownDuration,
                        onValueChange = { frac ->
                            if (hasKnownDuration) {
                                isScrubbing = true
                                scrubPosition = frac
                            }
                        },
                        onValueChangeFinished = {
                            if (hasKnownDuration) {
                                val targetMs = (scrubPosition * safeDuration).toLong().coerceIn(0L, durationMs)
                                player.seekTo(targetMs)
                                currentPosMs = targetMs
                            }
                            isScrubbing = false
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = BdixColors.Crimson,
                            activeTrackColor = BdixColors.Crimson,
                            inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val shownPos = if (isScrubbing && hasKnownDuration) {
                            (scrubPosition * safeDuration).toLong()
                        } else {
                            currentPosMs
                        }
                        val durLabel = if (hasKnownDuration) formatDuration(durationMs) else "--:--"
                        Text(
                            text = "${formatDuration(shownPos)} / $durLabel",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )

                        if (nextEpisode != null) {
                            Surface(
                                color = Color.White.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { onNextEpisode(nextEpisode) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Default.SkipNext, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Next: ${nextEpisode.episodeCode}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAudioDialog) {
        AudioTrackPickerDialog(
            player = player,
            tracks = currentTracks,
            ftpAudioTracks = ftpAudioTracks,
            selectedExternalAudioUrl = selectedExternalAudioUrl,
            onSelectExternalAudio = { ext ->
                onSelectExternalAudio(ext)
                showAudioDialog = false
            },
            onDismiss = { showAudioDialog = false }
        )
    }

    if (showSubtitleDialog) {
        SubtitleTrackPickerDialog(
            player = player,
            tracks = currentTracks,
            onDismiss = { showSubtitleDialog = false }
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun AudioTrackPickerDialog(
    player: ExoPlayer,
    tracks: Tracks,
    ftpAudioTracks: List<ExternalTrack>,
    selectedExternalAudioUrl: String?,
    onSelectExternalAudio: (ExternalTrack?) -> Unit,
    onDismiss: () -> Unit
) {
    val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BdixColors.Surface,
        titleContentColor = Color.White,
        textContentColor = Color(0xFFCBD5E1),
        title = { Text("Select Audio Track", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text("Embedded Video Audio", fontWeight = FontWeight.SemiBold, color = BdixColors.ImdbGold, fontSize = 12.sp)

                if (audioGroups.isEmpty()) {
                    Text("Default Audio", color = Color.White, fontSize = 13.sp)
                } else {
                    var counter = 0
                    audioGroups.forEach { group ->
                        for (trackIdx in 0 until group.length) {
                            counter++
                            val fmt = group.getTrackFormat(trackIdx)
                            val label = formatAudioTrackLabel(fmt, counter)
                            val selected = selectedExternalAudioUrl == null && group.isTrackSelected(trackIdx)
                            Text(
                                text = (if (selected) "✓  " else "    ") + label,
                                color = if (selected) Color.White else BdixColors.TextSecondary,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 13.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (selectedExternalAudioUrl != null) {
                                            onSelectExternalAudio(null)
                                        }
                                        player.trackSelectionParameters = player.trackSelectionParameters
                                            .buildUpon()
                                            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIdx))
                                            .build()
                                        onDismiss()
                                    }
                                    .padding(vertical = 7.dp)
                            )
                        }
                    }
                }

                if (ftpAudioTracks.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = BdixColors.SurfaceBorder)
                    Spacer(Modifier.height(4.dp))
                    Text("External FTP Audio Files", fontWeight = FontWeight.SemiBold, color = BdixColors.SkyBlue, fontSize = 12.sp)
                    ftpAudioTracks.forEach { ext ->
                        val selected = selectedExternalAudioUrl == ext.url
                        Text(
                            text = (if (selected) "✓  " else "    ") + ext.label,
                            color = if (selected) BdixColors.ImdbGold else BdixColors.TextPrimary,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectExternalAudio(ext) }
                                .padding(vertical = 7.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = BdixColors.CrimsonSoft) }
        }
    )
}

@OptIn(UnstableApi::class)
@Composable
private fun SubtitleTrackPickerDialog(
    player: ExoPlayer,
    tracks: Tracks,
    onDismiss: () -> Unit
) {
    val textGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
    val subtitlesDisabled = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BdixColors.Surface,
        titleContentColor = Color.White,
        textContentColor = Color(0xFFCBD5E1),
        title = { Text("Select Subtitle Track", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = (if (subtitlesDisabled) "✓  " else "    ") + "Off (Disable Subtitles)",
                    color = if (subtitlesDisabled) Color.White else BdixColors.TextSecondary,
                    fontWeight = if (subtitlesDisabled) FontWeight.Bold else FontWeight.Normal,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            player.trackSelectionParameters = player.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .build()
                            onDismiss()
                        }
                        .padding(vertical = 7.dp)
                )

                if (textGroups.isEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text("No embedded or FTP subtitle files found for this video.", color = BdixColors.TextMuted, fontSize = 12.sp)
                } else {
                    HorizontalDivider(color = BdixColors.SurfaceBorder)
                    var counter = 0
                    textGroups.forEach { group ->
                        for (trackIdx in 0 until group.length) {
                            counter++
                            val fmt = group.getTrackFormat(trackIdx)
                            val isExternalFtp = fmt.id?.startsWith("ftp_sub_") == true
                            val langName = readableLanguage(fmt.language)
                            val label = buildList {
                                fmt.label?.takeIf { it.isNotBlank() }?.let { add(it) }
                                    ?: langName?.let { add(it) }
                                    ?: add("Subtitle $counter")
                                if (isExternalFtp && fmt.label?.contains("FTP", true) != true) add("FTP File")
                            }.joinToString(" • ")

                            val selected = !subtitlesDisabled && group.isTrackSelected(trackIdx)
                            Text(
                                text = (if (selected) "✓  " else "    ") + label,
                                color = if (selected) BdixColors.ImdbGold else BdixColors.TextPrimary,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 13.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        player.trackSelectionParameters = player.trackSelectionParameters
                                            .buildUpon()
                                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIdx))
                                            .build()
                                        onDismiss()
                                    }
                                    .padding(vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = BdixColors.CrimsonSoft) }
        }
    )
}

@OptIn(UnstableApi::class)
private fun formatAudioTrackLabel(fmt: Format, index: Int): String {
    val lang = readableLanguage(fmt.language)
    val channels = when (fmt.channelCount) {
        1 -> "Mono"
        2 -> "Stereo"
        6 -> "5.1"
        8 -> "7.1"
        else -> null
    }
    val codec = when (fmt.sampleMimeType) {
        MimeTypes.AUDIO_AC3 -> "AC3"
        MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC -> "EAC3"
        MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD -> "DTS"
        MimeTypes.AUDIO_AAC -> "AAC"
        MimeTypes.AUDIO_OPUS -> "Opus"
        MimeTypes.AUDIO_FLAC -> "FLAC"
        MimeTypes.AUDIO_MPEG -> "MP3"
        else -> null
    }
    return buildList {
        add(fmt.label?.takeIf { it.isNotBlank() } ?: lang ?: "Audio Track $index")
        if (lang != null && fmt.label != null && !fmt.label!!.contains(lang, true)) add(lang)
        codec?.let { add(it) }
        channels?.let { add(it) }
    }.joinToString(" • ")
}

private fun readableLanguage(code: String?): String? {
    val clean = code?.trim()?.takeIf { it.isNotBlank() && !it.equals("und", true) } ?: return null
    val display = runCatching { Locale(clean).getDisplayLanguage(Locale.ENGLISH) }.getOrNull()
    return display?.takeIf { it.isNotBlank() }?.replaceFirstChar { it.uppercase() } ?: clean.uppercase()
}

private fun languageToIsoCode(langName: String): String = when (langName.lowercase()) {
    "bangla", "bengali" -> "bn"
    "hindi" -> "hi"
    "english" -> "en"
    "korean" -> "ko"
    "tamil" -> "ta"
    "telugu" -> "te"
    "malayalam" -> "ml"
    "japanese" -> "ja"
    "chinese" -> "zh"
    "spanish" -> "es"
    "french" -> "fr"
    "turkish" -> "tr"
    "arabic" -> "ar"
    else -> "und"
}

private fun formatDuration(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSec = ms / 1000L
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

/**
 * Pure seeking math helper ensuring +10s / -10s never clamps to 00:00 when ExoPlayer reports
 * `duration == C.TIME_UNSET` or `0L` (fixing forward-seek issues on MKV/MP4/TS streams).
 */
internal object PlayerSeekHelper {
    fun computeTargetPositionMs(
        currentPositionMs: Long,
        durationMs: Long,
        deltaMs: Long
    ): Long {
        val rawTarget = (currentPositionMs.coerceAtLeast(0L) + deltaMs).coerceAtLeast(0L)
        return if (durationMs > 0L && durationMs != C.TIME_UNSET) {
            rawTarget.coerceAtMost(durationMs)
        } else {
            rawTarget
        }
    }
}
