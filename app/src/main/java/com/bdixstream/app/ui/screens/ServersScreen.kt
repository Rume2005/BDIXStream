package com.bdixstream.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bdixstream.app.data.local.BdixServerEntity
import com.bdixstream.app.data.model.CrawlProgress
import com.bdixstream.app.data.model.NetworkDiagnostics
import com.bdixstream.app.data.model.ServerProtocol
import com.bdixstream.app.data.model.ServerStatus
import com.bdixstream.app.ui.components.StatusDot
import com.bdixstream.app.ui.theme.BdixColors
import com.bdixstream.app.ui.viewmodel.ScanState
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ServersScreen(
    servers: List<BdixServerEntity>,
    diagnostics: NetworkDiagnostics,
    scanState: ScanState,
    crawlProgress: CrawlProgress?,
    onRefreshDiagnostics: () -> Unit,
    onScanAll: () -> Unit,
    onSyncAllOnline: () -> Unit,
    onProbeSingle: (String) -> Unit,
    onSyncSingle: (BdixServerEntity) -> Unit,
    onBrowseServer: (String) -> Unit,
    onAddCustomServer: (String, String, ServerProtocol, String, String?, String?) -> Unit,
    onDeleteServer: (String) -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }

    val onlineCount = servers.count { it.status == ServerStatus.ONLINE }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(BdixColors.Background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header + Add Custom Server
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text(
                        text = "BDIX FTP Servers",
                        color = BdixColors.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "$onlineCount connected out of ${servers.size} configured",
                        color = BdixColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
                Button(
                    onClick = { showAddDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add FTP", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Network & ISP Diagnostics Card
        item {
            IspDiagnosticsCard(
                diagnostics = diagnostics,
                onRefresh = onRefreshDiagnostics
            )
        }

        // Primary Scanner & Sync Controls
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onScanAll,
                    enabled = !scanState.isScanning,
                    colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (scanState.isScanning) "Scanning..." else "Scan Connected BDIX",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                }

                OutlinedButton(
                    onClick = onSyncAllOnline,
                    enabled = onlineCount > 0 && crawlProgress == null,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Sync, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Sync Online", color = Color.White, fontSize = 13.sp)
                }
            }
        }

        // Live Scan Progress
        if (scanState.isScanning) {
            item {
                Surface(
                    color = BdixColors.SurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Probing BDIX Servers (${scanState.checkedCount}/${scanState.totalCount}) • ${scanState.lastScannedName}",
                            color = BdixColors.ImdbGold,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(6.dp))
                        val progress = if (scanState.totalCount > 0) {
                            scanState.checkedCount.toFloat() / scanState.totalCount.toFloat()
                        } else 0f
                        LinearProgressIndicator(
                            progress = { progress },
                            color = BdixColors.ImdbGold,
                            trackColor = BdixColors.SurfaceBorder,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // Live Crawl Progress
        if (crawlProgress != null) {
            item {
                Surface(
                    color = BdixColors.SurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BdixColors.Emerald.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Indexing ${crawlProgress.serverName} — ${crawlProgress.videosFound} videos found",
                            color = BdixColors.Emerald,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Folder (${crawlProgress.directoriesScanned}): ${crawlProgress.currentDirectory}",
                            color = BdixColors.TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            color = BdixColors.Emerald,
                            trackColor = BdixColors.SurfaceBorder,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // Server List
        items(servers, key = { it.id }) { server ->
            BdixServerCard(
                server = server,
                onProbe = { onProbeSingle(server.id) },
                onSync = { onSyncSingle(server) },
                onBrowse = { onBrowseServer(server.id) },
                onDelete = if (server.isCustom) { { onDeleteServer(server.id) } } else null
            )
        }
    }

    if (showAddDialog) {
        AddCustomServerDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { name, url, proto, isp, user, pass ->
                onAddCustomServer(name, url, proto, isp, user, pass)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun IspDiagnosticsCard(
    diagnostics: NetworkDiagnostics,
    onRefresh: () -> Unit
) {
    Surface(
        color = BdixColors.Surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.NetworkCheck, contentDescription = null, tint = BdixColors.SkyBlue, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Your Network & ISP Details",
                        color = BdixColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
                IconButton(onClick = onRefresh, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh ISP", tint = BdixColors.TextSecondary, modifier = Modifier.size(16.dp))
                }
            }

            Spacer(Modifier.height(8.dp))

            DetailRow("Connection", diagnostics.connectionType)
            DetailRow("ISP", diagnostics.ispName ?: "Detecting...")
            DetailRow("Public IP / ASN", listOfNotNull(diagnostics.publicIp, diagnostics.asn).joinToString(" • ").ifBlank { "—" })
            DetailRow("Local IP", diagnostics.localIp)
            DetailRow(
                "BDIX Region",
                if (diagnostics.isBangladeshIp) {
                    "Bangladesh (${diagnostics.city ?: "BD"}) — BDIX Ready"
                } else {
                    listOfNotNull(diagnostics.city, diagnostics.country).joinToString(", ")
                        .ifBlank { "External / Checking" }
                },
                valueColor = if (diagnostics.isBangladeshIp) BdixColors.Emerald else BdixColors.Amber
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BdixServerCard(
    server: BdixServerEntity,
    onProbe: () -> Unit,
    onSync: () -> Unit,
    onBrowse: () -> Unit,
    onDelete: (() -> Unit)?
) {
    var expanded by remember { mutableStateOf(server.status == ServerStatus.ONLINE && !server.isDemo) }

    val statusColor = when (server.status) {
        ServerStatus.ONLINE -> BdixColors.Emerald
        ServerStatus.PROBING -> BdixColors.ImdbGold
        ServerStatus.AUTH_REQUIRED -> BdixColors.Amber
        ServerStatus.OFFLINE, ServerStatus.ERROR -> BdixColors.RoseError
        ServerStatus.UNKNOWN -> BdixColors.TextMuted
    }

    val rootDirs = remember(server.rootDirectoriesJson) {
        runCatching { Json.decodeFromString<List<String>>(server.rootDirectoriesJson) }
            .getOrDefault(emptyList())
    }

    Surface(
        color = BdixColors.Surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (server.status == ServerStatus.ONLINE) BdixColors.Emerald.copy(alpha = 0.45f) else BdixColors.SurfaceBorder,
                RoundedCornerShape(14.dp)
            )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
            ) {
                StatusDot(color = statusColor)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = server.name,
                        color = BdixColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = server.baseUrl,
                        color = BdixColors.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Latency / Status Pill
                Surface(
                    color = statusColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = if (server.status == ServerStatus.ONLINE && server.latencyMs != null) {
                            "${server.latencyMs} ms"
                        } else {
                            server.status.label
                        },
                        color = statusColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                IconButton(onClick = { expanded = !expanded }, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = "Details",
                        tint = BdixColors.TextSecondary
                    )
                }
            }

            // Compact Protocol & Media Counts Strip
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(color = BdixColors.SurfaceElevated, shape = RoundedCornerShape(6.dp)) {
                    Text(
                        text = server.protocol.displayName,
                        color = BdixColors.SkyBlue,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = server.ispHint,
                    color = BdixColors.TextMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (server.movieCount + server.seriesCount > 0) {
                    Text(
                        text = "${server.movieCount}M • ${server.seriesCount}S",
                        color = BdixColors.ImdbGold,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Expanded BDIX Server Details
            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    DetailRow("Resolved IP", server.resolvedIp ?: "—")
                    DetailRow("Server Engine", server.serverSoftware ?: "Not probed yet")
                    DetailRow("Banner / Title", server.serverBanner ?: "—")
                    DetailRow("Indexed Media", "${server.movieCount} Movies, ${server.seriesCount} TV Series")
                    if (server.lastSyncedAt != null && server.lastSyncedAt > 0L) {
                        val fmt = SimpleDateFormat("dd MMM, HH:mm", Locale.US)
                        DetailRow("Last Synced", fmt.format(Date(server.lastSyncedAt)))
                    }
                    if (!server.lastError.isNullOrBlank()) {
                        DetailRow("Diagnostics", server.lastError, valueColor = BdixColors.RoseError)
                    }

                    if (rootDirs.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, tint = BdixColors.ImdbGold, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Discovered Directories", color = BdixColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rootDirs.forEach { dir ->
                                Surface(
                                    color = BdixColors.SurfaceElevated,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = dir,
                                        color = BdixColors.TextPrimary,
                                        fontSize = 10.sp,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onProbe,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Probe", color = Color.White, fontSize = 12.sp)
                        }

                        Button(
                            onClick = onSync,
                            enabled = server.status == ServerStatus.ONLINE,
                            colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Sync Media", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }

                        if (server.movieCount + server.seriesCount > 0) {
                            TextButton(onClick = onBrowse) {
                                Text("Browse", color = BdixColors.ImdbGold, fontSize = 12.sp)
                            }
                        }

                        Spacer(Modifier.weight(1f))

                        if (onDelete != null) {
                            IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = BdixColors.RoseError, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    valueColor: Color = BdixColors.TextPrimary
) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        Text(text = label, color = BdixColors.TextMuted, fontSize = 12.sp)
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            color = valueColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddCustomServerDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String, ServerProtocol, String, String?, String?) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var ispHint by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var protocol by remember { mutableStateOf(ServerProtocol.UNKNOWN) }

    val selectableProtocols = listOf(
        ServerProtocol.UNKNOWN,
        ServerProtocol.H5AI_INDEX,
        ServerProtocol.HTTP_DIRECTORY,
        ServerProtocol.EMBY_JELLYFIN,
        ServerProtocol.FTP_NATIVE,
        ServerProtocol.HTML_PORTAL
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BdixColors.Surface,
        title = { Text("Add Custom BDIX Server", color = BdixColors.TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Server Name (e.g. My ISP FTP)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL / IP (http://172.16.x.x or ftp://...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = ispHint,
                    onValueChange = { ispHint = it },
                    label = { Text("ISP Name (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Protocol", color = BdixColors.TextSecondary, fontSize = 12.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    selectableProtocols.forEach { p ->
                        FilterChip(
                            selected = protocol == p,
                            onClick = { protocol = p },
                            label = { Text(p.displayName, fontSize = 11.sp) }
                        )
                    }
                }
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username (Optional for Emby / FTP)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password (Optional)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (url.isNotBlank()) {
                        onConfirm(
                            name.ifBlank { url },
                            url,
                            protocol,
                            ispHint,
                            username.ifBlank { null },
                            password.ifBlank { null }
                        )
                    }
                },
                enabled = url.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson)
            ) {
                Text("Add & Probe")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = BdixColors.TextSecondary)
            }
        }
    )
}
