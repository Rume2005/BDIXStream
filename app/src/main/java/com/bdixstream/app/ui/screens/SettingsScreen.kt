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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.bdixstream.app.ui.RefreshRateInfo
import com.bdixstream.app.ui.components.BdixTopBar
import com.bdixstream.app.ui.components.StatusDot
import com.bdixstream.app.ui.theme.BdixColors
import com.bdixstream.app.ui.viewmodel.ActiveServerBanner

@Composable
fun SettingsScreen(
    settings: AppSettings,
    refreshRateInfo: RefreshRateInfo,
    serverBanner: ActiveServerBanner,
    diagnostics: NetworkDiagnostics,
    enrichProgress: EnrichProgress?,
    isBusySyncing: Boolean,
    isCastConnected: Boolean,
    onCastClick: () -> Unit,
    onRefreshCircleFtp: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onEnrichNow: () -> Unit,
    onResetCatalog: () -> Unit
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
            // Dedicated CircleFTP Source Card (no multi-BDIX server scanning)
            item(key = "circleftp_hub") {
                SettingsCard(title = "CircleFTP Streaming Source") {
                    Surface(
                        color = BdixColors.SurfaceElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(12.dp))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Icon(
                                Icons.Default.Dns,
                                contentDescription = null,
                                tint = if (serverBanner.isOnline) BdixColors.Emerald else BdixColors.Amber
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StatusDot(color = if (serverBanner.isOnline) BdixColors.Emerald else BdixColors.Amber)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Circle FTP (new.circleftp.net)",
                                        color = BdixColors.TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                }
                                Spacer(Modifier.height(2.dp))
                                val detailText = buildList {
                                    add("http://new.circleftp.net/")
                                    serverBanner.activeServer?.latencyMs?.let { add("${it}ms") }
                                    diagnostics.ispName?.let { add(it) }
                                }.joinToString(" • ")
                                Text(detailText, color = BdixColors.TextSecondary, fontSize = 11.sp)
                                val err = serverBanner.activeServer?.lastError
                                if (!err.isNullOrBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(err, color = BdixColors.Amber, fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Button(
                        onClick = onRefreshCircleFtp,
                        enabled = !isBusySyncing,
                        colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (isBusySyncing) "Syncing CircleFTP..." else "Sync Latest Titles from CircleFTP",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Unlocked 144Hz Display Status Card
            item(key = "display_hz") {
                SettingsCard(title = "Display & Performance") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Speed, contentDescription = null, tint = BdixColors.Emerald, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "High Refresh Rate Unlocked (Up to 144Hz)",
                                color = BdixColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Active: ${refreshRateInfo.activeHz} Hz  •  Device Max: ${refreshRateInfo.maxSupportedHz} Hz",
                                color = BdixColors.Emerald,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // IMDb / TVMaze / OMDb / TMDB Metadata Enrichment
            item(key = "metadata_card") {
                SettingsCard(title = "IMDb Ratings, Posters & Synopses") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Enrich Posters & IMDb Info", color = BdixColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text("Free zero-key IMDb, TVMaze & Wikipedia posters, ratings & plots.", color = BdixColors.TextSecondary, fontSize = 11.sp)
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
                        label = { Text("OMDb API Key (Optional IMDb Ratings)") },
                        placeholder = { Text("Optional free key from omdbapi.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(8.dp))

                    OutlinedTextField(
                        value = tmdbKeyInput,
                        onValueChange = { tmdbKeyInput = it },
                        label = { Text("TMDB API Key (Optional Backdrops)") },
                        placeholder = { Text("Optional free key from themoviedb.org") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { onUpdateSettings { it.copy(omdbApiKey = omdbKeyInput.trim(), tmdbApiKey = tmdbKeyInput.trim()) } },
                            shape = RoundedCornerShape(10.dp)
                        ) { Text("Save Keys", color = Color.White, fontSize = 12.sp) }

                        Button(
                            onClick = {
                                onUpdateSettings { it.copy(omdbApiKey = omdbKeyInput.trim(), tmdbApiKey = tmdbKeyInput.trim()) }
                                onEnrichNow()
                            },
                            enabled = enrichProgress == null,
                            colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) { Text("Refresh IMDb & Posters", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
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

            // Storage
            item(key = "storage_card") {
                SettingsCard(title = "Catalog Cache") {
                    OutlinedButton(onClick = onResetCatalog, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Text("Reset & Reload CircleFTP Catalog", color = BdixColors.RoseError, fontWeight = FontWeight.SemiBold)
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
