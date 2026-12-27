package com.junqi.game

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.junqi.game.data.BackupRepository
import com.junqi.game.ui.BackupRestoreDialog
import com.junqi.game.ui.GameScreen
import com.junqi.game.ui.HomeScreen
import com.junqi.game.ui.LanLobbyDialog
import com.junqi.game.ui.RulesDialog
import com.junqi.game.ui.SaveLoadSetupDialog
import com.junqi.game.ui.SettingsDialog
import com.junqi.game.ui.StatsDialog
import com.junqi.game.ui.theme.JunqiTheme
import com.junqi.game.viewmodel.AppScreen
import com.junqi.game.viewmodel.JunqiViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            JunqiTheme {
                val context = LocalContext.current
                val vm: JunqiViewModel = viewModel()
                val uiState by vm.uiState.collectAsStateWithLifecycle()

                val exportLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument(BackupRepository.BACKUP_MIME_TYPE)
                ) { uri ->
                    if (uri != null) {
                        vm.exportBackupToUri(uri)
                    }
                }

                val importLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        vm.inspectBackupUri(uri)
                    }
                }

                BackHandler(enabled = uiState.screen == AppScreen.GAME) {
                    vm.returnToHome()
                }

                when (uiState.screen) {
                    AppScreen.HOME -> {
                        HomeScreen(
                            uiState = uiState,
                            onSelectMode = vm::selectHomeMode,
                            onSelectOpponent = vm::selectHomeOpponent,
                            onSelectDifficulty = vm::selectHomeDifficulty,
                            onStartNewGame = vm::startNewGame,
                            onOpenLanLobby = vm::openLanLobby,
                            onResumeSavedGame = vm::resumeSavedGame,
                            onDiscardSavedGame = vm::discardSavedGame,
                            onOpenRules = { vm.setShowRulesDialog(true) },
                            onOpenStats = { vm.setShowStatsDialog(true) },
                            onOpenBackup = { vm.setShowBackupDialog(true) },
                            onOpenSettings = { vm.setShowSettingsDialog(true) }
                        )
                    }
                    AppScreen.GAME -> {
                        GameScreen(
                            uiState = uiState,
                            onBackHome = vm::returnToHome,
                            onCellTapped = vm::onCellTapped,
                            onApplyPreset = vm::applyPresetFormation,
                            onRandomizeSetup = vm::randomizeSetup,
                            onOpenSaveSetup = { vm.setShowSaveSetupDialog(true) },
                            onConfirmSetup = vm::confirmSetup,
                            onConfirmPassDevice = vm::confirmPassDevice,
                            onToggleSound = vm::toggleSound,
                            onOpenRules = { vm.setShowRulesDialog(true) },
                            onOpenGraveyard = vm::setShowGraveyardSheet,
                            onRequestSurrender = vm::setShowSurrenderConfirm,
                            onConfirmSurrender = vm::confirmSurrender,
                            onRestart = vm::restartCurrentMatch,
                            onRequestLanRematch = vm::requestLanRematch,
                            onDismissLanDisconnect = vm::dismissLanDisconnectNotice
                        )
                    }
                }

                if (uiState.showRulesDialog) {
                    RulesDialog(onDismiss = { vm.setShowRulesDialog(false) })
                }
                if (uiState.showSettingsDialog) {
                    SettingsDialog(
                        settings = uiState.settings,
                        onToggleSound = vm::toggleSound,
                        onToggleHaptic = vm::toggleHaptic,
                        onSelectLandmineRule = vm::setLandmineRule,
                        onOpenBackup = { vm.setShowBackupDialog(true) },
                        onDismiss = { vm.setShowSettingsDialog(false) }
                    )
                }
                if (uiState.showStatsDialog) {
                    StatsDialog(
                        stats = uiState.stats,
                        matchHistory = uiState.matchHistory,
                        onOpenBackup = { vm.setShowBackupDialog(true) },
                        onResetStats = vm::resetStats,
                        onDismiss = { vm.setShowStatsDialog(false) }
                    )
                }
                if (uiState.showBackupDialog) {
                    BackupRestoreDialog(
                        uiState = uiState,
                        onToggleAutoBackup = vm::toggleAutoBackup,
                        onTriggerAutoBackupNow = vm::triggerManualAutoBackupSync,
                        onExportFileClick = {
                            exportLauncher.launch(vm.suggestedBackupFileName())
                        },
                        onShareFileClick = {
                            vm.prepareShareBackupFile { uri ->
                                try {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = BackupRepository.BACKUP_MIME_TYPE
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        putExtra(Intent.EXTRA_SUBJECT, "铁血军棋对战数据备份")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "分享备份文件到新手机或网盘"))
                                } catch (_: Throwable) {
                                    vm.showToast("未找到可接收分享的应用")
                                }
                            }
                        },
                        onCopyMigrationCode = {
                            val code = vm.generateMigrationCode()
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("铁血军棋迁移口令", code))
                            vm.showToast("迁移口令已复制（${code.length}字符），可粘贴至新手机恢复")
                        },
                        onImportFileClick = {
                            importLauncher.launch(arrayOf("*/*"))
                        },
                        onPasteFromClipboard = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val text = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                            if (text.isNullOrBlank()) {
                                vm.showToast("剪贴板为空")
                            }
                            text
                        },
                        onParseMigrationCode = vm::inspectMigrationCode,
                        onConfirmImport = vm::applyPendingImport,
                        onCancelImport = vm::cancelPendingImport,
                        onDismiss = { vm.setShowBackupDialog(false) }
                    )
                }
                if (uiState.showSaveSetupDialog) {
                    SaveLoadSetupDialog(
                        savedSetups = uiState.savedSetups,
                        onSaveToSlot = vm::saveCurrentSetupToSlot,
                        onLoadSetup = vm::loadSetupFromSlot,
                        onDismiss = { vm.setShowSaveSetupDialog(false) }
                    )
                }
                if (uiState.showLanLobbyDialog) {
                    LanLobbyDialog(
                        uiState = uiState,
                        onUpdatePlayerName = vm::updatePlayerName,
                        onStartHosting = vm::startLanHosting,
                        onCancelHosting = vm::cancelLanHosting,
                        onRefreshScan = vm::refreshLanScan,
                        onJoinRoom = vm::joinLanRoom,
                        onCopyAddress = { ip ->
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("铁血军棋房主IP", ip))
                            vm.showToast("已复制房主 IP：$ip")
                        },
                        onDismiss = vm::closeLanLobby
                    )
                }
            }
        }
    }
}
