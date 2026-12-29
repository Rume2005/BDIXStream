package com.bdixstream.app.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bdixstream.app.cast.CastDevice
import com.bdixstream.app.cast.CastUiState
import com.bdixstream.app.ui.theme.BdixColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastBottomSheet(
    castState: CastUiState,
    activeTitle: String? = null,
    activeStreamUrl: String? = null,
    onRefreshDevices: () -> Unit,
    onSelectAndCast: (CastDevice) -> Unit,
    onStopCast: () -> Unit,
    onOpenSystemCast: () -> Unit,
    onOpenExternalCast: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BdixColors.Surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (castState.connectedDevice != null) Icons.Default.CastConnected else Icons.Default.Cast,
                        contentDescription = null,
                        tint = if (castState.connectedDevice != null) BdixColors.Emerald else BdixColors.ImdbGold,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Cast to TV",
                        color = BdixColors.TextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                IconButton(onClick = onRefreshDevices, enabled = !castState.isDiscovering) {
                    if (castState.isDiscovering) {
                        CircularProgressIndicator(
                            color = BdixColors.ImdbGold,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = "Scan TVs", tint = BdixColors.TextSecondary)
                    }
                }
            }

            if (!castState.statusMessage.isNullOrBlank()) {
                Text(
                    text = castState.statusMessage,
                    color = BdixColors.TextSecondary,
                    fontSize = 12.sp
                )
            }

            Spacer(Modifier.height(12.dp))

            // Connected TV Control Strip
            if (castState.connectedDevice != null) {
                Surface(
                    color = BdixColors.SurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BdixColors.Emerald.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(Icons.Default.Tv, contentDescription = null, tint = BdixColors.Emerald)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = castState.connectedDevice.name,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = castState.activeCastTitle ?: "Connected on Wi-Fi",
                                color = BdixColors.TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(onClick = onStopCast, shape = RoundedCornerShape(8.dp)) {
                            Icon(Icons.Default.Stop, contentDescription = null, tint = BdixColors.RoseError, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Stop", color = BdixColors.RoseError, fontSize = 12.sp)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            // Discovered Wi-Fi Smart TVs & Chromecast Devices
            if (castState.devices.isNotEmpty()) {
                Text(
                    text = "Available Devices on Wi-Fi",
                    color = BdixColors.ImdbGold,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    castState.devices.forEach { dev ->
                        val isConnected = castState.connectedDevice?.id == dev.id
                        Surface(
                            color = BdixColors.SurfaceElevated,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    1.dp,
                                    if (isConnected) BdixColors.Emerald else BdixColors.SurfaceBorder,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable { onSelectAndCast(dev) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tv,
                                    contentDescription = null,
                                    tint = if (isConnected) BdixColors.Emerald else BdixColors.SkyBlue
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(dev.name, color = BdixColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text("${dev.type.label} • ${dev.host}", color = BdixColors.TextMuted, fontSize = 11.sp)
                                }
                                Text(
                                    text = if (isConnected) "Active" else if (!activeStreamUrl.isNullOrBlank()) "Cast" else "Connect",
                                    color = if (isConnected) BdixColors.Emerald else BdixColors.CrimsonSoft,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            // System Wireless Display + External Cast App Shortcuts
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onOpenSystemCast,
                    colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.ScreenShare, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Wireless Display", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                if (!activeStreamUrl.isNullOrBlank() && !activeTitle.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = onOpenExternalCast,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Cast App / VLC", color = Color.White, fontSize = 12.sp)
                    }
                }
            }

            Spacer(Modifier.height(22.dp))
        }
    }
}
