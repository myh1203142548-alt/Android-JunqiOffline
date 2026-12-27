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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.junqi.game.data.LocalStorage
import com.junqi.game.engine.GameMode
import com.junqi.game.engine.GameSettings
import com.junqi.game.engine.LandmineRule
import com.junqi.game.engine.MatchRecord
import com.junqi.game.engine.OpponentType
import com.junqi.game.engine.PlayerStats
import com.junqi.game.engine.SavedSetup
import com.junqi.game.ui.theme.JunqiColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RulesDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = JunqiColors.SurfaceDark,
        title = {
            Text("铁血军棋规则图鉴", color = JunqiColors.BrassLight, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(400.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RuleSection(
                    title = "一、官阶大小",
                    body = "司令(9) > 军长(8) > 师长(7) > 旅长(6) > 团长(5) > 营长(4) > 连长(3) > 排长(2) > 工兵(1)。\n同阶相遇双方同归于尽。"
                )
                RuleSection(
                    title = "二、特殊棋子",
                    body = "• 炸弹：与任意移动或防守棋子（军旗除外）相遇皆同归于尽。\n" +
                        "• 地雷：仅可放在最后两排，不可移动；工兵可排雷（吃掉地雷），其他棋子撞雷依设置规则阵亡或同归于尽。\n" +
                        "• 军旗：须置入大本营，不可移动；军旗被敌方吃掉即告负。若己方司令阵亡，己方军旗位置将自动向敌方亮明！"
                )
                RuleSection(
                    title = "三、棋盘地形",
                    body = "• 公路线：普通连线每次只能移动1格。\n" +
                        "• 铁路线：黑自相间铁轨上无棋子阻挡时，非工兵可沿直线走任意格；工兵可在无阻挡铁路线上自由转弯。\n" +
                        "• 行营：棋子进入行营后受保护，任何棋子都不可攻击行营内的棋子。\n" +
                        "• 大本营：经典模式下进入大本营的棋子不可再移出。\n" +
                        "• 山界：前线左右两处山界阻隔，无法直接翻越。"
                )
                RuleSection(
                    title = "四、布阵约束与翻翻棋",
                    body = "• 经典暗棋/明棋布阵：军旗必须在大本营；地雷只能在后两排；炸弹不能在第一排；行营内不可布子。\n" +
                        "• 趣味翻棋：50枚棋子随机暗置在非行营格，先翻开一枚确定双方阵营；大本营棋子可移出；需清除敌方全部3枚地雷后方可扛取敌方军旗。"
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("明白", color = JunqiColors.BrassGold, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun RuleSection(title: String, body: String) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = JunqiColors.SurfaceElevated,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = JunqiColors.BrassGold)
            Text(body, fontSize = 12.sp, color = JunqiColors.TextPrimary, lineHeight = 18.sp)
        }
    }
}

@Composable
fun SettingsDialog(
    settings: GameSettings,
    onToggleSound: () -> Unit,
    onToggleHaptic: () -> Unit,
    onSelectLandmineRule: (LandmineRule) -> Unit,
    onOpenBackup: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = JunqiColors.SurfaceDark,
        title = {
            Text("游戏设置", color = JunqiColors.BrassLight, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SettingSwitchRow(
                    title = "战斗音效",
                    subtitle = "离线合成选子、行军、交战音效",
                    checked = settings.soundEnabled,
                    onCheckedChange = { onToggleSound() }
                )
                SettingSwitchRow(
                    title = "触感震动",
                    subtitle = "交战、排雷或提示时轻震反馈",
                    checked = settings.hapticEnabled,
                    onCheckedChange = { onToggleHaptic() }
                )
                HorizontalDivider(color = JunqiColors.BorderSubtle)
                Text(
                    text = "撞雷规则",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = JunqiColors.BrassGold
                )
                LandmineRule.entries.forEach { rule ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectLandmineRule(rule) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = settings.landmineRule == rule,
                            onClick = { onSelectLandmineRule(rule) },
                            colors = RadioButtonDefaults.colors(selectedColor = JunqiColors.BrassGold)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text(rule.displayName, fontSize = 13.sp, color = JunqiColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                            Text(rule.description, fontSize = 11.sp, color = JunqiColors.TextSecondary)
                        }
                    }
                }
                HorizontalDivider(color = JunqiColors.BorderSubtle)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = JunqiColors.SurfaceElevated,
                    border = BorderStroke(1.dp, JunqiColors.BrassGold.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            onDismiss()
                            onOpenBackup()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "对战数据备份与迁移",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = JunqiColors.BrassLight
                            )
                            Text(
                                text = "导出/导入备份文件或迁移口令，换机重装不丢失",
                                fontSize = 11.sp,
                                color = JunqiColors.TextSecondary
                            )
                        }
                        Icon(
                            imageVector = Icons.Filled.Backup,
                            contentDescription = null,
                            tint = JunqiColors.BrassGold,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("完成", color = JunqiColors.BrassGold, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = JunqiColors.TextPrimary)
            Text(subtitle, fontSize = 11.sp, color = JunqiColors.TextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF1A1405),
                checkedTrackColor = JunqiColors.BrassGold
            )
        )
    }
}

@Composable
fun StatsDialog(
    stats: PlayerStats,
    matchHistory: List<MatchRecord>,
    onOpenBackup: () -> Unit,
    onResetStats: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val winRate = if (stats.totalGames > 0) {
        (stats.wins * 100f / stats.totalGames).toInt()
    } else {
        0
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = JunqiColors.SurfaceDark,
        title = {
            Text("战绩与对战记录", color = JunqiColors.BrassLight, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Segmented Tab Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatsTabButton(
                        label = "战绩总览",
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        modifier = Modifier.weight(1f)
                    )
                    StatsTabButton(
                        label = "对战记录 (${matchHistory.size})",
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        modifier = Modifier.weight(1f)
                    )
                }

                if (selectedTab == 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatBox("总对局", "${stats.totalGames}", Modifier.weight(1f))
                        StatBox("胜率", "$winRate%", Modifier.weight(1f))
                        StatBox("最高连胜", "${stats.bestStreak}", Modifier.weight(1f))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatBox("胜利", "${stats.wins}", Modifier.weight(1f))
                        StatBox("战败", "${stats.losses}", Modifier.weight(1f))
                        StatBox("和棋", "${stats.draws}", Modifier.weight(1f))
                    }

                    // Per-mode AI Breakdown
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = JunqiColors.SurfaceElevated,
                        border = BorderStroke(1.dp, JunqiColors.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "各模式人机表现",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = JunqiColors.BrassGold
                            )
                            GameMode.entries.forEach { mode ->
                                val modeRecords = matchHistory.filter {
                                    it.opponentType == OpponentType.AI && it.mode == mode
                                }
                                val wins = modeRecords.count { it.winner == it.playerArmy }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(mode.displayName, fontSize = 12.sp, color = JunqiColors.TextPrimary)
                                    Text(
                                        text = if (modeRecords.isEmpty()) "暂无记录" else "$wins 胜 / ${modeRecords.size} 局",
                                        fontSize = 12.sp,
                                        color = JunqiColors.TextSecondary
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = "当前连胜：${stats.currentStreak} 局（统计仅计入人机对战）",
                        fontSize = 11.sp,
                        color = JunqiColors.TextSecondary
                    )

                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenBackup()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, JunqiColors.BrassGold.copy(alpha = 0.75f))
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Backup,
                            contentDescription = null,
                            tint = JunqiColors.BrassLight,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "备份 / 迁移对战数据",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = JunqiColors.BrassLight
                        )
                    }
                } else {
                    if (matchHistory.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = JunqiColors.SurfaceElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "暂无对战记录",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = JunqiColors.TextSecondary
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "完成对局后将自动保存并同步备份",
                                    fontSize = 12.sp,
                                    color = JunqiColors.TextSecondary
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(280.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(matchHistory, key = { it.id }) { record ->
                                MatchRecordCard(record = record)
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { showClearConfirm = true }) {
                Text("清空战绩", color = JunqiColors.CrimsonTarget)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭", color = JunqiColors.BrassGold, fontWeight = FontWeight.Bold)
            }
        }
    )

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = JunqiColors.SurfaceDark,
            title = {
                Text("确认清空", color = JunqiColors.BrassLight, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    text = "确定清空本地所有战绩统计与历史对战记录吗？建议先前往「数据备份」导出存档。",
                    color = JunqiColors.TextPrimary,
                    fontSize = 13.sp
                )
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("取消", color = JunqiColors.BrassGold)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        onResetStats()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = JunqiColors.RedArmy)
                ) {
                    Text("确认清空", color = Color.White)
                }
            }
        )
    }
}

@Composable
private fun StatsTabButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) JunqiColors.BrassGold.copy(alpha = 0.22f) else JunqiColors.SurfaceElevated,
        border = BorderStroke(1.dp, if (selected) JunqiColors.BrassGold else JunqiColors.BorderSubtle),
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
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

@Composable
private fun MatchRecordCard(record: MatchRecord) {
    val isDraw = record.winner == null
    val isAi = record.opponentType == OpponentType.AI
    val isLan = record.opponentType == OpponentType.LAN
    val isRelativeResult = isAi || isLan
    val isPlayerWin = isRelativeResult && record.winner == record.playerArmy
    val resultLabel = when {
        isDraw -> "和棋"
        isRelativeResult -> if (isPlayerWin) "胜利" else "战败"
        else -> "${record.winner!!.displayName}胜"
    }
    val badgeColor = when {
        isDraw -> JunqiColors.BrassGold
        isRelativeResult -> if (isPlayerWin) JunqiColors.EmeraldTarget else JunqiColors.CrimsonTarget
        else -> if (record.winner == com.junqi.game.engine.Army.RED) JunqiColors.RedArmy else JunqiColors.BlueArmy
    }
    val dateText = remember(record.finishedAtMillis) {
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(record.finishedAtMillis))
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = JunqiColors.SurfaceElevated,
        border = BorderStroke(1.dp, JunqiColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeColor.copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.7f))
                    ) {
                        Text(
                            text = resultLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    val opponentTag = when (record.opponentType) {
                        OpponentType.AI -> record.aiDifficulty.displayName
                        OpponentType.LOCAL_2P -> "双人"
                        OpponentType.LAN -> "联机"
                    }
                    Text(
                        text = "${record.mode.displayName} · $opponentTag",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = JunqiColors.TextPrimary
                    )
                }
                Text(dateText, fontSize = 10.sp, color = JunqiColors.TextSecondary)
            }
            Text(
                text = "${record.turnCount}步 · 红${record.redRemaining} 蓝${record.blueRemaining} · ${record.reason}",
                fontSize = 11.sp,
                color = JunqiColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun StatBox(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = JunqiColors.SurfaceElevated,
        border = BorderStroke(1.dp, JunqiColors.BorderSubtle),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = JunqiColors.BrassLight)
            Text(label, fontSize = 11.sp, color = JunqiColors.TextSecondary)
        }
    }
}

@Composable
fun SaveLoadSetupDialog(
    savedSetups: List<SavedSetup>,
    onSaveToSlot: (Int, String) -> Unit,
    onLoadSetup: (SavedSetup) -> Unit,
    onDismiss: () -> Unit
) {
    var nameInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = JunqiColors.SurfaceDark,
        title = {
            Text("自定义阵型槽位", color = JunqiColors.BrassLight, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { if (it.length <= 12) nameInput = it },
                    label = { Text("阵型名称（保存时可选填）", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                for (slot in 0 until LocalStorage.MAX_SETUP_SLOTS) {
                    val existing = savedSetups.firstOrNull { it.slot == slot }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = JunqiColors.SurfaceElevated,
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
                                    text = existing?.name ?: "空槽位 ${slot + 1}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (existing != null) JunqiColors.BrassLight else JunqiColors.TextSecondary
                                )
                                Text(
                                    text = if (existing != null) "已存 25 枚棋子布局" else "暂无保存阵型",
                                    fontSize = 11.sp,
                                    color = JunqiColors.TextSecondary
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (existing != null) {
                                    OutlinedButton(
                                        onClick = { onLoadSetup(existing) },
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, JunqiColors.BrassGold)
                                    ) {
                                        Text("载入", fontSize = 12.sp, color = JunqiColors.BrassLight)
                                    }
                                }
                                Button(
                                    onClick = {
                                        val finalName = nameInput.ifBlank { existing?.name ?: "自定义阵型 ${slot + 1}" }
                                        onSaveToSlot(slot, finalName)
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = JunqiColors.BrassGold,
                                        contentColor = Color(0xFF1A1405)
                                    )
                                ) {
                                    Text("保存", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭", color = JunqiColors.BrassGold)
            }
        }
    )
}
