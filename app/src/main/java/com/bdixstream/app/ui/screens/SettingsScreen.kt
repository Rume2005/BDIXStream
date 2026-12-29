package com.bdixstream.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.bdixstream.app.ui.theme.BdixColors

@Composable
fun SettingsScreen(
    settings: AppSettings,
    enrichProgress: EnrichProgress?,
    onToggleDemoServer: (Boolean) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onEnrichNow: () -> Unit,
    onClearMediaCache: () -> Unit
) {
    var omdbKeyInput by remember(settings.omdbApiKey) { mutableStateOf(settings.omdbApiKey) }
    var tmdbKeyInput by remember(settings.tmdbApiKey) { mutableStateOf(settings.tmdbApiKey) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(BdixColors.Background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "Settings",
                color = BdixColors.TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Configure IMDb metadata enrichment, BDIX scanner tuning, and playback",
                color = BdixColors.TextSecondary,
                fontSize = 12.sp
            )
        }

        // Demo Sandbox Toggle
        item {
            SettingsCard(title = "BDIX Demo Sandbox") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Enable Sample BDIX Catalog", color = BdixColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "Includes playable Bangla, Hindi, English, Korean & Anime Movies/Series to test sorting & ExoPlayer on any network.",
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
        item {
            SettingsCard(title = "IMDb Ratings & Metadata Enrichment") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Enrich TV Series (TVMaze)", color = BdixColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Free, no API key required — fetches ratings, genres, posters & synopsis.", color = BdixColors.TextSecondary, fontSize = 11.sp)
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
                    label = { Text("TMDB API Key (HD Posters & Genres)") },
                    placeholder = { Text("Optional key from themoviedb.org") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            onUpdateSettings {
                                it.copy(omdbApiKey = omdbKeyInput.trim(), tmdbApiKey = tmdbKeyInput.trim())
                            }
                        },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Save Keys", color = Color.White, fontSize = 12.sp)
                    }

                    Button(
                        onClick = {
                            onUpdateSettings {
                                it.copy(omdbApiKey = omdbKeyInput.trim(), tmdbApiKey = tmdbKeyInput.trim())
                            }
                            onEnrichNow()
                        },
                        enabled = enrichProgress == null,
                        colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Enrich Indexed Library", fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                    LinearProgressIndicator(
                        progress = { frac },
                        color = BdixColors.ImdbGold,
                        trackColor = BdixColors.SurfaceBorder,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // BDIX Scanner & Crawler Tuning
        item {
            SettingsCard(title = "BDIX Scanner & Directory Crawler") {
                Text(
                    text = "Server Probe Timeout: ${settings.probeTimeoutMs} ms",
                    color = BdixColors.TextPrimary,
                    fontSize = 13.sp
                )
                Slider(
                    value = settings.probeTimeoutMs.toFloat(),
                    onValueChange = { v -> onUpdateSettings { it.copy(probeTimeoutMs = v.toInt()) } },
                    valueRange = 1500f..6000f,
                    steps = 8,
                    colors = SliderDefaults.colors(thumbColor = BdixColors.Crimson, activeTrackColor = BdixColors.Crimson)
                )

                Text(
                    text = "Folder Crawl Depth: ${settings.maxCrawlDepth} levels",
                    color = BdixColors.TextPrimary,
                    fontSize = 13.sp
                )
                Slider(
                    value = settings.maxCrawlDepth.toFloat(),
                    onValueChange = { v -> onUpdateSettings { it.copy(maxCrawlDepth = v.toInt()) } },
                    valueRange = 1f..5f,
                    steps = 3,
                    colors = SliderDefaults.colors(thumbColor = BdixColors.Crimson, activeTrackColor = BdixColors.Crimson)
                )

                Text(
                    text = "Max Videos Indexed per Server: ${settings.maxItemsPerServer}",
                    color = BdixColors.TextPrimary,
                    fontSize = 13.sp
                )
                Slider(
                    value = settings.maxItemsPerServer.toFloat(),
                    onValueChange = { v -> onUpdateSettings { it.copy(maxItemsPerServer = v.toInt()) } },
                    valueRange = 100f..1000f,
                    steps = 8,
                    colors = SliderDefaults.colors(thumbColor = BdixColors.Crimson, activeTrackColor = BdixColors.Crimson)
                )
            }
        }

        // Playback Preferences & Cache
        item {
            SettingsCard(title = "Playback & Storage") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Default to External Player (VLC / MX)", color = BdixColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("When disabled, streams play inside the built-in Media3 ExoPlayer with gesture controls.", color = BdixColors.TextSecondary, fontSize = 11.sp)
                    }
                    Switch(
                        checked = settings.preferExternalPlayer,
                        onCheckedChange = { pref -> onUpdateSettings { it.copy(preferExternalPlayer = pref) } },
                        colors = SwitchDefaults.colors(checkedTrackColor = BdixColors.Crimson)
                    )
                }

                Spacer(Modifier.height(12.dp))

                OutlinedButton(
                    onClick = onClearMediaCache,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Clear Indexed Media Cache", color = BdixColors.RoseError, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        color = BdixColors.Surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                color = BdixColors.ImdbGold,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}
