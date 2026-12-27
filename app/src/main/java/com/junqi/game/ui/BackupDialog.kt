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
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.junqi.game.data.BackupRepository
import com.junqi.game.engine.BackupImportMode
import com.junqi.game.engine.PlayerDataBundle
import com.junqi.game.ui.theme.JunqiColors
import com.junqi.game.viewmodel.JunqiUiState

@Composable
fun BackupRestoreDialog(
    uiState: JunqiUiState,
    onToggleAutoBackup: () -> Unit,
    onTriggerAutoBackupNow: () -> Unit,
    onExportFileClick: () -> Unit,
    onShareFileClick: () -> Unit,
    onCopyMigrationCode: () -> Unit,
    onImportFileClick: () -> Unit,
    onPasteFromClipboard: () -> String?,
    onParseMigrationCode: (String) -> Unit,
    onConfirmImport: (BackupImportMode) -> Unit,
    onCancelImport: () -> Unit,
    onDismiss: () -> Unit
) {
    val pending = uiState.pendingImportBundle
    var codeInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = {
            if (pending != null) onCancelImport() else onDismiss()
        },
        containerColor = JunqiColors.SurfaceDark,
        title = {
            Text(
                text = if (pending != null) "确认恢复对战数据" else "对战数据备份与迁移",
                color = JunqiColors.BrassLight,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (uiState.toastMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = JunqiColors.BrassGold.copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, JunqiColors.BrassGold.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = uiState.toastMessage,
                            fontSize = 12.sp,
                            color = JunqiColors.BrassLight,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                if (pending != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ImportPreviewContent(
                            bundle = pending,
                            onConfirmImport = onConfirmImport,
                            onCancel = onCancelImport
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(420.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                    // 1. Current Local Archive Summary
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
                                text = "当前本地档案概览",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = JunqiColors.BrassGold
                            )
                            Text(
                                text = "战绩：${uiState.stats.totalGames} 局（${uiState.stats.wins}胜 ${uiState.stats.losses}负 ${uiState.stats.draws}和） · 记录：${uiState.matchHistory.size} 条",
                                fontSize = 12.sp,
                                color = JunqiColors.TextPrimary
                            )
                            val activeLabel = if (uiState.savedGameSummary != null) {
                                "${uiState.savedGameSummary.mode.displayName}(第${uiState.savedGameSummary.turnCount}步)"
                            } else {
                                "无"
                            }
                            Text(
                                text = "自定义阵型：${uiState.savedSetups.size} 个 · 未完残局：$activeLabel",
                                fontSize = 11.sp,
                                color = JunqiColors.TextSecondary
                            )
                            Text(
                                text = "自动备份：${BackupRepository.formatTimestamp(uiState.lastAutoBackupTimeMillis)}  |  手动备份：${BackupRepository.formatTimestamp(uiState.lastManualBackupTimeMillis)}",
                                fontSize = 10.sp,
                                color = JunqiColors.TextSecondary
                            )
                        }
                    }

                    // 2. Auto Backup to Downloads (API 29+)
                    if (uiState.supportsAutoBackup) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = JunqiColors.SurfaceElevated,
                            border = BorderStroke(1.dp, JunqiColors.BorderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "自动备份到下载目录",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = JunqiColors.TextPrimary
                                        )
                                        Text(
                                            text = "每局结束或保存阵型时自动更新",
                                            fontSize = 11.sp,
                                            color = JunqiColors.TextSecondary
                                        )
                                    }
                                    Switch(
                                        checked = uiState.settings.autoBackupEnabled,
                                        onCheckedChange = { onToggleAutoBackup() },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color(0xFF1A1405),
                                            checkedTrackColor = JunqiColors.BrassGold
                                        )
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Download/JunqiOffline/junqi_auto_backup.jqbak",
                                        fontSize = 10.sp,
                                        color = JunqiColors.BrassLight.copy(alpha = 0.85f),
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = JunqiColors.BrassGold.copy(alpha = 0.2f),
                                        border = BorderStroke(1.dp, JunqiColors.BrassGold.copy(alpha = 0.6f)),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable(onClick = onTriggerAutoBackupNow)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Save,
                                                contentDescription = null,
                                                tint = JunqiColors.BrassLight,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text(
                                                text = "立即备份",
                                                fontSize = 11.sp,
                                                color = JunqiColors.BrassLight,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 3. Export & Migration Actions
                    Text(
                        text = "导出与换机迁移",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = JunqiColors.BrassGold
                    )
                    BackupActionButton(
                        label = "导出备份文件 (.jqbak)",
                        icon = Icons.Filled.FileUpload,
                        primary = true,
                        onClick = onExportFileClick
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BackupCompactButton(
                            label = "一键分享文件",
                            icon = Icons.Filled.Share,
                            onClick = onShareFileClick,
                            modifier = Modifier.weight(1f)
                        )
                        BackupCompactButton(
                            label = "复制迁移口令",
                            icon = Icons.Filled.ContentCopy,
                            onClick = onCopyMigrationCode,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    HorizontalDivider(color = JunqiColors.BorderSubtle)

                    // 4. Import / Restore Actions
                    Text(
                        text = "恢复与导入",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = JunqiColors.BrassGold
                    )
                    BackupActionButton(
                        label = "从备份文件恢复 (.jqbak)",
                        icon = Icons.Filled.FileDownload,
                        primary = false,
                        onClick = onImportFileClick
                    )
                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { codeInput = it },
                        label = { Text("或粘贴迁移口令 (JUNQI1:...)", fontSize = 11.sp) },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val pasted = onPasteFromClipboard()
                                if (!pasted.isNullOrBlank()) {
                                    codeInput = pasted
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, JunqiColors.BorderSubtle),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentPaste,
                                contentDescription = null,
                                tint = JunqiColors.BrassGold,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("粘贴", fontSize = 12.sp, color = JunqiColors.TextPrimary)
                        }
                        Button(
                            onClick = { onParseMigrationCode(codeInput) },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = JunqiColors.BrassGold,
                                contentColor = Color(0xFF1A1405)
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("解析恢复", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Text(
                        text = "提示：已同步支持 Android 系统自动备份与换机助手传输，卸载重装后可直接从下载目录或迁移口令找回，全过程无需联网。",
                        fontSize = 11.sp,
                        color = JunqiColors.TextSecondary,
                        lineHeight = 16.sp
                    )
                    }
                }
            }
        },
        confirmButton = {
            if (pending == null) {
                TextButton(onClick = onDismiss) {
                    Text("关闭", color = JunqiColors.BrassGold, fontWeight = FontWeight.Bold)
                }
            }
        }
    )
}

@Composable
private fun ImportPreviewContent(
    bundle: PlayerDataBundle,
    onConfirmImport: (BackupImportMode) -> Unit,
    onCancel: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = JunqiColors.SurfaceElevated,
        border = BorderStroke(1.dp, JunqiColors.BrassGold.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "校验通过 · 备份档案详情",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = JunqiColors.BrassLight
            )
            Text(
                text = "导出时间：${BackupRepository.formatTimestamp(bundle.exportedAtMillis)}",
                fontSize = 12.sp,
                color = JunqiColors.TextSecondary
            )
            Text(
                text = "战绩统计：总计 ${bundle.stats.totalGames} 局（${bundle.stats.wins}胜 / ${bundle.stats.losses}负 / ${bundle.stats.draws}和）",
                fontSize = 12.sp,
                color = JunqiColors.TextPrimary
            )
            Text(
                text = "最高连胜：${bundle.stats.bestStreak} 局 · 对战记录：${bundle.matchHistory.size} 条",
                fontSize = 12.sp,
                color = JunqiColors.TextPrimary
            )
            val gameDesc = bundle.activeGame?.let { "${it.mode.displayName}(第${it.turnCount}步)" } ?: "无"
            Text(
                text = "自定义阵型：${bundle.savedSetups.size} 个 · 未完残局：$gameDesc",
                fontSize = 12.sp,
                color = JunqiColors.TextPrimary
            )
        }
    }

    Text(
        text = "• 合并恢复（推荐）：保留本机已有数据，自动去重合并新增战绩与空槽阵型。\n• 完全覆盖恢复：使用此备份完全替换本机所有对战数据。",
        fontSize = 11.sp,
        color = JunqiColors.TextSecondary,
        lineHeight = 16.sp
    )

    Button(
        onClick = { onConfirmImport(BackupImportMode.MERGE) },
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = JunqiColors.BrassGold,
            contentColor = Color(0xFF1A1405)
        )
    ) {
        Text("合并恢复（推荐）", fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = { onConfirmImport(BackupImportMode.OVERWRITE) },
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, JunqiColors.CrimsonTarget.copy(alpha = 0.7f)),
            modifier = Modifier.weight(1f)
        ) {
            Text("完全覆盖", fontSize = 12.sp, color = JunqiColors.CrimsonTarget)
        }
        OutlinedButton(
            onClick = onCancel,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, JunqiColors.BorderSubtle),
            modifier = Modifier.weight(1f)
        ) {
            Text("取消", fontSize = 12.sp, color = JunqiColors.TextPrimary)
        }
    }
}

@Composable
private fun BackupActionButton(
    label: String,
    icon: ImageVector,
    primary: Boolean,
    onClick: () -> Unit
) {
    if (primary) {
        Button(
            onClick = onClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = JunqiColors.BrassGold,
                contentColor = Color(0xFF1A1405)
            )
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, JunqiColors.BrassGold.copy(alpha = 0.7f))
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = JunqiColors.BrassLight,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = JunqiColors.BrassLight)
        }
    }
}

@Composable
private fun BackupCompactButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = JunqiColors.SurfaceElevated,
        border = BorderStroke(1.dp, JunqiColors.BorderSubtle),
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = JunqiColors.BrassGold,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                fontSize = 12.sp,
                color = JunqiColors.TextPrimary,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
