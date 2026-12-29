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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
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
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.bdixstream.app.BdixStreamApplication
import com.bdixstream.app.data.local.EpisodeEntity
import com.bdixstream.app.data.remote.BdixNetworkFactory
import com.bdixstream.app.ui.components.CastBottomSheet
import com.bdixstream.app.ui.theme.BdixColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

class PlayerActivity : ComponentActivity() {

    private var exoPlayer: ExoPlayer? = null
    private var mediaId: String = ""
    private var currentEpisodeId: String? = null
    private var seriesEpisodes: List<EpisodeEntity> = emptyList()

    @OptIn(UnstableApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enterImmersiveMode()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val appContainer = (application as BdixStreamApplication).container
        mediaId = intent.getStringExtra(EXTRA_MEDIA_ID).orEmpty()
        currentEpisodeId = intent.getStringExtra(EXTRA_EPISODE_ID)
        val initialTitle = intent.getStringExtra(EXTRA_TITLE) ?: "BDIX Stream"
        val initialSubtitleText = intent.getStringExtra(EXTRA_SUBTITLE_TEXT).orEmpty()
        val initialStreamUrl = intent.getStringExtra(EXTRA_STREAM_URL).orEmpty()
        val initialSubtitleUrl = intent.getStringExtra(EXTRA_SUBTITLE_URL)
        val initialPositionMs = intent.getLongExtra(EXTRA_START_POSITION_MS, 0L)
        val qualityBadge = intent.getStringExtra(EXTRA_QUALITY).orEmpty()

        // Dedicated BDIX HTTP/1.1 streaming client (auto Referer, User-Agent, lenient TLS)
        val httpFactory = OkHttpDataSource.Factory(appContainer.streamingHttpClient)
            .setUserAgent(BdixNetworkFactory.USER_AGENT)
        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)

        // Enable constant-bitrate seeking for MKV/AVI/TS/MP4 files on BDIX servers
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)

        // Enable decoder fallback so 10-bit/HEVC/non-standard BDIX MKVs don't fail on hardware decoders
        val renderersFactory = DefaultRenderersFactory(this)
            .setEnableDecoderFallback(true)

        // Low-RAM bounded load control (caps ExoPlayer memory buffer to 16 MB instead of 150+ MB)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(8_000, 20_000, 1_500, 3_000)
            .setTargetBufferBytes(16 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory))
            .setLoadControl(loadControl)
            .build()
        exoPlayer = player

        setContent {
            val scope = rememberCoroutineScope()
            val castState by appContainer.castManager.state.collectAsState()
            var showCastSheet by remember { mutableStateOf(false) }

            var displayTitle by remember { mutableStateOf(initialTitle) }
            var displaySubtitle by remember { mutableStateOf(initialSubtitleText) }
            var activeStreamUrl by remember { mutableStateOf(initialStreamUrl) }
            var resolvedPlayableUrl by remember { mutableStateOf(initialStreamUrl) }
            var activeSubtitleUrl by remember { mutableStateOf(initialSubtitleUrl) }
            var nextEpisode by remember { mutableStateOf<EpisodeEntity?>(null) }
            var resolvingStatus by remember { mutableStateOf<String?>("Connecting to BDIX server...") }
            var customError by remember { mutableStateOf<String?>(null) }

            fun playSourceAsync(url: String, subUrl: String?, resumeMs: Long) {
                scope.launch {
                    customError = null
                    resolvingStatus = "Connecting to BDIX media stream..."
                    val preflight = appContainer.repository.resolvePlayableStream(url, subUrl)
                    val targetUrl = preflight.playableUrl
                    val targetSub = preflight.subtitleUrl

                    if (preflight.diagnosticNote != null && targetUrl.endsWith("/")) {
                        resolvingStatus = null
                        customError = "${preflight.diagnosticNote}\nURL: $targetUrl"
                        return@launch
                    }

                    val finalUrl = if (targetUrl.startsWith("ftp://", ignoreCase = true)) {
                        appContainer.ftpProxy.registerFtpUrl(targetUrl)
                    } else targetUrl

                    val finalSubUrl = targetSub?.let {
                        if (it.startsWith("ftp://", ignoreCase = true)) appContainer.ftpProxy.registerFtpUrl(it) else it
                    }

                    resolvedPlayableUrl = finalUrl
                    resolvingStatus = null

                    val builder = MediaItem.Builder().setUri(Uri.parse(finalUrl))
                    if (!finalSubUrl.isNullOrBlank()) {
                        val subMime = when {
                            finalSubUrl.endsWith(".vtt", ignoreCase = true) -> MimeTypes.TEXT_VTT
                            finalSubUrl.endsWith(".ass", ignoreCase = true) ||
                                finalSubUrl.endsWith(".ssa", ignoreCase = true) -> MimeTypes.TEXT_SSA
                            else -> MimeTypes.APPLICATION_SUBRIP
                        }
                        builder.setSubtitleConfigurations(
                            listOf(
                                MediaItem.SubtitleConfiguration.Builder(Uri.parse(finalSubUrl))
                                    .setMimeType(subMime)
                                    .setLanguage("en")
                                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                                    .build()
                            )
                        )
                    }

                    player.setMediaItem(builder.build())
                    player.prepare()
                    if (resumeMs > 3_000L) {
                        player.seekTo(resumeMs)
                    }
                    player.playWhenReady = true
                }
            }

            LaunchedEffect(Unit) {
                playSourceAsync(initialStreamUrl, initialSubtitleUrl, initialPositionMs)
                if (mediaId.isNotBlank() && !currentEpisodeId.isNullOrBlank()) {
                    seriesEpisodes = appContainer.repository.getEpisodesForSeries(mediaId)
                    val curIdx = seriesEpisodes.indexOfFirst { it.id == currentEpisodeId }
                    if (curIdx >= 0 && curIdx + 1 < seriesEpisodes.size) {
                        nextEpisode = seriesEpisodes[curIdx + 1]
                    }
                }
            }

            // Periodic watch progress persistence (every 8s to keep disk I/O light)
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
                nextEpisode = nextEpisode,
                onBack = {
                    saveProgress(player)
                    finish()
                },
                onRetry = {
                    playSourceAsync(activeStreamUrl, activeSubtitleUrl, player.currentPosition.coerceAtLeast(0L))
                },
                onCopyUrl = {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("BDIX Stream URL", resolvedPlayableUrl))
                    Toast.makeText(this, "Copied stream URL", Toast.LENGTH_SHORT).show()
                },
                onNextEpisode = { ep ->
                    saveProgress(player)
                    currentEpisodeId = ep.id
                    displaySubtitle = "${ep.episodeCode} • ${ep.title}"
                    activeStreamUrl = ep.streamUrl
                    activeSubtitleUrl = ep.subtitleUrl
                    playSourceAsync(ep.streamUrl, ep.subtitleUrl, ep.lastPositionMs)
                    val nextIdx = seriesEpisodes.indexOfFirst { it.id == ep.id } + 1
                    nextEpisode = seriesEpisodes.getOrNull(nextIdx)
                },
                onOpenCast = {
                    showCastSheet = true
                    scope.launch { appContainer.castManager.discoverDevices() }
                },
                onOpenExternal = {
                    player.pause()
                    ExternalPlayerLauncher.openExternal(
                        context = this,
                        streamUrl = resolvedPlayableUrl,
                        title = if (displaySubtitle.isNotBlank()) "$displayTitle - $displaySubtitle" else displayTitle,
                        subtitleUrl = activeSubtitleUrl
                    )
                },
                onEnterPip = { enterPipIfSupported() },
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
                    onOpenExternalCast = {
                        appContainer.castManager.openExternalCastApp(this, displayTitle, resolvedPlayableUrl)
                    },
                    onDismiss = { showCastSheet = false }
                )
            }
        }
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
        val dur = player.duration.coerceAtLeast(0L)
        if (pos <= 0L) return
        val repo = (application as BdixStreamApplication).container.repository
        lifecycleScope.launch {
            repo.savePlaybackProgress(mediaId, currentEpisodeId, pos, dur)
        }
    }

    private fun enterImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun enterPipIfSupported() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            runCatching { enterPictureInPictureMode(params) }
        }
    }

    private fun adjustBrightness(delta: Float): Float {
        val lp = window.attributes
        val current = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
        val next = (current + delta).coerceIn(0.05f, 1.0f)
        lp.screenBrightness = next
        window.attributes = lp
        return next
    }

    private fun adjustVolume(delta: Float): Float {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val curFraction = curVol.toFloat() / maxVol.toFloat()
        val nextFraction = (curFraction + delta).coerceIn(0f, 1f)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (nextFraction * maxVol).toInt(), 0)
        return nextFraction
    }

    companion object {
        private const val EXTRA_MEDIA_ID = "media_id"
        private const val EXTRA_EPISODE_ID = "episode_id"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_SUBTITLE_TEXT = "subtitle_text"
        private const val EXTRA_STREAM_URL = "stream_url"
        private const val EXTRA_SUBTITLE_URL = "subtitle_url"
        private const val EXTRA_START_POSITION_MS = "start_position_ms"
        private const val EXTRA_QUALITY = "quality"

        fun createIntent(
            context: Context,
            mediaId: String,
            title: String,
            streamUrl: String,
            subtitleText: String = "",
            subtitleUrl: String? = null,
            episodeId: String? = null,
            startPositionMs: Long = 0L,
            quality: String? = null
        ): Intent = Intent(context, PlayerActivity::class.java).apply {
            putExtra(EXTRA_MEDIA_ID, mediaId)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_STREAM_URL, streamUrl)
            putExtra(EXTRA_SUBTITLE_TEXT, subtitleText)
            putExtra(EXTRA_SUBTITLE_URL, subtitleUrl)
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
    nextEpisode: EpisodeEntity?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onCopyUrl: () -> Unit,
    onNextEpisode: (EpisodeEntity) -> Unit,
    onOpenCast: () -> Unit,
    onOpenExternal: () -> Unit,
    onEnterPip: () -> Unit,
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
    var showTracksDialog by remember { mutableStateOf(false) }
    var currentTracks by remember { mutableStateOf(Tracks.EMPTY) }
    var hudMessage by remember { mutableStateOf<String?>(null) }
    var hudIsBrightness by remember { mutableStateOf(false) }

    val displayError = externalError ?: playerError

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    playerError = null
                    durationMs = player.duration.coerceAtLeast(0L)
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                val cause = error.cause
                val detail = when (cause) {
                    is HttpDataSource.InvalidResponseCodeException ->
                        "HTTP ${cause.responseCode} from BDIX server (${cause.responseMessage ?: "Access denied / Not found"})"
                    is HttpDataSource.HttpDataSourceException ->
                        "Could not connect to BDIX stream: ${cause.cause?.message ?: cause.message ?: "Network unreachable"}"
                    else ->
                        error.localizedMessage ?: "Unsupported codec or stream error (${error.errorCodeName})"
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
            if (!isScrubbing && isPlaying) {
                currentPosMs = player.currentPosition.coerceAtLeast(0L)
                durationMs = player.duration.coerceAtLeast(0L)
            }
            delay(500L)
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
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
                                player.seekTo((player.currentPosition - 10_000L).coerceAtLeast(0L))
                                hudIsBrightness = false
                                hudMessage = "-10s"
                            } else {
                                val target = (player.currentPosition + 10_000L)
                                    .coerceAtMost(player.duration.coerceAtLeast(0L))
                                player.seekTo(target)
                                hudIsBrightness = false
                                hudMessage = "+10s"
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures { change, dragAmount ->
                        val delta = -dragAmount / (size.height.coerceAtLeast(1) * 1.4f)
                        if (change.position.x < size.width / 2f) {
                            val level = onAdjustBrightness(delta)
                            hudIsBrightness = true
                            hudMessage = "Brightness ${(level * 100).toInt()}%"
                        } else {
                            val level = onAdjustVolume(delta)
                            hudIsBrightness = false
                            hudMessage = "Volume ${(level * 100).toInt()}%"
                        }
                    }
                }
        )

        // Buffering / Resolving indicator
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

        // Gesture HUD
        if (hudMessage != null) {
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 72.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    if (hudMessage!!.startsWith("Brightness") || hudMessage!!.startsWith("Volume")) {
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

        // Diagnostic Playback Error Card
        if (displayError != null) {
            Surface(
                color = Color(0xF0141923),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 28.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(20.dp)
                ) {
                    Text("Stream Connection Issue", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(displayError, color = Color(0xFFB0B8C8), fontSize = 12.sp)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            playerError = null
                            onRetry()
                        }) {
                            Text("Retry", color = BdixColors.ImdbGold)
                        }
                        TextButton(onClick = onOpenExternal) {
                            Text("VLC / MX", color = BdixColors.CrimsonSoft, fontWeight = FontWeight.Bold)
                        }
                        TextButton(onClick = onCopyUrl) {
                            Text("Copy URL", color = Color.White)
                        }
                    }
                }
            }
        }

        // Controls Overlay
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
                // Top Control Bar (with Cast button in the top-right!)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 14.dp, vertical = 12.dp)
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

                    TextButton(onClick = {
                        speedIndex = (speedIndex + 1) % speeds.size
                        player.playbackParameters = PlaybackParameters(speeds[speedIndex])
                    }) {
                        Icon(Icons.Default.Speed, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("${speeds[speedIndex]}x", color = Color.White, fontSize = 12.sp)
                    }

                    IconButton(onClick = { showTracksDialog = true }) {
                        Icon(Icons.Default.Subtitles, contentDescription = "Tracks", tint = Color.White)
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

                    IconButton(onClick = onOpenExternal) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "External Player", tint = Color.White)
                    }

                    // Cast button in top-right corner
                    IconButton(onClick = onOpenCast) {
                        Icon(
                            imageVector = if (isCastConnected) Icons.Default.CastConnected else Icons.Default.Cast,
                            contentDescription = "Cast to TV",
                            tint = if (isCastConnected) BdixColors.Emerald else Color.White
                        )
                    }
                }

                // Center Transport Controls
                if (!isBuffering && resolvingStatus == null && displayError == null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(32.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        IconButton(
                            onClick = { player.seekTo((player.currentPosition - 10_000L).coerceAtLeast(0L)) },
                            modifier = Modifier
                                .size(50.dp)
                                .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                        ) {
                            Icon(Icons.Default.Replay10, contentDescription = "-10s", tint = Color.White, modifier = Modifier.size(28.dp))
                        }

                        IconButton(
                            onClick = { if (player.isPlaying) player.pause() else player.play() },
                            modifier = Modifier
                                .size(64.dp)
                                .background(BdixColors.Crimson, CircleShape)
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(36.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                val target = (player.currentPosition + 10_000L).coerceAtMost(player.duration.coerceAtLeast(0L))
                                player.seekTo(target)
                            },
                            modifier = Modifier
                                .size(50.dp)
                                .background(Color.Black.copy(alpha = 0.45f), CircleShape)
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
                    val safeDuration = durationMs.coerceAtLeast(1L)
                    val sliderVal = if (isScrubbing) scrubPosition else (currentPosMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

                    Slider(
                        value = sliderVal,
                        onValueChange = { frac ->
                            isScrubbing = true
                            scrubPosition = frac
                        },
                        onValueChangeFinished = {
                            val targetMs = (scrubPosition * safeDuration).toLong()
                            player.seekTo(targetMs)
                            currentPosMs = targetMs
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
                        val shownPos = if (isScrubbing) (scrubPosition * safeDuration).toLong() else currentPosMs
                        Text(
                            text = "${formatDuration(shownPos)} / ${formatDuration(durationMs)}",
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
                                    Text(
                                        text = "Next: ${nextEpisode.episodeCode}",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTracksDialog) {
        TrackSelectorDialog(player = player, tracks = currentTracks, onDismiss = { showTracksDialog = false })
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun TrackSelectorDialog(
    player: ExoPlayer,
    tracks: Tracks,
    onDismiss: () -> Unit
) {
    val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    val textGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BdixColors.Surface,
        titleContentColor = Color.White,
        textContentColor = Color(0xFFCBD5E1),
        title = { Text("Audio & Subtitles", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Audio Tracks", fontWeight = FontWeight.SemiBold, color = BdixColors.ImdbGold, fontSize = 13.sp)
                if (audioGroups.isEmpty()) {
                    Text("Default Audio", fontSize = 13.sp)
                } else {
                    audioGroups.forEachIndexed { idx, group ->
                        val fmt = group.getTrackFormat(0)
                        val label = listOfNotNull(fmt.label, fmt.language?.uppercase(), "Track ${idx + 1}")
                            .distinct().joinToString(" • ")
                        val selected = group.isSelected
                        Text(
                            text = (if (selected) "✓ " else "   ") + label,
                            color = if (selected) Color.White else BdixColors.TextSecondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    player.trackSelectionParameters = player.trackSelectionParameters
                                        .buildUpon()
                                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
                                        .build()
                                    onDismiss()
                                }
                                .padding(vertical = 6.dp)
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text("Subtitles", fontWeight = FontWeight.SemiBold, color = BdixColors.ImdbGold, fontSize = 13.sp)
                Text(
                    text = "Disable Subtitles",
                    color = BdixColors.TextSecondary,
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
                textGroups.forEachIndexed { idx, group ->
                    val fmt = group.getTrackFormat(0)
                    val label = listOfNotNull(fmt.label, fmt.language?.uppercase(), "Subtitle ${idx + 1}")
                        .distinct().joinToString(" • ")
                    val selected = group.isSelected
                    Text(
                        text = (if (selected) "✓ " else "   ") + label,
                        color = if (selected) Color.White else BdixColors.TextSecondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                player.trackSelectionParameters = player.trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                    .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
                                    .build()
                                onDismiss()
                            }
                            .padding(vertical = 6.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = BdixColors.CrimsonSoft) }
        }
    )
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
