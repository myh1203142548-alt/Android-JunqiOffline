package com.junqi.game.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.junqi.game.engine.DiscoveredLanRoom
import com.junqi.game.engine.LanProtocol
import com.junqi.game.ui.theme.JunqiColors
import com.junqi.game.viewmodel.JunqiUiState
import com.junqi.game.viewmodel.LanConnectionStatus

@Composable
fun LanLobbyDialog(
    uiState: JunqiUiState,
    onUpdatePlayerName: (String) -> Unit,
    onStartHosting: () -> Unit,
    onCancelHosting: () -> Unit,
    onRefreshScan: () -> Unit,
    onJoinRoom: (String, Int) -> Unit,
    onCopyAddress: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val session = uiState.lanSession
    var selectedTab by remember { mutableIntStateOf(0) }
    var manualIp by remember { mutableStateOf(session.gatewayIp ?: "") }
    val isHosting = session.status == LanConnectionStatus.HOSTING
    val isConnecting = session.status == LanConnectionStatus.CONNECTING

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = JunqiColors.SurfaceDark,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Wifi,
                    contentDescription = null,
                    tint = JunqiColors.BrassGold,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "局域网 / 热点联机大厅",
                    color = JunqiColors.BrassLight,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Pinned status / toast feedback strip
                val bannerText = uiState.toastMessage ?: session.statusMessage
                if (!bannerText.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = JunqiColors.BrassGold.copy(alpha = 0.2f),
                        border = BorderStroke(1.dp, JunqiColors.BrassGold.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = bannerText,
                            fontSize = 12.sp,
                            color = JunqiColors.BrassLight,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                // Player Nickname Field
                OutlinedTextField(
                    value = session.playerName,
                    onValueChange = onUpdatePlayerName,
                    label = { Text("我的指挥官昵称", fontSize = 11.sp) },
                    singleLine = true,
                    enabled = !isHosting && !isConnecting,
                    modifier = Modifier.fillMaxWidth()
                )

                // Tab Switcher: Host vs Join
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LanTabButton(
                        label = "创建房间 (房主)",
                        selected = selectedTab == 0,
                        enabled = !isConnecting,
                        onClick = { selectedTab = 0 },
                        modifier = Modifier.weight(1f)
                    )
                    LanTabButton(
                        label = "加入房间 (客机)",
                        selected = selectedTab == 1,
                        enabled = !isHosting && !isConnecting,
                        onClick = {
                            selectedTab = 1
                            onRefreshScan()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (selectedTab == 0) {
                        HostTabContent(
                            uiState = uiState,
                            isHosting = isHosting,
                            onStartHosting = onStartHosting,
                            onCancelHosting = onCancelHosting,
                            onCopyAddress = onCopyAddress
                        )
                    } else {
                        JoinTabContent(
                            rooms = session.discoveredRooms,
                            gatewayIp = session.gatewayIp,
                            isScanning = session.isScanning,
                            isConnecting = isConnecting,
                            manualIp = manualIp,
                            onManualIpChange = { manualIp = it },
                            onRefreshScan = onRefreshScan,
                            onJoinRoom = onJoinRoom
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = if (isHosting) "关闭并取消等待" else "关闭",
                    color = JunqiColors.BrassGold,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}

@Composable
private fun HostTabContent(
    uiState: JunqiUiState,
    isHosting: Boolean,
    onStartHosting: () -> Unit,
    onCancelHosting: () -> Unit,
    onCopyAddress: (String) -> Unit
) {
    val session = uiState.lanSession

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = JunqiColors.SurfaceElevated,
        border = BorderStroke(1.dp, JunqiColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "本局模式：${uiState.homeMode.displayName}",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = JunqiColors.BrassLight
            )
            Text(
                text = "撞雷规则：${uiState.settings.landmineRule.displayName} · 房主执红方先行",
                fontSize = 11.sp,
                color = JunqiColors.TextSecondary
            )
        }
    }

    if (isHosting) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = JunqiColors.SurfaceElevated,
            border = BorderStroke(1.2.dp, JunqiColors.BrassGold.copy(alpha = 0.75f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        color = JunqiColors.BrassGold,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "等待好友连接中...",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = JunqiColors.BrassLight
                    )
                }

                val primaryIp = session.localIps.firstOrNull()
                val addressText = if (primaryIp != null) {
                    "$primaryIp"
                } else {
                    "未检测到局域网 IP（请开启 Wi-Fi 或热点）"
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = JunqiColors.BgDark,
                    border = BorderStroke(1.dp, JunqiColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "房主本机 IP 地址",
                                fontSize = 10.sp,
                                color = JunqiColors.TextSecondary
                            )
                            Text(
                                text = addressText,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = JunqiColors.BrassLight
                            )
                            Text(
                                text = "端口：${session.tcpPort}",
                                fontSize = 10.sp,
                                color = JunqiColors.TextSecondary
                            )
                        }
                        if (primaryIp != null) {
                            OutlinedButton(
                                onClick = { onCopyAddress(primaryIp) },
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, JunqiColors.BrassGold.copy(alpha = 0.7f))
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = null,
                                    tint = JunqiColors.BrassLight,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("复制", fontSize = 12.sp, color = JunqiColors.BrassLight)
                            }
                        }
                    }
                }

                if (session.localIps.size > 1) {
                    Text(
                        text = "备选地址：${session.localIps.drop(1).joinToString(" / ")}",
                        fontSize = 10.sp,
                        color = JunqiColors.TextSecondary
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onCancelHosting,
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, JunqiColors.CrimsonTarget.copy(alpha = 0.7f))
        ) {
            Text("停止等待", fontSize = 13.sp, color = JunqiColors.CrimsonTarget, fontWeight = FontWeight.SemiBold)
        }
    } else {
        Button(
            onClick = onStartHosting,
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = JunqiColors.BrassGold,
                contentColor = Color(0xFF1A1405)
            )
        ) {
            Icon(imageVector = Icons.Filled.Router, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("开启房间（等待好友加入）", fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }

    Text(
        text = "联机指引：\n1. 两台手机连接同一个 Wi-Fi，或由任意一台手机开启「个人热点」让另一台连接。\n2. 好友在「加入房间」中可直接点击发现的房间，或手动输入上方 IP 地址直连。",
        fontSize = 11.sp,
        color = JunqiColors.TextSecondary,
        lineHeight = 16.sp
    )
}

@Composable
private fun JoinTabContent(
    rooms: List<DiscoveredLanRoom>,
    gatewayIp: String?,
    isScanning: Boolean,
    isConnecting: Boolean,
    manualIp: String,
    onManualIpChange: (String) -> Unit,
    onRefreshScan: () -> Unit,
    onJoinRoom: (String, Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = if (isScanning) "附近房间（自动搜索中...）" else "附近房间",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = JunqiColors.BrassGold
        )
        TextButton(onClick = onRefreshScan) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = null,
                tint = JunqiColors.BrassLight,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text("刷新", fontSize = 12.sp, color = JunqiColors.BrassLight)
        }
    }

    if (rooms.isEmpty()) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = JunqiColors.SurfaceElevated,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "暂未发现附近房间\n请确认房主已点击「开启房间」，或直接在下方输入房主 IP 连接",
                fontSize = 11.sp,
                color = JunqiColors.TextSecondary,
                lineHeight = 16.sp,
                modifier = Modifier.padding(12.dp)
            )
        }
    } else {
        rooms.forEach { room ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = JunqiColors.SurfaceElevated,
                border = BorderStroke(1.dp, JunqiColors.BrassGold.copy(alpha = 0.65f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !isConnecting) {
                        onJoinRoom(room.hostIp, room.tcpPort)
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${room.hostName} 的房间",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = JunqiColors.BrassLight
                        )
                        Text(
                            text = "${room.mode.displayName} · ${room.hostIp}:${room.tcpPort}",
                            fontSize = 11.sp,
                            color = JunqiColors.TextSecondary
                        )
                    }
                    Text(
                        text = "加入",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = JunqiColors.EmeraldTarget
                    )
                }
            }
        }
    }

    HorizontalDivider(color = JunqiColors.BorderSubtle)

    Text(
        text = "手动输入房主 IP 直连",
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        color = JunqiColors.BrassGold
    )

    if (!gatewayIp.isNullOrBlank()) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = JunqiColors.BrassGold.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, JunqiColors.BrassGold.copy(alpha = 0.6f)),
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { onManualIpChange(gatewayIp) }
        ) {
            Text(
                text = "热点房主参考IP：$gatewayIp（点击填入）",
                fontSize = 11.sp,
                color = JunqiColors.BrassLight,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
    }

    OutlinedTextField(
        value = manualIp,
        onValueChange = onManualIpChange,
        label = { Text("房主 IP（如 192.168.43.1）", fontSize = 11.sp) },
        singleLine = true,
        enabled = !isConnecting,
        modifier = Modifier.fillMaxWidth()
    )

    Button(
        onClick = { onJoinRoom(manualIp, LanProtocol.TCP_PORT) },
        enabled = !isConnecting && manualIp.isNotBlank(),
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = JunqiColors.BrassGold,
            contentColor = Color(0xFF1A1405)
        )
    ) {
        if (isConnecting) {
            CircularProgressIndicator(
                color = Color(0xFF1A1405),
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("连接中...", fontSize = 14.sp, fontWeight = FontWeight.Bold)
        } else {
            Text("连接加入", fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun LanTabButton(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) JunqiColors.BrassGold.copy(alpha = 0.22f) else JunqiColors.SurfaceElevated,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) JunqiColors.BrassGold else JunqiColors.BorderSubtle
        ),
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) JunqiColors.BrassLight else JunqiColors.TextSecondary,
                maxLines = 1
            )
        }
    }
}
