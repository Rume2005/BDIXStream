package com.bdixstream.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bdixstream.app.data.model.AppSettings
import com.bdixstream.app.data.model.EnrichProgress
import com.bdixstream.app.data.model.NetworkDiagnostics
import com.bdixstream.app.ui.components.BdixTopBar
import com.bdixstream.app.ui.components.StatusDot
import com.bdixstream.app.ui.theme.BdixColors
import com.bdixstream.app.ui.viewmodel.ActiveServerBanner

@Composable
fun SettingsScreen(
    settings: AppSettings,
    serverBanner: ActiveServerBanner,
    diagnostics: NetworkDiagnostics,
    enrichProgress: EnrichProgress?,
    isBusySyncing: Boolean,
    isCastConnected: Boolean,
    onCastClick: () -> Unit,
    onOpenServersManager: () -> Unit,
    onReScanAndSync: () -> Unit,
    onToggleDemoServer: (Boolean) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onEnrichNow: () -> Unit,
    onClearMediaCache: () -> Unit
) {
    var omdbKeyInput by remember(settings.omdbApiKey) { mutableStateOf(settings.omdbApiKey) }
    var tmdbKeyInput by remember(settings.tmdbApiKey) { mutableStateOf(settings.tmdbApiKey) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BdixColors.Background)
    ) {
        BdixTopBar(
            title = "Settings",
            isCastConnected = isCastConnected,
            onCastClick = onCastClick
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Auto-Connected BDIX Server Hub Card
            item(key = "bdix_hub") {
                SettingsCard(title = "BDIX FTP Server Connection (Auto-Selected)") {
                    Surface(
                        color = BdixColors.SurfaceElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenServersManager)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Icon(Icons.Default.Dns, contentDescription = null, tint = if (serverBanner.onlineCount > 0) BdixColors.Emerald else BdixColors.Amber)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StatusDot(color = if (serverBanner.onlineCount > 0) BdixColors.Emerald else BdixColors.Amber)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = serverBanner.activeServer?.name ?: "No BDIX Server Connected",
                                        color = BdixColors.TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                }
                                Spacer(Modifier.height(2.dp))
                                val detailText = buildList {
                                    serverBanner.activeServer?.latencyMs?.takeIf { !serverBanner.activeServer.isDemo }?.let { add("${it}ms ping") }
                                    add("${serverBanner.onlineCount}/${serverBanner.totalCount} BDIX online")
                                    diagnostics.ispName?.let { add(it) }
                                }.joinToString(" • ")
                                Text(detailText, color = BdixColors.TextSecondary, fontSize = 11.sp)
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = BdixColors.TextSecondary)
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onReScanAndSync,
                            enabled = !isBusySyncing,
                            colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isBusySyncing) "Syncing..." else "Auto-Scan & Sync", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = onOpenServersManager,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Servers / Add FTP", color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
            }

            // Demo Sandbox Toggle
            item(key = "demo_card") {
                SettingsCard(title = "Demo Fallback Catalog") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable Demo Sandbox", color = BdixColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(
                                "Auto-hides once real BDIX servers sync. Useful when testing off-BDIX networks.",
                                color = BdixColors.TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = settings.enableDemoServer,
                            onCheckedChange = onToggleDemoServer,
                            colors = SwitchDefaults.colors(checkedTrackColor = BdixColors.Crimson)
                        )
                    }
                }
            }

            // IMDb / OMDb / TMDB / TVMaze Metadata Enrichment
            item(key = "metadata_card") {
                SettingsCard(title = "IMDb Ratings & Metadata Enrichment") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Enrich TV Series (TVMaze)", color = BdixColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text("Free, no key required — fetches ratings, genres & posters.", color = BdixColors.TextSecondary, fontSize = 11.sp)
                        }
                        Switch(
                            checked = settings.enableTvMazeEnrichment,
                            onCheckedChange = { enabled -> onUpdateSettings { it.copy(enableTvMazeEnrichment = enabled) } },
                            colors = SwitchDefaults.colors(checkedTrackColor = BdixColors.Crimson)
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    OutlinedTextField(
                        value = omdbKeyInput,
                        onValueChange = { omdbKeyInput = it },
                        label = { Text("OMDb API Key (Official IMDb Ratings)") },
                        placeholder = { Text("Free key from omdbapi.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(8.dp))

                    OutlinedTextField(
                        value = tmdbKeyInput,
                        onValueChange = { tmdbKeyInput = it },
                        label = { Text("TMDB API Key (Posters & Genres)") },
                        placeholder = { Text("Optional key from themoviedb.org") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { onUpdateSettings { it.copy(omdbApiKey = omdbKeyInput.trim(), tmdbApiKey = tmdbKeyInput.trim()) } },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Save Keys", color = Color.White, fontSize = 12.sp)
                        }

                        Button(
                            onClick = {
                                onUpdateSettings { it.copy(omdbApiKey = omdbKeyInput.trim(), tmdbApiKey = tmdbKeyInput.trim()) }
                                onEnrichNow()
                            },
                            enabled = enrichProgress == null,
                            colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Enrich Library", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (enrichProgress != null) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Enriching (${enrichProgress.processed}/${enrichProgress.total}): ${enrichProgress.currentTitle}",
                            color = BdixColors.ImdbGold,
                            fontSize = 11.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        val frac = if (enrichProgress.total > 0) enrichProgress.processed.toFloat() / enrichProgress.total else 0f
                        LinearProgressIndicator(progress = { frac }, color = BdixColors.ImdbGold, trackColor = BdixColors.SurfaceBorder, modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            // Scanner & Crawler Performance Tuning
            item(key = "crawler_card") {
                SettingsCard(title = "Scanner & Low-RAM Crawler Tuning") {
                    Text("Probe Timeout: ${settings.probeTimeoutMs} ms", color = BdixColors.TextPrimary, fontSize = 13.sp)
                    Slider(
                        value = settings.probeTimeoutMs.toFloat(),
                        onValueChange = { v -> onUpdateSettings { it.copy(probeTimeoutMs = v.toInt()) } },
                        valueRange = 1200f..5000f,
                        steps = 7,
                        colors = SliderDefaults.colors(thumbColor = BdixColors.Crimson, activeTrackColor = BdixColors.Crimson)
                    )

                    Text("Folder Crawl Depth: ${settings.maxCrawlDepth} levels", color = BdixColors.TextPrimary, fontSize = 13.sp)
                    Slider(
                        value = settings.maxCrawlDepth.toFloat(),
                        onValueChange = { v -> onUpdateSettings { it.copy(maxCrawlDepth = v.toInt()) } },
                        valueRange = 1f..5f,
                        steps = 3,
                        colors = SliderDefaults.colors(thumbColor = BdixColors.Crimson, activeTrackColor = BdixColors.Crimson)
                    )

                    Text("Max Videos per Server: ${settings.maxItemsPerServer}", color = BdixColors.TextPrimary, fontSize = 13.sp)
                    Slider(
                        value = settings.maxItemsPerServer.toFloat(),
                        onValueChange = { v -> onUpdateSettings { it.copy(maxItemsPerServer = v.toInt()) } },
                        valueRange = 80f..500f,
                        steps = 6,
                        colors = SliderDefaults.colors(thumbColor = BdixColors.Crimson, activeTrackColor = BdixColors.Crimson)
                    )
                }
            }

            // Playback & Cache
            item(key = "playback_card") {
                SettingsCard(title = "Playback & Storage") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Default to External Player (VLC / MX)", color = BdixColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text("Off = built-in low-RAM Media3 ExoPlayer with subtitles & gestures.", color = BdixColors.TextSecondary, fontSize = 11.sp)
                        }
                        Switch(
                            checked = settings.preferExternalPlayer,
                            onCheckedChange = { pref -> onUpdateSettings { it.copy(preferExternalPlayer = pref) } },
                            colors = SwitchDefaults.colors(checkedTrackColor = BdixColors.Crimson)
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = onClearMediaCache, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Text("Clear Indexed Media Cache", color = BdixColors.RoseError, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Surface(
        color = BdixColors.Surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = title, color = BdixColors.ImdbGold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}
