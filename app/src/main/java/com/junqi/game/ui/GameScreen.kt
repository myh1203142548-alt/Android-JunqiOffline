package com.junqi.game.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.junqi.game.engine.Army
import com.junqi.game.engine.GameMode
import com.junqi.game.engine.GamePhase
import com.junqi.game.engine.GameState
import com.junqi.game.engine.OpponentType
import com.junqi.game.engine.PieceType
import com.junqi.game.engine.PresetFormation
import com.junqi.game.ui.theme.JunqiColors
import com.junqi.game.viewmodel.JunqiUiState
import com.junqi.game.viewmodel.LanRole
import com.junqi.game.viewmodel.LanSessionState

@Composable
fun GameScreen(
    uiState: JunqiUiState,
    onBackHome: () -> Unit,
    onCellTapped: (com.junqi.game.engine.BoardPos) -> Unit,
    onApplyPreset: (PresetFormation) -> Unit,
    onRandomizeSetup: () -> Unit,
    onOpenSaveSetup: () -> Unit,
    onConfirmSetup: () -> Unit,
    onConfirmPassDevice: () -> Unit,
    onToggleSound: () -> Unit,
    onOpenRules: () -> Unit,
    onOpenGraveyard: (Boolean) -> Unit,
    onRequestSurrender: (Boolean) -> Unit,
    onConfirmSurrender: () -> Unit,
    onRestart: () -> Unit,
    onRequestLanRematch: () -> Unit = {},
    onDismissLanDisconnect: () -> Unit = {}
) {
    val state = uiState.gameState ?: return
    val isLan = state.opponentType == OpponentType.LAN
    val localLanArmy = when {
        !isLan -> null
        state.phase == GamePhase.SETUP_RED -> Army.RED
        state.phase == GamePhase.SETUP_BLUE -> Army.BLUE
        uiState.lanSession.role == LanRole.GUEST -> state.humanArmy.opponent()
        else -> state.humanArmy
    }
    val flipPerspective = isLan && state.mode != GameMode.FLIP && localLanArmy == Army.BLUE
    var hideResultToInspect by remember(state.phase, state.turnCount) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(JunqiColors.BgDark)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. Top Tactical Command Bar
            TopCommandBar(
                state = state,
                isAiThinking = uiState.isAiThinking,
                localLanArmy = localLanArmy,
                lanSession = uiState.lanSession,
                soundEnabled = uiState.settings.soundEnabled,
                onBackHome = onBackHome,
                onToggleSound = onToggleSound,
                onOpenRules = onOpenRules
            )

            // 2. Single-line Battle Dispatch / Toast Strip
            DispatchStrip(
                toastMessage = uiState.toastMessage,
                latestLog = state.battleLog.lastOrNull()?.summary
            )

            // 3. Center Interactive Board
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                JunqiBoardCanvas(
                    state = state,
                    selectedPos = uiState.selectedPos,
                    legalDestinations = uiState.legalDestinations,
                    animatingMove = uiState.animatingMove,
                    clashEffect = uiState.clashEffect,
                    onCellTapped = onCellTapped,
                    flipBoardPerspective = flipPerspective,
                    viewerArmyOverride = localLanArmy
                )
            }

            // 4. Bottom Action Controls
            if (state.phase == GamePhase.SETUP_RED || state.phase == GamePhase.SETUP_BLUE) {
                SetupBar(
                    phase = state.phase,
                    opponentType = state.opponentType,
                    isWaitingForPeer = isLan && uiState.lanSession.localSetupReady,
                    peerReady = isLan && uiState.lanSession.peerSetupReady,
                    onApplyPreset = onApplyPreset,
                    onRandomize = onRandomizeSetup,
                    onOpenSaveLoad = onOpenSaveSetup,
                    onConfirmSetup = onConfirmSetup
                )
            } else {
                PlayingBottomBar(
                    state = state,
                    isInspectingFinishedBoard = state.phase == GamePhase.GAME_OVER && hideResultToInspect,
                    onOpenGraveyard = { onOpenGraveyard(true) },
                    onSurrender = { onRequestSurrender(true) },
                    onRestart = if (isLan) onRequestLanRematch else onRestart,
                    onShowResultModal = { hideResultToInspect = false }
                )
            }
        }

        // Pass-and-Play Privacy Curtain for Local 2P Dark Mode
        if (state.awaitingPassDevice) {
            PassDeviceOverlay(
                nextArmy = state.currentTurn,
                isSetup = state.phase != GamePhase.PLAYING,
                onConfirm = onConfirmPassDevice
            )
        }

        // Game Over Result Modal
        if (state.phase == GamePhase.GAME_OVER && !hideResultToInspect) {
            GameOverOverlay(
                state = state,
                localLanArmy = localLanArmy,
                lanSession = uiState.lanSession,
                onInspectBoard = { hideResultToInspect = true },
                onRestart = if (isLan) onRequestLanRematch else onRestart,
                onBackHome = onBackHome
            )
        }

        // LAN Disconnect Notice Dialog
        if (isLan && uiState.lanSession.disconnectNotice != null) {
            AlertDialog(
                onDismissRequest = onDismissLanDisconnect,
                containerColor = JunqiColors.SurfaceDark,
                title = { Text("联机已断开", color = JunqiColors.BrassLight, fontWeight = FontWeight.Bold) },
                text = { Text(uiState.lanSession.disconnectNotice, color = JunqiColors.TextPrimary) },
                confirmButton = {
                    Button(
                        onClick = onDismissLanDisconnect,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = JunqiColors.BrassGold,
                            contentColor = Color(0xFF1A1405)
                        )
                    ) {
                        Text("返回主页", fontWeight = FontWeight.Bold)
                    }
                }
            )
        }

        // Surrender Confirmation
        if (uiState.showSurrenderConfirm) {
            AlertDialog(
                onDismissRequest = { onRequestSurrender(false) },
                containerColor = JunqiColors.SurfaceDark,
                title = { Text("确认投降", color = JunqiColors.BrassLight, fontWeight = FontWeight.Bold) },
                text = { Text("确定要放弃当前战局并向对方认输吗？", color = JunqiColors.TextPrimary) },
                confirmButton = {
                    Button(
                        onClick = onConfirmSurrender,
                        colors = ButtonDefaults.buttonColors(containerColor = JunqiColors.RedArmy)
                    ) {
                        Text("确认认输", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { onRequestSurrender(false) }) {
                        Text("继续战斗", color = JunqiColors.BrassGold)
                    }
                }
            )
        }

        // Graveyard & Battle Log Modal
        if (uiState.showGraveyardSheet) {
            BattleDispatchDialog(
                state = state,
                viewerArmyOverride = localLanArmy,
                onDismiss = { onOpenGraveyard(false) }
            )
        }
    }
}

@Composable
private fun TopCommandBar(
    state: GameState,
    isAiThinking: Boolean,
    localLanArmy: Army?,
    lanSession: LanSessionState,
    soundEnabled: Boolean,
    onBackHome: () -> Unit,
    onToggleSound: () -> Unit,
    onOpenRules: () -> Unit
) {
    val isLan = state.opponentType == OpponentType.LAN
    val turnDotColor by animateColorAsState(
        targetValue = when {
            state.phase == GamePhase.GAME_OVER -> JunqiColors.BrassGold
            !state.flipArmiesAssigned -> JunqiColors.AmberHighlight
            state.currentTurn == Army.RED -> JunqiColors.RedArmy
            else -> JunqiColors.BlueArmy
        },
        label = "turnDot"
    )

    val turnText = when (state.phase) {
        GamePhase.SETUP_RED -> if (isLan && lanSession.localSetupReady) "等待对方" else "红方布阵"
        GamePhase.SETUP_BLUE -> if (isLan && lanSession.localSetupReady) "等待对方" else "蓝方布阵"
        GamePhase.GAME_OVER -> "战局结束"
        GamePhase.PLAYING -> when {
            !state.flipArmiesAssigned -> if (isLan && lanSession.role == LanRole.GUEST) "等房主翻子" else "翻子定阵"
            isAiThinking -> "${state.currentTurn.displayName}思考中..."
            isLan && localLanArmy != null -> if (state.currentTurn == localLanArmy) "我方(${localLanArmy.displayName})" else "等待对方"
            state.opponentType == OpponentType.AI && state.currentTurn == state.humanArmy -> "我方(${state.humanArmy.displayName})"
            else -> "${state.currentTurn.displayName}回合"
        }
    }

    Surface(
        color = JunqiColors.SurfaceDark,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBackHome, modifier = Modifier.size(38.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回主页",
                    tint = JunqiColors.TextPrimary
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = state.mode.displayName,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = JunqiColors.BrassLight
                    )
                    if (state.opponentType == OpponentType.AI) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = state.aiDifficulty.displayName,
                            fontSize = 11.sp,
                            color = JunqiColors.TextSecondary
                        )
                    } else if (isLan) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "联机",
                            fontSize = 11.sp,
                            color = JunqiColors.EmeraldTarget
                        )
                    }
                }
            }

            // Active turn indicator pill
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = JunqiColors.SurfaceElevated,
                border = BorderStroke(1.dp, turnDotColor.copy(alpha = 0.7f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(turnDotColor)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = turnText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = JunqiColors.TextPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "第${state.turnCount}步",
                fontSize = 11.sp,
                color = JunqiColors.TextSecondary,
                maxLines = 1,
                softWrap = false
            )

            IconButton(onClick = onToggleSound, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = if (soundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                    contentDescription = "音效开关",
                    tint = if (soundEnabled) JunqiColors.BrassGold else JunqiColors.TextSecondary,
                    modifier = Modifier.size(19.dp)
                )
            }

            IconButton(onClick = onOpenRules, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                    contentDescription = "规则",
                    tint = JunqiColors.TextSecondary,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

@Composable
private fun DispatchStrip(toastMessage: String?, latestLog: String?) {
    val isToast = toastMessage != null
    val text = toastMessage ?: latestLog ?: "准备就绪"
    Surface(
        color = if (isToast) JunqiColors.BrassGold.copy(alpha = 0.22f) else Color(0xFF1B231C),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = if (isToast) FontWeight.SemiBold else FontWeight.Normal,
            color = if (isToast) JunqiColors.BrassLight else JunqiColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun PlayingBottomBar(
    state: GameState,
    isInspectingFinishedBoard: Boolean,
    onOpenGraveyard: () -> Unit,
    onSurrender: () -> Unit,
    onRestart: () -> Unit,
    onShowResultModal: () -> Unit
) {
    val redCount = state.board.values.count { it.army == Army.RED }
    val blueCount = state.board.values.count { it.army == Army.BLUE }
    val unflippedCount = if (state.mode == GameMode.FLIP) state.board.values.count { !it.isFaceUp } else 0

    Surface(
        color = JunqiColors.SurfaceDark,
        border = BorderStroke(1.dp, JunqiColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ArmyCountPill("红 $redCount", JunqiColors.RedArmy)
                ArmyCountPill("蓝 $blueCount", JunqiColors.BlueArmy)
                if (unflippedCount > 0) {
                    ArmyCountPill("暗 $unflippedCount", JunqiColors.HiddenTile)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallBarButton("战况", Icons.AutoMirrored.Filled.ListAlt, onClick = onOpenGraveyard)
                if (state.phase == GamePhase.PLAYING) {
                    SmallBarButton("认输", Icons.Filled.Flag, onClick = onSurrender)
                } else if (isInspectingFinishedBoard) {
                    SmallBarButton("战报", Icons.Filled.EmojiEvents, highlight = true, onClick = onShowResultModal)
                }
                if (state.opponentType != OpponentType.LAN || state.phase == GamePhase.GAME_OVER) {
                    SmallBarButton(
                        label = if (state.opponentType == OpponentType.LAN) "再战" else "重开",
                        icon = Icons.Filled.Refresh,
                        onClick = onRestart
                    )
                }
            }
        }
    }
}

@Composable
private fun ArmyCountPill(label: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.25f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.7f))
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = JunqiColors.TextPrimary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun SmallBarButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    highlight: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (highlight) JunqiColors.BrassGold.copy(alpha = 0.22f) else JunqiColors.SurfaceElevated,
        border = BorderStroke(1.dp, if (highlight) JunqiColors.BrassGold else JunqiColors.BorderSubtle),
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlight) JunqiColors.BrassLight else JunqiColors.BrassGold,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (highlight) JunqiColors.BrassLight else JunqiColors.TextPrimary
            )
        }
    }
}

@Composable
private fun PassDeviceOverlay(
    nextArmy: Army,
    isSetup: Boolean,
    onConfirm: () -> Unit
) {
    val armyColor = if (nextArmy == Army.RED) JunqiColors.RedArmy else JunqiColors.BlueArmy
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFA121813))
            .clickable(enabled = false) {},
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = JunqiColors.SurfaceDark),
            border = BorderStroke(1.5.dp, JunqiColors.BrassGold),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(armyColor.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = null,
                        tint = JunqiColors.BrassLight,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Text(
                    text = "防窥换手幕布",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = JunqiColors.BrassLight
                )
                Text(
                    text = if (isSetup) {
                        "请将设备交予【${nextArmy.displayName}】指挥官进行布阵"
                    } else {
                        "请将设备交予【${nextArmy.displayName}】指挥官接手指挥"
                    },
                    fontSize = 14.sp,
                    color = JunqiColors.TextPrimary,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = onConfirm,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JunqiColors.BrassGold,
                        contentColor = Color(0xFF1A1405)
                    )
                ) {
                    Text(
                        text = "我是${nextArmy.displayName}，显示棋盘",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun GameOverOverlay(
    state: GameState,
    localLanArmy: Army?,
    lanSession: LanSessionState,
    onInspectBoard: () -> Unit,
    onRestart: () -> Unit,
    onBackHome: () -> Unit
) {
    val isLan = state.opponentType == OpponentType.LAN
    val isDraw = state.winner == null
    val isPlayerWin = when {
        state.opponentType == OpponentType.AI -> state.winner == state.humanArmy
        isLan && localLanArmy != null -> state.winner == localLanArmy
        else -> state.winner != null
    }
    val title = when {
        isDraw -> "平局握手言和"
        state.opponentType == OpponentType.AI || isLan -> if (isPlayerWin) "战役大捷！" else "遗憾落败"
        else -> "${state.winner!!.displayName}获胜！"
    }
    val accent = when {
        isDraw -> JunqiColors.BrassGold
        isPlayerWin -> JunqiColors.BrassLight
        else -> JunqiColors.CrimsonTarget
    }
    val rematchText = when {
        !isLan -> "再来一局"
        lanSession.localRequestedRematch -> "已邀请，等待对方..."
        lanSession.peerRequestedRematch -> "接受对方再来一局"
        else -> "邀请再来一局"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xA6000000))
            .clickable(enabled = false) {},
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = JunqiColors.SurfaceDark),
            border = BorderStroke(1.5.dp, accent),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = if (isPlayerWin || isDraw) Icons.Filled.EmojiEvents else Icons.Filled.Shield,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(48.dp)
                )
                Text(
                    text = title,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = accent
                )
                Text(
                    text = state.gameOverReason ?: "对局结束",
                    fontSize = 14.sp,
                    color = JunqiColors.TextPrimary,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "总回合数：${state.turnCount} 步 · ${state.mode.displayName}",
                    fontSize = 12.sp,
                    color = JunqiColors.TextSecondary
                )

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = onRestart,
                    enabled = !isLan || !lanSession.localRequestedRematch,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JunqiColors.BrassGold,
                        contentColor = Color(0xFF1A1405)
                    )
                ) {
                    Text(rematchText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onInspectBoard,
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, JunqiColors.BorderSubtle)
                    ) {
                        Text("查看终盘", fontSize = 13.sp, color = JunqiColors.TextPrimary)
                    }
                    OutlinedButton(
                        onClick = onBackHome,
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, JunqiColors.BorderSubtle)
                    ) {
                        Text("返回主页", fontSize = 13.sp, color = JunqiColors.TextPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun BattleDispatchDialog(
    state: GameState,
    viewerArmyOverride: Army?,
    onDismiss: () -> Unit
) {
    val viewerArmy = viewerArmyOverride ?: if (state.opponentType == OpponentType.LOCAL_2P && state.mode == GameMode.STANDARD_DARK) {
        state.currentTurn
    } else {
        state.humanArmy
    }
    val hideEnemyDetails = state.mode == GameMode.STANDARD_DARK && state.phase == GamePhase.PLAYING

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = JunqiColors.SurfaceDark,
        title = {
            Text("战况与兵力统计", color = JunqiColors.BrassLight, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ArmyTroopSummary(
                    army = Army.RED,
                    state = state,
                    hideDetails = hideEnemyDetails && viewerArmy != Army.RED
                )
                ArmyTroopSummary(
                    army = Army.BLUE,
                    state = state,
                    hideDetails = hideEnemyDetails && viewerArmy != Army.BLUE
                )
                HorizontalDivider(color = JunqiColors.BorderSubtle)
                Text(
                    text = "近期战报",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = JunqiColors.BrassGold
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(state.battleLog.asReversed()) { entry ->
                        val tagColor = if (entry.army == Army.RED) JunqiColors.RedArmy else JunqiColors.BlueArmy
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(tagColor)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (entry.turnNumber > 0) "第${entry.turnNumber}步 · ${entry.summary}" else entry.summary,
                                fontSize = 12.sp,
                                color = JunqiColors.TextPrimary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭", color = JunqiColors.BrassGold, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun ArmyTroopSummary(
    army: Army,
    state: GameState,
    hideDetails: Boolean
) {
    val alive = state.board.values.filter { it.army == army }
    val marshalAlive = if (army == Army.RED) state.redMarshalAlive else state.blueMarshalAlive
    val titleColor = if (army == Army.RED) Color(0xFFF87171) else Color(0xFF60A5FA)

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = JunqiColors.SurfaceElevated,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${army.displayName}剩余兵力：${alive.size} 枚",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = titleColor
                )
                Text(
                    text = if (marshalAlive) "司令健在" else "司令已阵亡",
                    fontSize = 11.sp,
                    color = if (marshalAlive) JunqiColors.TextSecondary else JunqiColors.BrassLight
                )
            }

            if (hideDetails) {
                Text(
                    text = "暗棋模式下敌方具体军衔保密",
                    fontSize = 11.sp,
                    color = JunqiColors.TextSecondary
                )
            } else {
                val grouped = alive.groupingBy { it.type }.eachCount()
                val summary = PieceType.entries
                    .filter { (grouped[it] ?: 0) > 0 }
                    .joinToString("  ") { "${it.displayName}×${grouped[it]}" }
                Text(
                    text = summary.ifEmpty { "无" },
                    fontSize = 11.sp,
                    color = JunqiColors.TextPrimary
                )
            }
        }
    }
}
