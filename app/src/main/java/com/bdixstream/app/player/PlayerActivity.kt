package com.bdixstream.app.player

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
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
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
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
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.extractor.ts.TsExtractor
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import com.bdixstream.app.BdixStreamApplication
import com.bdixstream.app.data.local.EpisodeEntity
import com.bdixstream.app.data.model.AppSettings
import com.bdixstream.app.data.model.ExternalTrack
import com.bdixstream.app.data.model.SubtitleBackgroundColor
import com.bdixstream.app.data.model.SubtitleSizePreset
import com.bdixstream.app.data.model.SubtitleTextColorOption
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
import kotlin.math.abs
import kotlin.math.roundToInt

class PlayerActivity : ComponentActivity() {

    private var exoPlayer: ExoPlayer? = null
    private var mediaId: String = ""
    private var currentEpisodeId: String? = null
    private var seriesEpisodes: List<EpisodeEntity> = emptyList()
    private var preferredRefreshRateHz: Int = 0
    private val trackJson = Json { ignoreUnknownKeys = true }

    @Volatile
    private var activeSubtitleDelayMs: Long = 0L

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

        // Locked gigabit bandwidth estimate (never drops on brief Wi-Fi jitter) so streaming stays at max speed
        val bandwidthMeter = DefaultBandwidthMeter.Builder(this)
            .setInitialBitrateEstimate(1_000_000_000L)
            .setResetOnNetworkTypeChange(false)
            .build()

        val initialSubTracks = runCatching { trackJson.decodeFromString<List<ExternalTrack>>(initialSubTracksJson) }.getOrDefault(emptyList())
        val initialAudioTracks = runCatching { trackJson.decodeFromString<List<ExternalTrack>>(initialAudioTracksJson) }.getOrDefault(emptyList())

        val httpFactory = OkHttpDataSource.Factory(appContainer.streamingHttpClient)
            .setUserAgent(BdixNetworkFactory.USER_AGENT)
            .setDefaultRequestProperties(
                mapOf(
                    "Connection" to "keep-alive",
                    "Accept-Encoding" to "identity"
                )
            )
            .setTransferListener(bandwidthMeter)
        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)

        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
            .setMp4ExtractorFlags(Mp4Extractor.FLAG_WORKAROUND_IGNORE_EDIT_LISTS)
            .setFragmentedMp4ExtractorFlags(FragmentedMp4Extractor.FLAG_WORKAROUND_IGNORE_EDIT_LISTS)
            .setTsExtractorFlags(
                DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                    DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
            )
            .setTsExtractorTimestampSearchBytes(TsExtractor.DEFAULT_TIMESTAMP_SEARCH_BYTES * 8)

        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)

        // Official 16 KB FFmpeg audio decoder (EAC3 5.1 / E-AC-3 JOC / AC3 / DTS / TrueHD)
        // + 5.1->Stereo downmix + up to 5x loud boost + real-time SubtitleSyncRenderer
        val volumeBoostProcessor = VolumeBoostAudioProcessor(VolumeBoostAudioProcessor.DEFAULT_GAIN)
        val renderersFactory = BdixRenderersFactory(
            context = this,
            volumeBoostProcessor = volumeBoostProcessor,
            subtitleDelayMsProvider = { activeSubtitleDelayMs }
        )

        // Sustained max-throughput load control: ZERO byte ceiling, 512 KB allocator chunks,
        // continuous 45s–180s read-ahead buffer so network stays saturated without start/stop drops
        val loadControl = DefaultLoadControl.Builder()
            .setAllocator(DefaultAllocator(true, 512 * 1024))
            .setBufferDurationsMs(
                /* minBufferMs = */ 45_000,
                /* maxBufferMs = */ 180_000,
                /* bufferForPlaybackMs = */ 1_500,
                /* bufferForPlaybackAfterRebufferMs = */ 2_500
            )
            .setTargetBufferBytes(C.LENGTH_UNSET)
            .setBackBuffer(20_000, true)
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

        // SeekParameters.EXACT prevents long-GOP (20s+) HEVC/AV1/CAM rips from snapping +10s backward
        val player = ExoPlayer.Builder(this, renderersFactory)
            .setTrackSelector(trackSelector)
            .setBandwidthMeter(bandwidthMeter)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .build().apply {
                setSeekParameters(SeekParameters.EXACT)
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
                var subtitleDelayMsState by remember { mutableLongStateOf(0L) }
                var subtitleBottomPct by remember { mutableFloatStateOf(prefs.subtitleBottomPct) }
                var subtitleTextColor by remember { mutableStateOf(prefs.subtitleTextColor) }
                var subtitleBackgroundColor by remember { mutableStateOf(prefs.subtitleBackgroundColor) }
                var subtitleBackgroundTransparencyPct by remember { mutableFloatStateOf(prefs.subtitleBackgroundTransparencyPct) }
                var subtitleSizePreset by remember { mutableStateOf(prefs.subtitleSizePreset) }
                var subtitleEdgeShadow by remember { mutableStateOf(prefs.subtitleEdgeShadow) }

                LaunchedEffect(
                    prefs.subtitleTextColor,
                    prefs.subtitleBackgroundColor,
                    prefs.subtitleBackgroundTransparencyPct,
                    prefs.subtitleSizePreset,
                    prefs.subtitleEdgeShadow,
                    prefs.subtitleBottomPct
                ) {
                    subtitleTextColor = prefs.subtitleTextColor
                    subtitleBackgroundColor = prefs.subtitleBackgroundColor
                    subtitleBackgroundTransparencyPct = prefs.subtitleBackgroundTransparencyPct
                    subtitleSizePreset = prefs.subtitleSizePreset
                    subtitleEdgeShadow = prefs.subtitleEdgeShadow
                    subtitleBottomPct = prefs.subtitleBottomPct
                }

                var displayTitle by remember { mutableStateOf(initialTitle) }
                var displaySubtitle by remember { mutableStateOf(initialSubtitleText) }
                var activeStreamUrl by remember { mutableStateOf(initialStreamUrl) }
                var resolvedPlayableUrl by remember { mutableStateOf(initialStreamUrl) }
                var fallbackStreamUrl by remember { mutableStateOf<String?>(null) }
                var usedNoSubsFallbackForCurrent by remember { mutableStateOf(false) }
                var usedFallbackForCurrent by remember { mutableStateOf(false) }
                var ftpSubtitles by remember { mutableStateOf(initialSubTracks) }
                var ftpAudioTracks by remember { mutableStateOf(initialAudioTracks) }
                var selectedExternalAudio by remember { mutableStateOf<ExternalTrack?>(null) }
                var nextEpisode by remember { mutableStateOf<EpisodeEntity?>(null) }
                var resolvingStatus by remember { mutableStateOf<String?>("Connecting to CircleFTP / BDIX server...") }
                var customError by remember { mutableStateOf<String?>(null) }

                fun resolveLocalProxy(url: String): String = when {
                    url.startsWith("content://", ignoreCase = true) -> url
                    url.startsWith("file://", ignoreCase = true) -> url
                    url.startsWith("ftp://", ignoreCase = true) -> appContainer.ftpProxy.registerFtpUrl(url)
                    else -> BdixNetworkFactory.normalizeMediaUrl(url)
                }

                fun buildConfiguredMediaItem(videoUrl: String, subs: List<ExternalTrack>): MediaItem {
                    val builder = MediaItem.Builder().setUri(Uri.parse(videoUrl))
                    if (subs.isNotEmpty()) {
                        val configs = subs.mapIndexed { idx, track ->
                            val resolvedSub = resolveLocalProxy(track.url)
                            val mime = track.mimeType.takeIf { it.isNotBlank() } ?: inferSubtitleMimeType(track.label, resolvedSub)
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
                    resumeMs: Long,
                    enableSubtitles: Boolean = false
                ) {
                    val mediaItem = buildConfiguredMediaItem(videoUrl, subs)
                    if (externalAudioTrack == null) {
                        selectedExternalAudio = null
                        player.setMediaItem(mediaItem)
                    } else {
                        selectedExternalAudio = externalAudioTrack
                        val resolvedAudioUrl = resolveLocalProxy(externalAudioTrack.url)
                        val videoSource = mediaSourceFactory.createMediaSource(mediaItem)
                        val audioSource = ProgressiveMediaSource.Factory(dataSourceFactory, extractorsFactory)
                            .createMediaSource(MediaItem.fromUri(Uri.parse(resolvedAudioUrl)))
                        val merged = MergingMediaSource(true, videoSource, audioSource)
                        player.setMediaSource(merged)
                    }
                    if (enableSubtitles) {
                        player.trackSelectionParameters = player.trackSelectionParameters
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                            .build()
                    }
                    player.prepare()
                    if (resumeMs > 2_000L) {
                        player.seekTo(resumeMs)
                    }
                    player.playWhenReady = true
                }

                // Phone Storage Audio File Picker (Storage Access Framework — works on Android 7 through 17)
                val localAudioPicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        runCatching {
                            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        val name = queryDisplayName(this, uri) ?: "Local Audio"
                        val localTrack = ExternalTrack(
                            label = "Phone • $name",
                            language = "Local",
                            url = uri.toString(),
                            mimeType = ""
                        )
                        ftpAudioTracks = (listOf(localTrack) + ftpAudioTracks).distinctBy { it.url }
                        val curPos = player.currentPosition.coerceAtLeast(0L)
                        loadPlayerSource(
                            videoUrl = resolvedPlayableUrl,
                            subs = ftpSubtitles,
                            externalAudioTrack = localTrack,
                            resumeMs = curPos
                        )
                        Toast.makeText(this, "Loaded phone audio: $name", Toast.LENGTH_SHORT).show()
                    }
                }

                // Phone Storage Subtitle File Picker (.srt, .vtt, .ass, .ssa, .ttml)
                val localSubtitlePicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        runCatching {
                            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        val name = queryDisplayName(this, uri) ?: "Local Subtitle.srt"
                        val mime = inferSubtitleMimeType(name, uri.toString())
                        val localSub = ExternalTrack(
                            label = "Phone • $name",
                            language = "Local",
                            url = uri.toString(),
                            mimeType = mime
                        )
                        val updatedSubs = (listOf(localSub) + ftpSubtitles).distinctBy { it.url }
                        ftpSubtitles = updatedSubs
                        val curPos = player.currentPosition.coerceAtLeast(0L)
                        loadPlayerSource(
                            videoUrl = resolvedPlayableUrl,
                            subs = updatedSubs,
                            externalAudioTrack = selectedExternalAudio,
                            resumeMs = curPos,
                            enableSubtitles = true
                        )
                        Toast.makeText(this, "Loaded phone subtitle: $name", Toast.LENGTH_SHORT).show()
                    }
                }

                fun playSourceAsync(
                    url: String,
                    knownSubs: List<ExternalTrack>,
                    knownAudios: List<ExternalTrack>,
                    resumeMs: Long
                ) {
                    scope.launch {
                        customError = null
                        usedNoSubsFallbackForCurrent = false
                        usedFallbackForCurrent = false
                        fallbackStreamUrl = null
                        resolvingStatus = "Connecting to CircleFTP / BDIX stream..."

                        // Direct local phone file (`content://` or `file://`) bypasses CircleFTP preflight
                        if (url.startsWith("content://", true) || url.startsWith("file://", true)) {
                            resolvedPlayableUrl = url
                            ftpSubtitles = knownSubs
                            ftpAudioTracks = knownAudios
                            resolvingStatus = null
                            loadPlayerSource(
                                videoUrl = url,
                                subs = knownSubs,
                                externalAudioTrack = null,
                                resumeMs = resumeMs
                            )
                            return@launch
                        }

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
                    activeStreamKey = resolvedPlayableUrl,
                    resolvingStatus = resolvingStatus,
                    externalError = customError,
                    isCastConnected = castState.connectedDevice != null,
                    audioBoostGain = audioBoostGain,
                    subtitleDelayMs = subtitleDelayMsState,
                    subtitleBottomPct = subtitleBottomPct,
                    subtitleTextColor = subtitleTextColor,
                    subtitleBackgroundColor = subtitleBackgroundColor,
                    subtitleBackgroundTransparencyPct = subtitleBackgroundTransparencyPct,
                    subtitleSizePreset = subtitleSizePreset,
                    subtitleEdgeShadow = subtitleEdgeShadow,
                    ftpAudioTracks = ftpAudioTracks,
                    ftpSubtitleTracks = ftpSubtitles,
                    selectedExternalAudioUrl = selectedExternalAudio?.url,
                    nextEpisode = nextEpisode,
                    onSelectAudioBoost = { targetGain ->
                        val clamped = targetGain.coerceIn(
                            VolumeBoostAudioProcessor.MIN_GAIN,
                            VolumeBoostAudioProcessor.MAX_GAIN
                        )
                        volumeBoostProcessor.setGain(clamped)
                        audioBoostGain = clamped
                    },
                    onAdjustSubtitleDelay = { newDelayMs ->
                        val clamped = newDelayMs.coerceIn(-60_000L, 60_000L)
                        val increased = clamped > subtitleDelayMsState
                        activeSubtitleDelayMs = clamped
                        subtitleDelayMsState = clamped
                        if (increased) {
                            // Gently re-evaluate cues at current position when delaying subtitles backwards
                            player.seekTo(player.currentPosition.coerceAtLeast(0L))
                        }
                    },
                    onSubtitleBottomPctChange = { pct ->
                        val clamped = pct.coerceIn(0f, 100f)
                        subtitleBottomPct = clamped
                        scope.launch {
                            appContainer.settingsStore.updateSettings { it.copy(subtitleBottomPct = clamped) }
                        }
                    },
                    onSubtitleTextColorChange = { colorOpt ->
                        subtitleTextColor = colorOpt
                        scope.launch {
                            appContainer.settingsStore.updateSettings { it.copy(subtitleTextColor = colorOpt) }
                        }
                    },
                    onSubtitleBackgroundColorChange = { bgColor ->
                        // Black background automatically sets White text; White background automatically sets Black text
                        val pairedText = bgColor.pairedTextColor()
                        subtitleBackgroundColor = bgColor
                        subtitleTextColor = pairedText
                        scope.launch {
                            appContainer.settingsStore.updateSettings {
                                it.copy(
                                    subtitleBackgroundColor = bgColor,
                                    subtitleTextColor = pairedText
                                )
                            }
                        }
                    },
                    onSubtitleBackgroundTransparencyChange = { pct ->
                        val clamped = pct.coerceIn(0f, 100f)
                        subtitleBackgroundTransparencyPct = clamped
                        scope.launch {
                            appContainer.settingsStore.updateSettings {
                                it.copy(subtitleBackgroundTransparencyPct = clamped)
                            }
                        }
                    },
                    onSubtitleSizePresetChange = { preset ->
                        subtitleSizePreset = preset
                        scope.launch {
                            appContainer.settingsStore.updateSettings { it.copy(subtitleSizePreset = preset) }
                        }
                    },
                    onSubtitleEdgeShadowChange = { shadowOn ->
                        subtitleEdgeShadow = shadowOn
                        scope.launch {
                            appContainer.settingsStore.updateSettings { it.copy(subtitleEdgeShadow = shadowOn) }
                        }
                    },
                    onPickLocalAudio = {
                        localAudioPicker.launch(arrayOf("*/*"))
                    },
                    onPickLocalSubtitle = {
                        localSubtitlePicker.launch(arrayOf("*/*"))
                    },
                    onTryFallbackStream = {
                        val curPos = player.currentPosition.coerceAtLeast(0L)
                        when {
                            // Stage 1: If companion FTP subtitles/external audio broke ExoPlayer, retry clean video stream first
                            !usedNoSubsFallbackForCurrent && (ftpSubtitles.isNotEmpty() || selectedExternalAudio != null) -> {
                                usedNoSubsFallbackForCurrent = true
                                loadPlayerSource(
                                    videoUrl = resolvedPlayableUrl,
                                    subs = emptyList(),
                                    externalAudioTrack = null,
                                    resumeMs = curPos
                                )
                                "Retrying stream without external subtitle..."
                            }

                            // Stage 2: Switch to alternate encoded path or CircleFTP Direct IP fallback
                            !usedFallbackForCurrent && !fallbackStreamUrl.isNullOrBlank() && fallbackStreamUrl != resolvedPlayableUrl -> {
                                val alt = fallbackStreamUrl!!
                                usedFallbackForCurrent = true
                                resolvedPlayableUrl = alt
                                loadPlayerSource(
                                    videoUrl = alt,
                                    subs = if (usedNoSubsFallbackForCurrent) emptyList() else ftpSubtitles,
                                    externalAudioTrack = null,
                                    resumeMs = curPos
                                )
                                "Switching to CircleFTP alternate link..."
                            }

                            else -> null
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
            it.pause()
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
    activeStreamKey: String,
    resolvingStatus: String?,
    externalError: String?,
    isCastConnected: Boolean,
    audioBoostGain: Float,
    subtitleDelayMs: Long,
    subtitleBottomPct: Float,
    subtitleTextColor: SubtitleTextColorOption,
    subtitleBackgroundColor: SubtitleBackgroundColor,
    subtitleBackgroundTransparencyPct: Float,
    subtitleSizePreset: SubtitleSizePreset,
    subtitleEdgeShadow: Boolean,
    ftpAudioTracks: List<ExternalTrack>,
    ftpSubtitleTracks: List<ExternalTrack>,
    selectedExternalAudioUrl: String?,
    nextEpisode: EpisodeEntity?,
    onSelectAudioBoost: (Float) -> Unit,
    onAdjustSubtitleDelay: (Long) -> Unit,
    onSubtitleBottomPctChange: (Float) -> Unit,
    onSubtitleTextColorChange: (SubtitleTextColorOption) -> Unit,
    onSubtitleBackgroundColorChange: (SubtitleBackgroundColor) -> Unit,
    onSubtitleBackgroundTransparencyChange: (Float) -> Unit,
    onSubtitleSizePresetChange: (SubtitleSizePreset) -> Unit,
    onSubtitleEdgeShadowChange: (Boolean) -> Unit,
    onPickLocalAudio: () -> Unit,
    onPickLocalSubtitle: () -> Unit,
    onTryFallbackStream: () -> String?,
    onSelectExternalAudio: (ExternalTrack?) -> Unit,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onCopyUrl: () -> Unit,
    onNextEpisode: (EpisodeEntity) -> Unit,
    onOpenCast: () -> Unit,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onAdjustBrightness: (Float) -> Float,
    onAdjustVolume: (Float) -> Float
) {
    var isLocked by remember { mutableStateOf(false) }
    var unlockButtonVisible by remember { mutableStateOf(false) }
    var isSlidingUnlock by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var isStreamReady by remember { mutableStateOf(false) }
    var isPlayerSeekable by remember { mutableStateOf(true) }
    var seekFailedDetected by remember { mutableStateOf(false) }
    var pendingForwardOriginMs by remember { mutableLongStateOf(-1L) }
    var pendingForwardRequestedAtMs by remember { mutableLongStateOf(0L) }
    var playerError by remember { mutableStateOf<String?>(null) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPosition by remember { mutableFloatStateOf(0f) }

    // Playback Speed (0.5x to 2.0x) & Sound Boost (1x to 5x)
    val speeds = remember { PlayerSeekHelper.PLAYBACK_SPEEDS }
    var currentSpeed by remember { mutableFloatStateOf(1.0f) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showSoundBoostDialog by remember { mutableStateOf(false) }

    // Two-finger pinch zoom: 50% (0.5f) to 500% (5.0f)
    var videoZoomScale by remember { mutableFloatStateOf(1.0f) }
    var isPinchingNow by remember { mutableStateOf(false) }

    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var currentTracks by remember { mutableStateOf(Tracks.EMPTY) }
    var rawCues by remember { mutableStateOf<List<Cue>>(emptyList()) }
    var hudMessage by remember { mutableStateOf<String?>(null) }
    var hudIsBrightness by remember { mutableStateOf(false) }

    val canSeek = isPlayerSeekable && !seekFailedDetected
    val displayError = externalError ?: playerError
    val latestTryFallback by rememberUpdatedState(onTryFallbackStream)
    val latestLocked by rememberUpdatedState(isLocked)
    val latestCanSeek by rememberUpdatedState(canSeek)
    val latestSeekFailed by rememberUpdatedState(seekFailedDetected)

    // Reset seek capability detector whenever switching streams / episodes
    LaunchedEffect(activeStreamKey) {
        seekFailedDetected = false
        isStreamReady = false
        isPlayerSeekable = true
        pendingForwardOriginMs = -1L
        pendingForwardRequestedAtMs = 0L
    }

    // Block system Back button while player is locked
    BackHandler(enabled = isLocked) {
        unlockButtonVisible = true
        hudIsBrightness = false
        hudMessage = "Player locked • Slide to unlock"
    }

    fun refreshSeekability(failedFlag: Boolean = latestSeekFailed) {
        val readyNow = player.playbackState == Player.STATE_READY || !player.currentTimeline.isEmpty
        if (readyNow) {
            isStreamReady = true
            isPlayerSeekable = PlayerSeekHelper.isMediaSeekable(
                isCurrentMediaItemSeekable = player.isCurrentMediaItemSeekable,
                canSeekCommand = player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM),
                isLive = player.isCurrentMediaItemLive,
                seekFailedDetected = failedFlag
            )
        }
    }

    fun seekByDelta(deltaMs: Long): Boolean {
        if (!latestCanSeek) {
            hudIsBrightness = false
            hudMessage = "Seek unavailable for this video"
            return false
        }
        val originPos = player.currentPosition.coerceAtLeast(0L)
        val rawDur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: durationMs
        val target = PlayerSeekHelper.computeTargetPositionMs(
            currentPositionMs = originPos,
            durationMs = rawDur,
            deltaMs = deltaMs
        )
        if (deltaMs > 0L && originPos >= 4_000L && target >= originPos + 8_000L) {
            pendingForwardOriginMs = originPos
            pendingForwardRequestedAtMs = System.currentTimeMillis()
        } else {
            pendingForwardOriginMs = -1L
        }
        player.seekTo(target)
        currentPosMs = target
        return true
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }

            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    playerError = null
                    isStreamReady = true
                    val d = player.duration
                    if (d != C.TIME_UNSET && d > 0L) durationMs = d
                    currentPosMs = player.currentPosition.coerceAtLeast(0L)
                    refreshSeekability()
                }
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                val d = player.duration
                if (d != C.TIME_UNSET && d > 0L) {
                    durationMs = d
                }
                if (!timeline.isEmpty) {
                    refreshSeekability()
                }
            }

            override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                refreshSeekability()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                seekFailedDetected = false
                pendingForwardOriginMs = -1L
                refreshSeekability(failedFlag = false)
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

            override fun onCues(cueGroup: CueGroup) {
                rawCues = cueGroup.cues
            }

            override fun onPlayerError(error: PlaybackException) {
                val fallbackMsg = latestTryFallback()
                if (fallbackMsg != null) {
                    isBuffering = true
                    playerError = null
                    hudIsBrightness = false
                    hudMessage = fallbackMsg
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
                if (!latestLocked) controlsVisible = true
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(player) {
        while (true) {
            if (!isScrubbing) {
                val pos = player.currentPosition.coerceAtLeast(0L)
                currentPosMs = pos
                val d = player.duration
                if (d != C.TIME_UNSET && d > 0L) {
                    durationMs = d
                }
                if (player.playbackState == Player.STATE_READY) {
                    refreshSeekability()
                    // Runtime snap-back check: detect servers that ignore HTTP Range and restart from 00:00
                    val origin = pendingForwardOriginMs
                    if (origin >= 4_000L && player.isPlaying) {
                        val elapsed = System.currentTimeMillis() - pendingForwardRequestedAtMs
                        when {
                            elapsed >= 1_600L && pos < 2_500L -> {
                                pendingForwardOriginMs = -1L
                                seekFailedDetected = true
                                isPlayerSeekable = false
                                hudIsBrightness = false
                                hudMessage = "Forward/Backward unavailable for this video"
                            }
                            pos >= origin + 2_000L || elapsed >= 5_000L -> {
                                pendingForwardOriginMs = -1L
                            }
                        }
                    }
                }
            }
            delay(400L)
        }
    }

    LaunchedEffect(controlsVisible, isPlaying, isLocked) {
        if (controlsVisible && !isLocked && isPlaying && displayError == null && resolvingStatus == null) {
            delay(4_000L)
            controlsVisible = false
        }
    }

    LaunchedEffect(unlockButtonVisible, isLocked, isSlidingUnlock) {
        if (isLocked && unlockButtonVisible && !isSlidingUnlock) {
            delay(4_000L)
            unlockButtonVisible = false
        }
    }

    LaunchedEffect(hudMessage) {
        if (hudMessage != null) {
            delay(1_200L)
            hudMessage = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clipToBounds()
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = false
                    this.resizeMode = resizeMode
                    setKeepContentOnPlayerReset(true)
                    subtitleView?.visibility = View.GONE
                }
            },
            update = { view ->
                view.resizeMode = resizeMode
                view.subtitleView?.visibility = View.GONE
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = videoZoomScale,
                    scaleY = videoZoomScale
                )
        )

        // Dedicated SubtitleView overlay with custom text color, background opacity, S-XXL size,
        // edge shadow outline, and full Lower-to-Upper vertical placement independent of pinch zoom
        AndroidView(
            factory = { ctx ->
                SubtitleView(ctx).apply {
                    setApplyEmbeddedStyles(false)
                    setApplyEmbeddedFontSizes(false)
                }
            },
            update = { sv ->
                val bgArgb = subtitleBackgroundColor.toArgb(subtitleBackgroundTransparencyPct)
                val edgeArgb = if (subtitleTextColor == SubtitleTextColorOption.BLACK) {
                    android.graphics.Color.WHITE
                } else {
                    android.graphics.Color.BLACK
                }
                val captionStyle = CaptionStyleCompat(
                    subtitleTextColor.argbColor,
                    bgArgb,
                    android.graphics.Color.TRANSPARENT,
                    if (subtitleEdgeShadow) CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW else CaptionStyleCompat.EDGE_TYPE_NONE,
                    edgeArgb,
                    Typeface.DEFAULT_BOLD
                )
                sv.setApplyEmbeddedStyles(false)
                sv.setApplyEmbeddedFontSizes(false)
                sv.setStyle(captionStyle)
                sv.setBottomPaddingFraction(0.02f)
                sv.setFractionalTextSize(
                    SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * subtitleSizePreset.scale
                )
                sv.setCues(PlayerSeekHelper.repositionCues(rawCues, subtitleBottomPct / 100f))
            },
            modifier = Modifier.fillMaxSize()
        )

        // Gesture Surface: disabled completely when Player Lock is ON (except showing the Unlock pill!)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isLocked) {
                    // Two-finger pinch-to-zoom (50% to 500%) — completely ignored while locked
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount >= 2) {
                                isPinchingNow = true
                                if (!isLocked) {
                                    val zoomChange = event.calculateZoom()
                                    if (zoomChange != 1f && zoomChange.isFinite()) {
                                        videoZoomScale = PlayerSeekHelper.clampZoomScale(videoZoomScale * zoomChange)
                                        hudIsBrightness = false
                                        hudMessage = "Zoom ${(videoZoomScale * 100f).roundToInt()}%"
                                    }
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                        isPinchingNow = false
                    }
                }
                .pointerInput(isLocked) {
                    detectTapGestures(
                        onTap = {
                            if (isLocked) {
                                unlockButtonVisible = !unlockButtonVisible
                            } else {
                                controlsVisible = !controlsVisible
                            }
                        },
                        onDoubleTap = { offset ->
                            if (isLocked || isPinchingNow) return@detectTapGestures
                            if (offset.x < size.width / 2f) {
                                if (seekByDelta(-10_000L)) {
                                    hudIsBrightness = false
                                    hudMessage = "-10s"
                                }
                            } else {
                                if (seekByDelta(+10_000L)) {
                                    hudIsBrightness = false
                                    hudMessage = "+10s"
                                }
                            }
                        }
                    )
                }
                .pointerInput(isLocked) {
                    detectVerticalDragGestures(
                        onDragStart = {
                            if (!isLocked && !isPinchingNow) onBeginGesture()
                        },
                        onDragEnd = { onEndGesture() },
                        onDragCancel = { onEndGesture() }
                    ) { change, dragAmount ->
                        if (isLocked || isPinchingNow) return@detectVerticalDragGestures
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
                color = Color.Black.copy(alpha = 0.74f),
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
                    } else if (hudMessage!!.startsWith("Player locked")) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = BdixColors.ImdbGold,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(hudMessage.orEmpty(), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }
        }

        // Built-in player error card (no VLC / external app!)
        if (displayError != null && !isLocked) {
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

        // Bottom SLIDE-TO-UNLOCK bar shown ONLY when Player Lock is active and screen was tapped
        AnimatedVisibility(
            visible = isLocked && unlockButtonVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 26.dp)
        ) {
            SlideToUnlockBar(
                onDraggingChange = { dragging -> isSlidingUnlock = dragging },
                onUnlocked = {
                    isLocked = false
                    isSlidingUnlock = false
                    unlockButtonVisible = false
                    controlsVisible = true
                    hudIsBrightness = false
                    hudMessage = "Controls unlocked"
                }
            )
        }

        // Cinema Overlay Controls (completely hidden & disabled while locked!)
        AnimatedVisibility(
            visible = controlsVisible && !isLocked,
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
                            0.28f to Color.Transparent,
                            0.64f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.88f)
                        )
                    )
            ) {
                // Top Control Bar: Back, Marquee Title, Zoom Reset, Sound Boost (1x–5x), Speed (0.5x–2x), Audio, Aspect, Cast
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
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
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                        )
                        if (subtitle.isNotBlank() || quality.isNotBlank()) {
                            Text(
                                text = listOf(subtitle, quality).filter { it.isNotBlank() }.joinToString(" • "),
                                color = Color(0xFFCBD5E1),
                                fontSize = 11.sp,
                                maxLines = 1,
                                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                            )
                        }
                    }

                    // Quick Zoom Reset chip whenever user pinched to zoom (!= 100%)
                    if (abs(videoZoomScale - 1.0f) > 0.02f) {
                        Surface(
                            color = BdixColors.ImdbGold.copy(alpha = 0.22f),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .clickable {
                                    videoZoomScale = 1.0f
                                    hudIsBrightness = false
                                    hudMessage = "Zoom 100%"
                                }
                        ) {
                            Text(
                                text = "${(videoZoomScale * 100f).roundToInt()}% ↺",
                                color = BdixColors.ImdbGold,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Sound Boost Picker (expands "Sound Boost" dialog -> 1x..5x, starts at 1x)
                    val boostLabel = "${audioBoostGain.roundToInt()}x"
                    val isBoosted = audioBoostGain > 1.05f
                    TextButton(onClick = { showSoundBoostDialog = true }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Sound Boost",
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

                    // Speed Picker (expands "Playback Speed" dialog -> 0.5x to 2x)
                    TextButton(onClick = { showSpeedDialog = true }) {
                        Icon(
                            Icons.Default.Speed,
                            contentDescription = "Playback Speed",
                            tint = if (abs(currentSpeed - 1.0f) > 0.01f) BdixColors.ImdbGold else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = formatSpeedLabel(currentSpeed),
                            color = if (abs(currentSpeed - 1.0f) > 0.01f) BdixColors.ImdbGold else Color.White,
                            fontWeight = if (abs(currentSpeed - 1.0f) > 0.01f) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 12.sp
                        )
                    }

                    // Dedicated Multi-Audio + Phone Storage Picker
                    IconButton(onClick = { showAudioDialog = true }) {
                        Icon(
                            imageVector = Icons.Default.Audiotrack,
                            contentDescription = "Audio Tracks",
                            tint = if (selectedExternalAudioUrl != null) BdixColors.ImdbGold else Color.White
                        )
                    }

                    // Aspect Ratio (also resets pinch zoom to 100%)
                    IconButton(onClick = {
                        videoZoomScale = 1.0f
                        resizeMode = when (resizeMode) {
                            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                        hudIsBrightness = false
                        hudMessage = when (resizeMode) {
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
                            AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Fill"
                            else -> "Fit"
                        }
                    }) {
                        Icon(Icons.Default.AspectRatio, contentDescription = "Aspect", tint = Color.White)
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

                // Bottom Control Dock: Seek Bar + Timestamp/Next Episode + Bottom Action Row
                // (Player Lock bottom-left, Backward / Play-Pause / Forward bottom-center, Subtitle bottom-right)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    val hasKnownDuration = durationMs > 0L
                    val sliderEnabled = canSeek && hasKnownDuration
                    val safeDuration = durationMs.coerceAtLeast(1L)
                    val sliderVal = when {
                        isScrubbing -> scrubPosition
                        hasKnownDuration -> (currentPosMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                        else -> 0f
                    }

                    Slider(
                        value = sliderVal,
                        enabled = sliderEnabled,
                        onValueChange = { frac ->
                            if (sliderEnabled) {
                                isScrubbing = true
                                scrubPosition = frac
                            }
                        },
                        onValueChangeFinished = {
                            if (sliderEnabled) {
                                val originPos = player.currentPosition.coerceAtLeast(0L)
                                val targetMs = (scrubPosition * safeDuration).toLong().coerceIn(0L, durationMs)
                                if (originPos >= 4_000L && targetMs >= originPos + 8_000L) {
                                    pendingForwardOriginMs = originPos
                                    pendingForwardRequestedAtMs = System.currentTimeMillis()
                                } else {
                                    pendingForwardOriginMs = -1L
                                }
                                player.seekTo(targetMs)
                                currentPosMs = targetMs
                            }
                            isScrubbing = false
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = BdixColors.Crimson,
                            activeTrackColor = BdixColors.Crimson,
                            inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                            disabledThumbColor = Color.White.copy(alpha = 0.35f),
                            disabledActiveTrackColor = Color.White.copy(alpha = 0.35f),
                            disabledInactiveTrackColor = Color.White.copy(alpha = 0.18f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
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

                            if (isStreamReady && !canSeek) {
                                Surface(
                                    color = Color.White.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        text = "Seek unavailable",
                                        color = Color(0xFFCBD5E1),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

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
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                ) {
                                    Icon(Icons.Default.SkipNext, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Next: ${nextEpisode.episodeCode}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    // Bottom Action Row: Lock (Left) • Backward / Play-Pause / Forward (Center) • Subtitle (Right)
                    Box(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        // Bottom-Left: Player Lock
                        IconButton(
                            onClick = {
                                isLocked = true
                                controlsVisible = false
                                unlockButtonVisible = true
                                showAudioDialog = false
                                showSubtitleDialog = false
                                showSpeedDialog = false
                                showSoundBoostDialog = false
                                hudIsBrightness = false
                                hudMessage = "Player locked • Slide to unlock"
                            },
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .size(44.dp)
                                .background(Color.Black.copy(alpha = 0.50f), CircleShape)
                                .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Default.LockOpen,
                                contentDescription = "Lock Player",
                                tint = Color.White,
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        // Bottom-Center: Backward (-10s), Play/Pause, Forward (+10s)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(22.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.align(Alignment.Center)
                        ) {
                            IconButton(
                                onClick = { seekByDelta(-10_000L) },
                                enabled = canSeek,
                                modifier = Modifier
                                    .size(44.dp)
                                    .background(
                                        color = Color.Black.copy(alpha = if (canSeek) 0.50f else 0.25f),
                                        shape = CircleShape
                                    )
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Replay10,
                                    contentDescription = "-10s",
                                    tint = if (canSeek) Color.White else Color.White.copy(alpha = 0.28f),
                                    modifier = Modifier.size(25.dp)
                                )
                            }

                            IconButton(
                                onClick = { if (player.isPlaying) player.pause() else player.play() },
                                modifier = Modifier
                                    .size(54.dp)
                                    .background(BdixColors.Crimson, CircleShape)
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause" else "Play",
                                    tint = Color.White,
                                    modifier = Modifier.size(32.dp)
                                )
                            }

                            IconButton(
                                onClick = { seekByDelta(+10_000L) },
                                enabled = canSeek,
                                modifier = Modifier
                                    .size(44.dp)
                                    .background(
                                        color = Color.Black.copy(alpha = if (canSeek) 0.50f else 0.25f),
                                        shape = CircleShape
                                    )
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Forward10,
                                    contentDescription = "+10s",
                                    tint = if (canSeek) Color.White else Color.White.copy(alpha = 0.28f),
                                    modifier = Modifier.size(25.dp)
                                )
                            }
                        }

                        // Bottom-Right: Subtitle Option (Tracks, Style, Sync, Position)
                        val hasCustomSubState = ftpSubtitleTracks.isNotEmpty() ||
                            subtitleDelayMs != 0L ||
                            abs(subtitleBottomPct - 8f) > 0.5f ||
                            subtitleTextColor != SubtitleTextColorOption.WHITE ||
                            subtitleBackgroundColor != SubtitleBackgroundColor.BLACK ||
                            abs(subtitleBackgroundTransparencyPct - 50f) > 0.5f ||
                            subtitleSizePreset != SubtitleSizePreset.M ||
                            !subtitleEdgeShadow
                        IconButton(
                            onClick = { showSubtitleDialog = true },
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .size(44.dp)
                                .background(Color.Black.copy(alpha = 0.50f), CircleShape)
                                .border(
                                    width = 1.dp,
                                    color = if (hasCustomSubState) BdixColors.ImdbGold.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.24f),
                                    shape = CircleShape
                                )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Subtitles,
                                contentDescription = "Subtitles",
                                tint = if (hasCustomSubState) BdixColors.ImdbGold else Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSoundBoostDialog && !isLocked) {
        SoundBoostDialog(
            levels = PlayerSeekHelper.AUDIO_BOOST_LEVELS,
            currentGain = audioBoostGain,
            onSelectBoost = { gain ->
                onSelectAudioBoost(gain)
                hudIsBrightness = false
                hudMessage = if (gain > 1.05f) {
                    "Sound Boost ${gain.roundToInt()}x (${(gain * 100).roundToInt()}%)"
                } else {
                    "Sound Boost 1x (Normal)"
                }
                showSoundBoostDialog = false
            },
            onDismiss = { showSoundBoostDialog = false }
        )
    }

    if (showSpeedDialog && !isLocked) {
        PlaybackSpeedDialog(
            speeds = speeds,
            currentSpeed = currentSpeed,
            onSelectSpeed = { spd ->
                currentSpeed = spd
                player.playbackParameters = PlaybackParameters(spd)
                hudIsBrightness = false
                hudMessage = "Speed ${formatSpeedLabel(spd)}"
                showSpeedDialog = false
            },
            onDismiss = { showSpeedDialog = false }
        )
    }

    if (showAudioDialog && !isLocked) {
        AudioTrackPickerDialog(
            player = player,
            tracks = currentTracks,
            ftpAudioTracks = ftpAudioTracks,
            selectedExternalAudioUrl = selectedExternalAudioUrl,
            onSelectExternalAudio = { ext ->
                onSelectExternalAudio(ext)
                showAudioDialog = false
            },
            onPickLocalAudio = {
                showAudioDialog = false
                onPickLocalAudio()
            },
            onDismiss = { showAudioDialog = false }
        )
    }

    if (showSubtitleDialog && !isLocked) {
        SubtitleTrackPickerDialog(
            player = player,
            tracks = currentTracks,
            subtitleDelayMs = subtitleDelayMs,
            subtitleBottomPct = subtitleBottomPct,
            subtitleTextColor = subtitleTextColor,
            subtitleBackgroundColor = subtitleBackgroundColor,
            subtitleBackgroundTransparencyPct = subtitleBackgroundTransparencyPct,
            subtitleSizePreset = subtitleSizePreset,
            subtitleEdgeShadow = subtitleEdgeShadow,
            onAdjustSubtitleDelay = onAdjustSubtitleDelay,
            onSubtitleBottomPctChange = onSubtitleBottomPctChange,
            onSubtitleTextColorChange = onSubtitleTextColorChange,
            onSubtitleBackgroundColorChange = onSubtitleBackgroundColorChange,
            onSubtitleBackgroundTransparencyChange = onSubtitleBackgroundTransparencyChange,
            onSubtitleSizePresetChange = onSubtitleSizePresetChange,
            onSubtitleEdgeShadowChange = onSubtitleEdgeShadowChange,
            onPickLocalSubtitle = {
                showSubtitleDialog = false
                onPickLocalSubtitle()
            },
            onDismiss = { showSubtitleDialog = false }
        )
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SoundBoostDialog(
    levels: List<Float>,
    currentGain: Float,
    onSelectBoost: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BdixColors.Surface,
        titleContentColor = Color.White,
        textContentColor = Color(0xFFCBD5E1),
        title = { Text("Sound Boost", fontWeight = FontWeight.Bold) },
        text = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                levels.forEach { lvl ->
                    val selected = abs(lvl - currentGain) < 0.05f
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectBoost(lvl) },
                        label = {
                            Text(
                                text = "${lvl.roundToInt()}x",
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.sp
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = BdixColors.SurfaceElevated,
                            labelColor = Color.White,
                            selectedContainerColor = BdixColors.Crimson,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = BdixColors.CrimsonSoft) }
        }
    )
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaybackSpeedDialog(
    speeds: List<Float>,
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BdixColors.Surface,
        titleContentColor = Color.White,
        textContentColor = Color(0xFFCBD5E1),
        title = { Text("Playback Speed", fontWeight = FontWeight.Bold) },
        text = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                speeds.forEach { spd ->
                    val selected = abs(spd - currentSpeed) < 0.01f
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectSpeed(spd) },
                        label = {
                            Text(
                                text = formatSpeedLabel(spd),
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.sp
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = BdixColors.SurfaceElevated,
                            labelColor = Color.White,
                            selectedContainerColor = BdixColors.Crimson,
                            selectedLabelColor = Color.White
                        )
                    )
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
private fun AudioTrackPickerDialog(
    player: ExoPlayer,
    tracks: Tracks,
    ftpAudioTracks: List<ExternalTrack>,
    selectedExternalAudioUrl: String?,
    onSelectExternalAudio: (ExternalTrack?) -> Unit,
    onPickLocalAudio: () -> Unit,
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
                OutlinedButton(
                    onClick = onPickLocalAudio,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, tint = BdixColors.ImdbGold, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Load Audio from Phone Storage", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }

                Spacer(Modifier.height(4.dp))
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
                    Text("External FTP / Phone Audio Files", fontWeight = FontWeight.SemiBold, color = BdixColors.SkyBlue, fontSize = 12.sp)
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

@Composable
private fun SlideToUnlockBar(
    onDraggingChange: (Boolean) -> Unit,
    onUnlocked: () -> Unit
) {
    val density = LocalDensity.current
    val thumbSize = 44.dp
    val horizontalPad = 5.dp
    val thumbPx = with(density) { thumbSize.toPx() }
    val padPx = with(density) { horizontalPad.toPx() }

    var trackWidthPx by remember { mutableFloatStateOf(0f) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var unlockedOnce by remember { mutableStateOf(false) }

    val maxDragPx = (trackWidthPx - thumbPx - padPx * 2f).coerceAtLeast(1f)
    val fraction = (dragOffsetPx / maxDragPx).coerceIn(0f, 1f)
    val readyToUnlock = PlayerSeekHelper.isSlideUnlockComplete(fraction)

    Box(
        modifier = Modifier
            .width(276.dp)
            .height(54.dp)
            .clip(RoundedCornerShape(27.dp))
            .background(Color.Black.copy(alpha = 0.80f))
            .border(
                width = 1.25.dp,
                color = if (readyToUnlock) BdixColors.Emerald else BdixColors.ImdbGold.copy(alpha = 0.85f),
                shape = RoundedCornerShape(27.dp)
            )
            .onSizeChanged { trackWidthPx = it.width.toFloat() }
            .pointerInput(maxDragPx) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        onDraggingChange(true)
                    },
                    onDragCancel = {
                        dragOffsetPx = 0f
                        onDraggingChange(false)
                    },
                    onDragEnd = {
                        val reached = PlayerSeekHelper.isSlideUnlockComplete(dragOffsetPx / maxDragPx)
                        if (reached && !unlockedOnce) {
                            unlockedOnce = true
                            onUnlocked()
                        } else {
                            dragOffsetPx = 0f
                        }
                        onDraggingChange(false)
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        if (unlockedOnce) return@detectHorizontalDragGestures
                        dragOffsetPx = (dragOffsetPx + dragAmount).coerceIn(0f, maxDragPx)
                        if (dragOffsetPx / maxDragPx >= 0.96f) {
                            unlockedOnce = true
                            onDraggingChange(false)
                            onUnlocked()
                        }
                    }
                )
            }
    ) {
        // Active slide fill trail behind the thumb
        Box(
            modifier = Modifier
                .fillMaxWidth(((dragOffsetPx + thumbPx + padPx) / trackWidthPx.coerceAtLeast(1f)).coerceIn(0f, 1f))
                .height(54.dp)
                .background(
                    if (readyToUnlock) BdixColors.Emerald.copy(alpha = 0.28f)
                    else BdixColors.Crimson.copy(alpha = 0.28f)
                )
        )

        // Centered prompt text fading out as the user slides right
        Text(
            text = if (readyToUnlock) "Release to unlock" else "Slide to unlock   ››",
            color = if (readyToUnlock) BdixColors.Emerald else Color.White.copy(alpha = (0.92f - fraction * 0.7f).coerceAtLeast(0.2f)),
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(start = 24.dp)
        )

        // Draggable Lock thumb
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = horizontalPad)
                .offset { IntOffset(dragOffsetPx.roundToInt(), 0) }
                .size(thumbSize)
                .clip(CircleShape)
                .background(if (readyToUnlock) BdixColors.Emerald else BdixColors.Crimson)
        ) {
            Icon(
                imageVector = if (readyToUnlock) Icons.Default.LockOpen else Icons.Default.Lock,
                contentDescription = "Slide to unlock",
                tint = Color.White,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun SubtitleTrackPickerDialog(
    player: ExoPlayer,
    tracks: Tracks,
    subtitleDelayMs: Long,
    subtitleBottomPct: Float,
    subtitleTextColor: SubtitleTextColorOption,
    subtitleBackgroundColor: SubtitleBackgroundColor,
    subtitleBackgroundTransparencyPct: Float,
    subtitleSizePreset: SubtitleSizePreset,
    subtitleEdgeShadow: Boolean,
    onAdjustSubtitleDelay: (Long) -> Unit,
    onSubtitleBottomPctChange: (Float) -> Unit,
    onSubtitleTextColorChange: (SubtitleTextColorOption) -> Unit,
    onSubtitleBackgroundColorChange: (SubtitleBackgroundColor) -> Unit,
    onSubtitleBackgroundTransparencyChange: (Float) -> Unit,
    onSubtitleSizePresetChange: (SubtitleSizePreset) -> Unit,
    onSubtitleEdgeShadowChange: (Boolean) -> Unit,
    onPickLocalSubtitle: () -> Unit,
    onDismiss: () -> Unit
) {
    val textGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
    val subtitlesDisabled = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Tracks, 1 = Style, 2 = Sync, 3 = Position

    val previewTextColor = Color(subtitleTextColor.argbColor)
    val previewBgColor = Color(subtitleBackgroundColor.toArgb(subtitleBackgroundTransparencyPct))
    val previewShadow = if (subtitleEdgeShadow) {
        val shadowTint = if (subtitleTextColor == SubtitleTextColorOption.BLACK) Color.White else Color.Black
        Shadow(color = shadowTint, offset = Offset(2f, 2f), blurRadius = 4f)
    } else null

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BdixColors.Surface,
        titleContentColor = Color.White,
        textContentColor = Color(0xFFCBD5E1),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Subtitles", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SubtitleTabButton("Tracks", selectedTab == 0, Modifier.weight(1f)) { selectedTab = 0 }
                    SubtitleTabButton("Style", selectedTab == 1, Modifier.weight(1f)) { selectedTab = 1 }
                    SubtitleTabButton("Sync", selectedTab == 2, Modifier.weight(1f)) { selectedTab = 2 }
                    SubtitleTabButton("Position", selectedTab == 3, Modifier.weight(1f)) { selectedTab = 3 }
                }
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                when (selectedTab) {
                    0 -> {
                        // ---- TAB 0: TRACKS ----
                        OutlinedButton(
                            onClick = onPickLocalSubtitle,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, tint = BdixColors.ImdbGold, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Load Subtitle from Phone Storage", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }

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
                                .padding(vertical = 6.dp)
                        )

                        if (textGroups.isEmpty()) {
                            Text("No embedded or FTP subtitle files found.", color = BdixColors.TextMuted, fontSize = 12.sp)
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
                                        if (isExternalFtp && fmt.label?.contains("FTP", true) != true && fmt.label?.contains("Phone", true) != true) {
                                            add("FTP File")
                                        }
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
                                            .padding(vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    1 -> {
                        // ---- TAB 1: SUBTITLE STYLING ----
                        // Live preview box showing exact styled subtitle over cinema backdrop
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(68.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color(0xFF182233), Color(0xFF283548), Color(0xFF182233))
                                    )
                                )
                                .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(previewBgColor)
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "Sample Subtitle Preview",
                                    color = previewTextColor,
                                    fontSize = (11.5f * subtitleSizePreset.scale.coerceIn(0.75f, 1.55f)).sp,
                                    fontWeight = FontWeight.Bold,
                                    style = TextStyle(shadow = previewShadow),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // 1. Subtitle Background: Black (auto White text) or White (auto Black text)
                        Text("Subtitle Background", color = BdixColors.ImdbGold, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            SubtitleBackgroundColor.entries.forEach { bgOpt ->
                                val selected = bgOpt == subtitleBackgroundColor
                                val swatchColor = if (bgOpt == SubtitleBackgroundColor.BLACK) Color.Black else Color.White
                                Surface(
                                    color = if (selected) BdixColors.Crimson.copy(alpha = 0.22f) else BdixColors.SurfaceElevated,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .border(
                                            width = if (selected) 1.25.dp else 0.75.dp,
                                            color = if (selected) BdixColors.Crimson else BdixColors.SurfaceBorder,
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .clickable { onSubtitleBackgroundColorChange(bgOpt) }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clip(CircleShape)
                                                .background(swatchColor)
                                                .border(1.dp, Color.Gray, CircleShape)
                                        )
                                        Spacer(Modifier.width(7.dp))
                                        Text(
                                            text = bgOpt.label,
                                            color = if (selected) Color.White else BdixColors.TextSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        // 2. Background Transparency Slider (0% = Solid .. 100% = Clear)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Background Transparency", color = BdixColors.ImdbGold, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text(
                                text = "${subtitleBackgroundTransparencyPct.roundToInt()}%",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Slider(
                            value = subtitleBackgroundTransparencyPct,
                            onValueChange = onSubtitleBackgroundTransparencyChange,
                            valueRange = 0f..100f,
                            colors = SliderDefaults.colors(
                                thumbColor = BdixColors.Crimson,
                                activeTrackColor = BdixColors.Crimson,
                                inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("0% (Solid)", color = BdixColors.TextMuted, fontSize = 10.sp)
                            Text("100% (Clear)", color = BdixColors.TextMuted, fontSize = 10.sp)
                        }

                        // 3. Text Colour (2 clean rows of 3: White, Black, Yellow / Cyan, Green, Orange)
                        Text("Text Colour", color = BdixColors.ImdbGold, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        val colorRows = SubtitleTextColorOption.entries.chunked(3)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            colorRows.forEach { rowOpts ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    rowOpts.forEach { opt ->
                                        val selected = opt == subtitleTextColor
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center,
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (selected) BdixColors.Crimson.copy(alpha = 0.22f) else BdixColors.SurfaceElevated)
                                                .border(
                                                    width = if (selected) 1.25.dp else 0.75.dp,
                                                    color = if (selected) BdixColors.Crimson else BdixColors.SurfaceBorder,
                                                    shape = RoundedCornerShape(8.dp)
                                                )
                                                .clickable { onSubtitleTextColorChange(opt) }
                                                .padding(vertical = 7.dp, horizontal = 4.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(14.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(opt.argbColor))
                                                    .border(1.dp, Color.Gray, CircleShape)
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                text = opt.label,
                                                color = if (selected) Color.White else BdixColors.TextSecondary,
                                                fontSize = 10.5.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 4. Text Size (S, M, L, XL, XXL)
                        Text("Text Size", color = BdixColors.ImdbGold, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            SubtitleSizePreset.entries.forEach { preset ->
                                SubtitleStepChip(
                                    label = preset.label,
                                    modifier = Modifier.weight(1f),
                                    selected = preset == subtitleSizePreset
                                ) { onSubtitleSizePresetChange(preset) }
                            }
                        }

                        // 5. Edge Outline (Shadow On / Off)
                        Text("Edge Outline (Shadow)", color = BdixColors.ImdbGold, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            SubtitleStepChip(
                                label = "Shadow On",
                                modifier = Modifier.weight(1f),
                                selected = subtitleEdgeShadow
                            ) { onSubtitleEdgeShadowChange(true) }
                            SubtitleStepChip(
                                label = "Shadow Off",
                                modifier = Modifier.weight(1f),
                                selected = !subtitleEdgeShadow
                            ) { onSubtitleEdgeShadowChange(false) }
                        }
                    }

                    2 -> {
                        // ---- TAB 2: TIME SYNCHRONIZATION ----
                        val delayText = when {
                            subtitleDelayMs == 0L -> "0.0s (Synced)"
                            subtitleDelayMs > 0L -> "+${String.format(Locale.US, "%.1f", subtitleDelayMs / 1000.0)}s (Later)"
                            else -> "${String.format(Locale.US, "%.1f", subtitleDelayMs / 1000.0)}s (Earlier)"
                        }
                        Surface(
                            color = BdixColors.SurfaceElevated,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(12.dp))
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 10.dp)
                            ) {
                                Text("Subtitle Time Sync", color = BdixColors.TextSecondary, fontSize = 11.5.sp)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = delayText,
                                    color = if (subtitleDelayMs == 0L) Color.White else BdixColors.Emerald,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 19.sp
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "Negative shows subtitles earlier • Positive delays subtitles",
                                    color = BdixColors.TextMuted,
                                    fontSize = 10.5.sp
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            SubtitleStepChip("-1.0s", Modifier.weight(1f)) { onAdjustSubtitleDelay(subtitleDelayMs - 1_000L) }
                            SubtitleStepChip("-0.5s", Modifier.weight(1f)) { onAdjustSubtitleDelay(subtitleDelayMs - 500L) }
                            SubtitleStepChip("-0.1s", Modifier.weight(1f)) { onAdjustSubtitleDelay(subtitleDelayMs - 100L) }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            SubtitleStepChip("+0.1s", Modifier.weight(1f)) { onAdjustSubtitleDelay(subtitleDelayMs + 100L) }
                            SubtitleStepChip("+0.5s", Modifier.weight(1f)) { onAdjustSubtitleDelay(subtitleDelayMs + 500L) }
                            SubtitleStepChip("+1.0s", Modifier.weight(1f)) { onAdjustSubtitleDelay(subtitleDelayMs + 1_000L) }
                        }

                        val sliderSec = (subtitleDelayMs / 1000f).coerceIn(-30f, 30f)
                        Slider(
                            value = sliderSec,
                            onValueChange = { sec ->
                                val snappedMs = (sec * 10f).roundToInt() * 100L
                                onAdjustSubtitleDelay(snappedMs)
                            },
                            valueRange = -30f..30f,
                            colors = SliderDefaults.colors(
                                thumbColor = BdixColors.Crimson,
                                activeTrackColor = BdixColors.Crimson,
                                inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("-30s Earlier", color = BdixColors.TextMuted, fontSize = 10.5.sp)
                            Text(
                                text = "Reset 0.0s",
                                color = BdixColors.CrimsonSoft,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { onAdjustSubtitleDelay(0L) }
                            )
                            Text("+30s Later", color = BdixColors.TextMuted, fontSize = 10.5.sp)
                        }
                    }

                    else -> {
                        // ---- TAB 3: POSITION (LOWER SIDE TO UPPER SIDE) ----
                        val positionZoneLabel = when {
                            subtitleBottomPct < 33f -> "Lower Side (${subtitleBottomPct.roundToInt()}%)"
                            subtitleBottomPct > 67f -> "Upper Side (${subtitleBottomPct.roundToInt()}%)"
                            else -> "Middle (${subtitleBottomPct.roundToInt()}%)"
                        }

                        // Live miniature 16:9 screen preview showing subtitle vertical placement & active style
                        val previewHeightDp = 92.dp
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(previewHeightDp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF0B0E14))
                                .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(10.dp))
                        ) {
                            Text(
                                text = "UPPER",
                                color = Color.White.copy(alpha = 0.22f),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                            )
                            Text(
                                text = "LOWER",
                                color = Color.White.copy(alpha = 0.22f),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
                            )

                            val normPos = (subtitleBottomPct / 100f).coerceIn(0f, 1f)
                            val yBias = (1f - normPos) * 64f + 4f // 68dp near bottom -> 4dp near top
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .offset(y = yBias.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(previewBgColor)
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "Sample Subtitle Preview",
                                    color = previewTextColor,
                                    fontSize = (10f * subtitleSizePreset.scale.coerceIn(0.75f, 1.35f)).sp,
                                    fontWeight = FontWeight.SemiBold,
                                    style = TextStyle(shadow = previewShadow)
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Vertical Position", color = BdixColors.ImdbGold, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                            Text(positionZoneLabel, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            SubtitleStepChip("Lower", Modifier.weight(1f), selected = subtitleBottomPct < 33f) {
                                onSubtitleBottomPctChange(8f)
                            }
                            SubtitleStepChip("Middle", Modifier.weight(1f), selected = subtitleBottomPct in 33f..67f) {
                                onSubtitleBottomPctChange(50f)
                            }
                            SubtitleStepChip("Upper", Modifier.weight(1f), selected = subtitleBottomPct > 67f) {
                                onSubtitleBottomPctChange(92f)
                            }
                        }

                        Slider(
                            value = subtitleBottomPct,
                            onValueChange = onSubtitleBottomPctChange,
                            valueRange = 0f..100f,
                            colors = SliderDefaults.colors(
                                thumbColor = BdixColors.Crimson,
                                activeTrackColor = BdixColors.Crimson,
                                inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Lower Side (0%)", color = BdixColors.TextMuted, fontSize = 10.5.sp)
                            Text("Upper Side (100%)", color = BdixColors.TextMuted, fontSize = 10.5.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done", color = BdixColors.CrimsonSoft, fontWeight = FontWeight.Bold) }
        }
    )
}

@Composable
private fun SubtitleStyleOptionChip(
    title: String,
    subtitle: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) BdixColors.Crimson.copy(alpha = 0.22f) else BdixColors.SurfaceElevated,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
            .border(
                width = if (selected) 1.dp else 0.75.dp,
                color = if (selected) BdixColors.Crimson else BdixColors.SurfaceBorder,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 7.dp, horizontal = 6.dp)
        ) {
            Text(
                text = title,
                color = if (selected) BdixColors.CrimsonSoft else Color.White,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                text = subtitle,
                color = if (selected) Color.White.copy(alpha = 0.85f) else BdixColors.TextMuted,
                fontSize = 10.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SubtitleTabButton(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) BdixColors.Crimson else BdixColors.SurfaceElevated,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
            .border(
                width = 0.75.dp,
                color = if (selected) BdixColors.Crimson else BdixColors.SurfaceBorder,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 7.dp, horizontal = 2.dp)) {
            Text(
                text = label,
                color = if (selected) Color.White else BdixColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SubtitleStepChip(
    label: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) BdixColors.Crimson.copy(alpha = 0.22f) else BdixColors.SurfaceElevated,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
            .border(
                width = 0.75.dp,
                color = if (selected) BdixColors.Crimson else BdixColors.SurfaceBorder,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 7.dp)) {
            Text(
                text = label,
                color = if (selected) BdixColors.CrimsonSoft else Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) cursor.getString(idx) else null
        } else null
    }
}.getOrNull()?.takeIf { it.isNotBlank() }

private fun inferSubtitleMimeType(name: String, url: String): String {
    val probe = "$name $url".lowercase(Locale.US)
    return when {
        probe.contains(".vtt") -> MimeTypes.TEXT_VTT
        probe.contains(".ass") || probe.contains(".ssa") -> MimeTypes.TEXT_SSA
        probe.contains(".ttml") || probe.contains(".dfxp") || probe.contains(".xml") -> MimeTypes.APPLICATION_TTML
        else -> MimeTypes.APPLICATION_SUBRIP
    }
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

private fun formatSpeedLabel(speed: Float): String {
    val s = String.format(Locale.US, "%.2f", speed).trimEnd('0').trimEnd('.')
    return "${s}x"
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
 * Pure seeking, speed, pinch-zoom, slide-to-unlock & subtitle positioning helpers:
 * - Safe +10s/-10s seeking when duration == C.TIME_UNSET or 0L
 * - Two-finger pinch zoom strictly clamped between 50% (0.5f) and 500% (5.0f)
 * - Playback speed presets spanning 0.5x to 2.0x
 * - Full lower-side (0f) -> middle (0.5f) -> upper-side (1f) subtitle cue placement
 * - Slide-to-unlock threshold check (>= 80% track travel)
 */
@OptIn(UnstableApi::class)
internal object PlayerSeekHelper {
    val PLAYBACK_SPEEDS: List<Float> = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
    val AUDIO_BOOST_LEVELS: List<Float> = listOf(1.0f, 2.0f, 3.0f, 4.0f, 5.0f)
    const val SLIDE_UNLOCK_THRESHOLD = 0.80f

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

    /**
     * Determines whether Forward / Backward seeking is genuinely supported for the active stream.
     * Returns false for live streams, non-indexed unseekable containers, or servers detected
     * resetting playback back to 00:00 when Range seeking is requested.
     */
    fun isMediaSeekable(
        isCurrentMediaItemSeekable: Boolean,
        canSeekCommand: Boolean,
        isLive: Boolean,
        seekFailedDetected: Boolean = false
    ): Boolean {
        if (seekFailedDetected || isLive) return false
        return isCurrentMediaItemSeekable && canSeekCommand
    }

    /**
     * Cycles audio boost gain cleanly through 1x -> 2x -> 3x -> 4x -> 5x -> 1x.
     */
    fun nextAudioBoostGain(currentGain: Float): Float = when {
        currentGain >= 4.9f -> 1.0f
        currentGain < 1.5f -> 2.0f
        currentGain < 2.5f -> 3.0f
        currentGain < 3.5f -> 4.0f
        else -> 5.0f
    }

    fun clampZoomScale(scale: Float): Float = scale.coerceIn(0.5f, 5.0f)

    fun isSlideUnlockComplete(fraction: Float): Boolean =
        fraction.isFinite() && fraction >= SLIDE_UNLOCK_THRESHOLD

    /**
     * Maps normalized vertical position [0f = Lower Side .. 0.5f = Middle .. 1f = Upper Side]
     * to Media3 `Cue` `(lineFraction, lineAnchor)` coordinates so every subtitle sits cleanly
     * inside the video frame without ever clipping off top or bottom edges.
     */
    fun computeSubtitleLinePlacement(verticalFraction: Float): Pair<Float, Int> {
        val clamped = verticalFraction.coerceIn(0f, 1f)
        val line = 0.94f - clamped * 0.88f
        val anchor = when {
            clamped < 0.33f -> Cue.ANCHOR_TYPE_END
            clamped > 0.67f -> Cue.ANCHOR_TYPE_START
            else -> Cue.ANCHOR_TYPE_MIDDLE
        }
        return line to anchor
    }

    fun repositionCues(cues: List<Cue>, verticalFraction: Float): List<Cue> {
        if (cues.isEmpty()) return cues
        val clamped = verticalFraction.coerceIn(0f, 1f)
        val (baseLine, anchor) = computeSubtitleLinePlacement(clamped)
        val stackStep = if (clamped > 0.5f) 0.07f else -0.07f
        return cues.mapIndexed { index, cue ->
            val adjustedLine = (baseLine + index * stackStep).coerceIn(0.04f, 0.96f)
            cue.buildUpon()
                .setLine(adjustedLine, Cue.LINE_TYPE_FRACTION)
                .setLineAnchor(anchor)
                .build()
        }
    }
}
