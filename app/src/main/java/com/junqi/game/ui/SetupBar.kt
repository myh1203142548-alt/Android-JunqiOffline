package com.junqi.game.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.junqi.game.engine.GamePhase
import com.junqi.game.engine.OpponentType
import com.junqi.game.engine.PresetFormation
import com.junqi.game.ui.theme.JunqiColors

@Composable
fun SetupBar(
    phase: GamePhase,
    opponentType: OpponentType,
    isWaitingForPeer: Boolean = false,
    peerReady: Boolean = false,
    onApplyPreset: (PresetFormation) -> Unit,
    onRandomize: () -> Unit,
    onOpenSaveLoad: () -> Unit,
    onConfirmSetup: () -> Unit
) {
    val armyLabel = if (phase == GamePhase.SETUP_RED) "红方" else "蓝方"
    val confirmText = when {
        opponentType == OpponentType.LAN && peerReady -> "对方已就绪 · 开始战斗"
        opponentType == OpponentType.LAN -> "阵型就绪 · 等待开战"
        phase == GamePhase.SETUP_RED && opponentType == OpponentType.LOCAL_2P -> "红方布阵完成 · 交由蓝方"
        else -> "布阵完成 · 开始战斗"
    }

    Surface(
        color = JunqiColors.SurfaceDark,
        border = BorderStroke(1.dp, JunqiColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isWaitingForPeer) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = JunqiColors.SurfaceElevated,
                    border = BorderStroke(1.dp, JunqiColors.BrassGold.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            color = JunqiColors.BrassGold,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "我方阵型已锁定，正在等待对方完成布阵...",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = JunqiColors.BrassLight
                        )
                    }
                }
            } else {
                Text(
                    text = "【${armyLabel}布阵】点击两子互换 · 旗在大本营 · 雷在后两排 · 弹不在前排",
                    fontSize = 11.sp,
                    color = JunqiColors.TextSecondary,
                    maxLines = 1
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SetupActionChip(
                        label = "随机布阵",
                        icon = Icons.Filled.Shuffle,
                        highlight = true,
                        onClick = onRandomize
                    )
                    SetupActionChip(
                        label = "存/读阵型",
                        icon = Icons.Filled.BookmarkBorder,
                        highlight = false,
                        onClick = onOpenSaveLoad
                    )
                    PresetFormation.entries.forEach { preset ->
                        SetupActionChip(
                            label = preset.displayName,
                            icon = null,
                            highlight = false,
                            onClick = { onApplyPreset(preset) }
                        )
                    }
                }

                Button(
                    onClick = onConfirmSetup,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JunqiColors.BrassGold,
                        contentColor = Color(0xFF1A1405)
                    )
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = confirmText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupActionChip(
    label: String,
    icon: ImageVector?,
    highlight: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (highlight) JunqiColors.BrassGold.copy(alpha = 0.16f) else JunqiColors.SurfaceElevated,
        border = BorderStroke(
            1.dp,
            if (highlight) JunqiColors.BrassGold.copy(alpha = 0.65f) else JunqiColors.BorderSubtle
        ),
        modifier = Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .background(Color.Transparent)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (highlight) JunqiColors.BrassLight else JunqiColors.TextSecondary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (highlight) JunqiColors.BrassLight else JunqiColors.TextPrimary
            )
        }
    }
}
