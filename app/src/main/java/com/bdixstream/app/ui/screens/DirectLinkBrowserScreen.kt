package com.bdixstream.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bdixstream.app.data.model.ExternalTrack
import com.bdixstream.app.data.remote.DirectLinkListingResult
import com.bdixstream.app.data.remote.DirectLinkSource
import com.bdixstream.app.data.remote.DirectoryEntry
import com.bdixstream.app.data.remote.HttpDirectoryParser
import com.bdixstream.app.data.repository.BdixRepository
import com.bdixstream.app.ui.components.BdixTopBar
import com.bdixstream.app.ui.components.formatBytes
import com.bdixstream.app.ui.theme.BdixColors
import java.util.Locale

private data class DirectFolderNode(
    val title: String,
    val url: String,
    val fallbackUrl: String? = null
)

/**
 * Live CircleFTP Direct Link directory browser opened from the top-left 3-line "More" menu.
 * Mirrors CircleFTP's own Direct Link folder hierarchy on demand without clogging the main sync:
 * - Tap any folder to browse deeper (Back button steps up one folder cleanly).
 * - Tap any playable video file (.mp4, .mkv, .avi, .webm, .mov, .m4v, .ts, .flv, .m3u8, etc.) to
 *   automatically copy its direct link to clipboard AND play it inside Streamer's built-in player.
 * - Tap the Download button on any playable video file to download directly at uncapped speed.
 */
@Composable
fun DirectLinkBrowserScreen(
    source: DirectLinkSource,
    repository: BdixRepository,
    isCastConnected: Boolean,
    onBack: () -> Unit,
    onCastClick: (title: String, streamUrl: String) -> Unit,
    onPlayDirectFile: (
        title: String,
        fileUrl: String,
        fileName: String,
        subtitleText: String,
        subtitles: List<ExternalTrack>,
        audioTracks: List<ExternalTrack>
    ) -> Unit,
    onDownloadDirectFile: (title: String, fileUrl: String, fileName: String) -> Unit
) {
    val context = LocalContext.current
    var folderStack by remember(source.id) {
        mutableStateOf(
            listOf(
                DirectFolderNode(
                    title = source.title,
                    url = source.url,
                    fallbackUrl = source.fallbackUrl
                )
            )
        )
    }
    var filterQuery by remember(folderStack.last().url) { mutableStateOf("") }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var listing by remember { mutableStateOf<DirectLinkListingResult?>(null) }

    val currentNode = folderStack.last()

    fun navigateUpOrExit() {
        if (folderStack.size > 1) {
            folderStack = folderStack.dropLast(1)
        } else {
            onBack()
        }
    }

    BackHandler(enabled = folderStack.size > 1) {
        folderStack = folderStack.dropLast(1)
    }

    LaunchedEffect(currentNode.url, reloadNonce) {
        isLoading = true
        listing = runCatching {
            val res = repository.browseDirectLinkDirectory(currentNode.url, currentNode.fallbackUrl)
            if (res.errorMessage != null && res.folders.isEmpty() && res.videos.isEmpty()) {
                val isHttpStatus = res.errorMessage.contains("HTTP ", ignoreCase = true)
                if (isHttpStatus) res else res.copy(errorMessage = BdixRepository.CIRCLE_FTP_NOT_BDIX_ERROR)
            } else res
        }.getOrElse {
            DirectLinkListingResult(
                resolvedUrl = currentNode.url,
                errorMessage = BdixRepository.CIRCLE_FTP_NOT_BDIX_ERROR
            )
        }
        isLoading = false
    }

    fun copyLinkToClipboard(url: String, showPlayingToast: Boolean) {
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("CircleFTP Direct Link", url))
            val msg = if (showPlayingToast) "Link copied • Playing in Streamer" else "Direct link copied"
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    val filteredFolders = remember(listing, filterQuery) {
        val all = listing?.folders.orEmpty()
        val q = filterQuery.trim().lowercase()
        if (q.isEmpty()) all else all.filter { it.name.lowercase().contains(q) }
    }

    val filteredVideos = remember(listing, filterQuery) {
        val all = listing?.videos.orEmpty()
        val q = filterQuery.trim().lowercase()
        if (q.isEmpty()) all else all.filter { it.name.lowercase().contains(q) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BdixColors.Background)
    ) {
        BdixTopBar(
            title = currentNode.title,
            serverPillText = source.serverTag,
            isServerOnline = listing?.errorMessage == null,
            isCastConnected = isCastConnected,
            onBackClick = ::navigateUpOrExit,
            onServerPillClick = { reloadNonce++ },
            onCastClick = {
                val firstVid = listing?.videos?.firstOrNull()
                if (firstVid != null) {
                    onCastClick(firstVid.name.substringBeforeLast('.'), firstVid.url)
                } else {
                    onCastClick(currentNode.title, currentNode.url)
                }
            }
        )

        // Breadcrumb bar + refresh button
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(BdixColors.Surface)
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState())
            ) {
                folderStack.forEachIndexed { idx, node ->
                    val isLast = idx == folderStack.lastIndex
                    if (idx > 0) {
                        Text(
                            text = " / ",
                            color = BdixColors.TextMuted,
                            fontSize = 11.5.sp
                        )
                    }
                    Text(
                        text = node.title,
                        color = if (isLast) BdixColors.CrimsonSoft else BdixColors.TextSecondary,
                        fontWeight = if (isLast) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = !isLast) {
                                folderStack = folderStack.take(idx + 1)
                            }
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                    )
                }
            }
            IconButton(
                onClick = { reloadNonce++ },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh Folder",
                    tint = BdixColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        HorizontalDivider(color = BdixColors.SurfaceBorder, thickness = 0.75.dp)

        // Fast instant filter inside current folder
        OutlinedTextField(
            value = filterQuery,
            onValueChange = { filterQuery = it },
            placeholder = {
                Text(
                    text = "Filter folders & files in ${currentNode.title}...",
                    color = BdixColors.TextMuted,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = BdixColors.TextSecondary) },
            trailingIcon = {
                if (filterQuery.isNotEmpty()) {
                    IconButton(onClick = { filterQuery = "" }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear", tint = BdixColors.TextSecondary)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = BdixColors.Surface,
                unfocusedContainerColor = BdixColors.Surface,
                focusedBorderColor = BdixColors.Crimson,
                unfocusedBorderColor = BdixColors.SurfaceBorder,
                focusedTextColor = BdixColors.TextPrimary,
                unfocusedTextColor = BdixColors.TextPrimary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp)
        )

        when {
            isLoading -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = BdixColors.Crimson)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Opening ${source.serverTag} folder...",
                            color = BdixColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            listing?.errorMessage != null && filteredFolders.isEmpty() && filteredVideos.isEmpty() -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(28.dp)
                        .navigationBarsPadding()
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Unable to Open Direct Link Folder",
                            color = BdixColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = listing?.errorMessage.orEmpty(),
                            color = BdixColors.TextSecondary,
                            fontSize = 12.5.sp
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = { reloadNonce++ },
                            colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Retry", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            filteredFolders.isEmpty() && filteredVideos.isEmpty() -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(28.dp)
                        .navigationBarsPadding()
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (filterQuery.isNotBlank()) "No matches for \"$filterQuery\"" else "No playable folders or files found",
                            color = BdixColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Games & software directories are hidden automatically.",
                            color = BdixColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            else -> {
                LazyColumn(
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                ) {
                    item(key = "summary_counts") {
                        Text(
                            text = "${filteredFolders.size} folders • ${filteredVideos.size} playable files",
                            color = BdixColors.TextSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }

                    if (filteredFolders.isNotEmpty()) {
                        items(filteredFolders, key = { "dir_${it.url}" }) { folder ->
                            DirectLinkFolderRow(
                                entry = folder,
                                onClick = {
                                    folderStack = folderStack + DirectFolderNode(
                                        title = folder.name.trimEnd('/'),
                                        url = folder.url
                                    )
                                }
                            )
                        }
                    }

                    if (filteredVideos.isNotEmpty()) {
                        items(filteredVideos, key = { "vid_${it.url}" }) { video ->
                            val cleanTitle = video.name.substringBeforeLast('.').ifBlank { video.name }
                            DirectLinkVideoRow(
                                entry = video,
                                onPlay = {
                                    // Automatically copy direct link AND play in built-in player with ONLY matching companion tracks
                                    copyLinkToClipboard(video.url, showPlayingToast = true)
                                    val matchingSubs = HttpDirectoryParser.filterCompanionTracksForVideo(
                                        videoFileName = video.name,
                                        tracks = listing?.subtitles.orEmpty()
                                    )
                                    val matchingAudios = HttpDirectoryParser.filterCompanionTracksForVideo(
                                        videoFileName = video.name,
                                        tracks = listing?.audioTracks.orEmpty()
                                    )
                                    onPlayDirectFile(
                                        cleanTitle,
                                        video.url,
                                        video.name,
                                        "${source.serverTag} • ${currentNode.title}",
                                        matchingSubs,
                                        matchingAudios
                                    )
                                },
                                onDownload = {
                                    onDownloadDirectFile(cleanTitle, video.url, video.name)
                                },
                                onCopyOnly = {
                                    copyLinkToClipboard(video.url, showPlayingToast = false)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DirectLinkFolderRow(
    entry: DirectoryEntry,
    onClick: () -> Unit
) {
    Surface(
        color = BdixColors.Surface,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .background(BdixColors.ImdbGold.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
            ) {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = BdixColors.ImdbGold,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = entry.name.trimEnd('/'),
                color = BdixColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                maxLines = 1,
                modifier = Modifier
                    .weight(1f)
                    .basicMarquee(iterations = Int.MAX_VALUE)
            )
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open folder",
                tint = BdixColors.TextMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun DirectLinkVideoRow(
    entry: DirectoryEntry,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onCopyOnly: () -> Unit
) {
    val ext = entry.name.substringAfterLast('.', "").uppercase(Locale.US).ifBlank { "VIDEO" }
    val sizeText = entry.sizeBytes?.let { formatBytes(it) }

    Surface(
        color = BdixColors.Surface,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BdixColors.Crimson.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onPlay)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .background(BdixColors.Crimson, CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Play",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    color = BdixColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                )
                Spacer(Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = BdixColors.Crimson.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = ext,
                            color = BdixColors.CrimsonSoft,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                    if (!sizeText.isNullOrBlank()) {
                        Text(
                            text = sizeText,
                            color = BdixColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Text(
                        text = "• Tap to copy & play",
                        color = BdixColors.Emerald,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onDownload) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = "Download file",
                    tint = BdixColors.Emerald,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(onClick = onCopyOnly) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = "Copy direct link",
                    tint = BdixColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
