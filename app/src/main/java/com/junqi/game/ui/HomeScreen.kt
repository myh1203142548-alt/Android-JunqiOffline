package com.junqi.game.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.junqi.game.engine.AiDifficulty
import com.junqi.game.engine.GameMode
import com.junqi.game.engine.GamePhase
import com.junqi.game.engine.OpponentType
import com.junqi.game.ui.theme.JunqiColors
import com.junqi.game.ui.theme.JunqiTheme
import com.junqi.game.viewmodel.JunqiUiState
import com.junqi.game.viewmodel.SavedGameSummary

@Composable
fun HomeScreen(
    uiState: JunqiUiState,
    onSelectMode: (GameMode) -> Unit,
    onSelectOpponent: (OpponentType) -> Unit,
    onSelectDifficulty: (AiDifficulty) -> Unit,
    onStartNewGame: () -> Unit,
    onOpenLanLobby: () -> Unit,
    onResumeSavedGame: () -> Unit,
    onDiscardSavedGame: () -> Unit,
    onOpenRules: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val scrollState = rememberScrollState()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF141B15),
                        JunqiColors.BgDark,
                        Color(0xFF121813)
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Command Crest & Title
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(JunqiColors.RedArmy, JunqiColors.RedArmyDeep)
                            )
                        )
                        .border(2.dp, JunqiColors.BrassGold, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = JunqiColors.BrassLight,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "铁 血 军 棋",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = JunqiColors.BrassLight,
                    letterSpacing = 4.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = JunqiColors.SurfaceElevated,
                    border = BorderStroke(1.dp, JunqiColors.BorderSubtle)
                ) {
                    Text(
                        text = "纯离线单机 · 经典陆战棋 & 翻翻棋",
                        fontSize = 12.sp,
                        color = JunqiColors.TextSecondary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                    )
                }
            }

            // Resume Saved Game Banner
            if (uiState.savedGameSummary != null) {
                ResumeGameCard(
                    summary = uiState.savedGameSummary,
                    onResume = onResumeSavedGame,
                    onDiscard = onDiscardSavedGame
                )
            }

            // Game Mode Selection
            SectionHeader(title = "选择战役模式")
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ModeSelectionCard(
                    mode = GameMode.STANDARD_DARK,
                    icon = Icons.Filled.Security,
                    selected = uiState.homeMode == GameMode.STANDARD_DARK,
                    onClick = { onSelectMode(GameMode.STANDARD_DARK) }
                )
                ModeSelectionCard(
                    mode = GameMode.STANDARD_OPEN,
                    icon = Icons.Filled.Visibility,
                    selected = uiState.homeMode == GameMode.STANDARD_OPEN,
                    onClick = { onSelectMode(GameMode.STANDARD_OPEN) }
                )
                ModeSelectionCard(
                    mode = GameMode.FLIP,
                    icon = Icons.Filled.GridView,
                    selected = uiState.homeMode == GameMode.FLIP,
                    onClick = { onSelectMode(GameMode.FLIP) }
                )
            }

            // Opponent & Difficulty Selection
            SectionHeader(title = "对手与军衔难度")
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = JunqiColors.SurfaceDark,
                border = BorderStroke(1.dp, JunqiColors.BorderSubtle)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SegmentedOptionButton(
                            label = OpponentType.AI.displayName,
                            icon = Icons.Filled.SmartToy,
                            selected = uiState.homeOpponent == OpponentType.AI,
                            onClick = { onSelectOpponent(OpponentType.AI) },
                            modifier = Modifier.weight(1f)
                        )
                        SegmentedOptionButton(
                            label = OpponentType.LOCAL_2P.displayName,
                            icon = Icons.Filled.People,
                            selected = uiState.homeOpponent == OpponentType.LOCAL_2P,
                            onClick = { onSelectOpponent(OpponentType.LOCAL_2P) },
                            modifier = Modifier.weight(1f)
                        )
                        SegmentedOptionButton(
                            label = "局域网",
                            icon = Icons.Filled.Wifi,
                            selected = uiState.homeOpponent == OpponentType.LAN,
                            onClick = { onSelectOpponent(OpponentType.LAN) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    when (uiState.homeOpponent) {
                        OpponentType.AI -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AiDifficulty.entries.forEach { diff ->
                                    SegmentedOptionButton(
                                        label = diff.displayName,
                                        icon = null,
                                        selected = uiState.homeDifficulty == diff,
                                        onClick = { onSelectDifficulty(diff) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                        OpponentType.LOCAL_2P -> {
                            val passHint = if (uiState.homeMode == GameMode.STANDARD_DARK) {
                                "暗棋双人对战将在换手时自动启用防窥幕布"
                            } else {
                                "双人同机轮流执子对战，无需联网"
                            }
                            Text(
                                text = passHint,
                                fontSize = 12.sp,
                                color = JunqiColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                        OpponentType.LAN -> {
                            Text(
                                text = "同一 Wi-Fi 或手机热点下，两台手机各自持棋实时对战",
                                fontSize = 12.sp,
                                color = JunqiColors.BrassLight.copy(alpha = 0.9f),
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }
                }
            }

            // Primary CTA Button
            val isLan = uiState.homeOpponent == OpponentType.LAN
            Button(
                onClick = if (isLan) onOpenLanLobby else onStartNewGame,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = JunqiColors.BrassGold,
                    contentColor = Color(0xFF1A1405)
                )
            ) {
                Icon(
                    imageVector = if (isLan) Icons.Filled.Wifi else Icons.Filled.MilitaryTech,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isLan) "进入联机大厅" else "开始出征",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp
                )
            }

            // Bottom Utility Actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                UtilityTileButton(
                    label = "规则图鉴",
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    onClick = onOpenRules,
                    modifier = Modifier.weight(1f)
                )
                UtilityTileButton(
                    label = "战绩记录",
                    icon = Icons.Filled.BarChart,
                    onClick = onOpenStats,
                    modifier = Modifier.weight(1f)
                )
                UtilityTileButton(
                    label = "数据备份",
                    icon = Icons.Filled.Backup,
                    onClick = onOpenBackup,
                    modifier = Modifier.weight(1f)
                )
                UtilityTileButton(
                    label = "游戏设置",
                    icon = Icons.Filled.Settings,
                    onClick = onOpenSettings,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (uiState.toastMessage != null) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xEE2B382D),
                border = BorderStroke(1.dp, JunqiColors.BrassGold),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp, start = 20.dp, end = 20.dp)
            ) {
                Text(
                    text = uiState.toastMessage,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = JunqiColors.BrassLight,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(14.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(JunqiColors.BrassGold)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = JunqiColors.BrassLight,
            letterSpacing = 1.sp
        )
    }
}

@Composable
private fun ResumeGameCard(
    summary: SavedGameSummary,
    onResume: () -> Unit,
    onDiscard: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF283529)),
        border = BorderStroke(1.2.dp, JunqiColors.BrassGold.copy(alpha = 0.7f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onResume)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(JunqiColors.BrassGold.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = JunqiColors.BrassLight
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "继续上次对局",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = JunqiColors.BrassLight
                )
                val statusText = when (summary.phase) {
                    GamePhase.SETUP_RED, GamePhase.SETUP_BLUE -> "布阵阶段"
                    else -> "第 ${summary.turnCount} 步"
                }
                Text(
                    text = "${summary.mode.displayName} · ${summary.opponentType.displayName} · $statusText",
                    fontSize = 12.sp,
                    color = JunqiColors.TextSecondary
                )
            }
            IconButton(onClick = onDiscard) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "放弃存档",
                    tint = JunqiColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun ModeSelectionCard(
    mode: GameMode,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    val borderColor = if (selected) JunqiColors.BrassGold else JunqiColors.BorderSubtle
    val containerColor = if (selected) Color(0xFF28372A) else JunqiColors.SurfaceDark

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (selected) JunqiColors.BrassGold.copy(alpha = 0.2f)
                        else JunqiColors.SurfaceElevated
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) JunqiColors.BrassLight else JunqiColors.TextSecondary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = mode.displayName,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) JunqiColors.BrassLight else JunqiColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = mode.subtitle,
                    fontSize = 12.sp,
                    color = JunqiColors.TextSecondary
                )
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(JunqiColors.BrassGold)
                )
            }
        }
    }
}

@Composable
private fun SegmentedOptionButton(
    label: String,
    icon: ImageVector?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) JunqiColors.BrassGold.copy(alpha = 0.2f) else JunqiColors.SurfaceElevated,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) JunqiColors.BrassGold else JunqiColors.BorderSubtle
        ),
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) JunqiColors.BrassLight else JunqiColors.TextSecondary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) JunqiColors.BrassLight else JunqiColors.TextPrimary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun UtilityTileButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = JunqiColors.SurfaceDark,
        border = BorderStroke(1.dp, JunqiColors.BorderSubtle),
        modifier = modifier
            .height(58.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = JunqiColors.BrassGold,
                modifier = Modifier.size(19.dp)
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = JunqiColors.TextPrimary,
                maxLines = 1
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 800)
@Composable
private fun HomeScreenPreview() {
    JunqiTheme {
        HomeScreen(
            uiState = JunqiUiState(
                savedGameSummary = SavedGameSummary(
                    mode = GameMode.STANDARD_DARK,
                    opponentType = OpponentType.AI,
                    turnCount = 14,
                    phase = GamePhase.PLAYING
                )
            ),
            onSelectMode = {},
            onSelectOpponent = {},
            onSelectDifficulty = {},
            onStartNewGame = {},
            onOpenLanLobby = {},
            onResumeSavedGame = {},
            onDiscardSavedGame = {},
            onOpenRules = {},
            onOpenStats = {},
            onOpenBackup = {},
            onOpenSettings = {}
        )
    }
}
