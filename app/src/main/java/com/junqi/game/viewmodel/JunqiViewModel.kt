package com.junqi.game.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.junqi.game.data.BackupRepository
import com.junqi.game.data.LocalStorage
import com.junqi.game.data.SoundManager
import com.junqi.game.engine.AiAction
import com.junqi.game.engine.AiDifficulty
import com.junqi.game.engine.Army
import com.junqi.game.engine.BackupCodec
import com.junqi.game.engine.BackupDecodeResult
import com.junqi.game.engine.BackupImportMode
import com.junqi.game.engine.BackupMerger
import com.junqi.game.engine.BeliefTracker
import com.junqi.game.engine.BoardPos
import com.junqi.game.engine.BoardTopology
import com.junqi.game.engine.CombatOutcome
import com.junqi.game.engine.DiscoveredLanRoom
import com.junqi.game.engine.GameMode
import com.junqi.game.engine.GamePhase
import com.junqi.game.engine.GameSettings
import com.junqi.game.engine.GameState
import com.junqi.game.engine.JunqiAi
import com.junqi.game.engine.JunqiEngine
import com.junqi.game.engine.LanMessage
import com.junqi.game.engine.LanMoveAnimMeta
import com.junqi.game.engine.LanProtocol
import com.junqi.game.engine.LandmineRule
import com.junqi.game.engine.MatchRecord
import com.junqi.game.engine.Move
import com.junqi.game.engine.MoveGenerator
import com.junqi.game.engine.OpponentType
import com.junqi.game.engine.Piece
import com.junqi.game.engine.PieceType
import com.junqi.game.engine.PlayerDataBundle
import com.junqi.game.engine.PlayerStats
import com.junqi.game.engine.PresetFormation
import com.junqi.game.engine.SavedSetup
import com.junqi.game.engine.SetupFormations
import com.junqi.game.network.LanClientConnector
import com.junqi.game.network.LanConnection
import com.junqi.game.network.LanDiscovery
import com.junqi.game.network.LanHostServer
import com.junqi.game.network.NetworkAddressHelper
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppScreen {
    HOME,
    GAME
}

data class AnimatingMoveState(
    val piece: Piece,
    val path: List<BoardPos>,
    val progress: Float
)

data class ClashEffectState(
    val position: BoardPos,
    val outcome: CombatOutcome,
    val id: Long
)

data class SavedGameSummary(
    val mode: GameMode,
    val opponentType: OpponentType,
    val turnCount: Int,
    val phase: GamePhase
)

enum class LanRole {
    NONE,
    HOST,
    GUEST
}

enum class LanConnectionStatus {
    IDLE,
    HOSTING,
    CONNECTING,
    CONNECTED,
    DISCONNECTED
}

data class LanSessionState(
    val role: LanRole = LanRole.NONE,
    val status: LanConnectionStatus = LanConnectionStatus.IDLE,
    val playerName: String = LocalStorage.DEFAULT_PLAYER_NAME,
    val peerName: String = "",
    val localIps: List<String> = emptyList(),
    val tcpPort: Int = LanProtocol.TCP_PORT,
    val gatewayIp: String? = null,
    val discoveredRooms: List<DiscoveredLanRoom> = emptyList(),
    val isScanning: Boolean = false,
    val localSetupReady: Boolean = false,
    val peerSetupReady: Boolean = false,
    val localRequestedRematch: Boolean = false,
    val peerRequestedRematch: Boolean = false,
    val statusMessage: String? = null,
    val disconnectNotice: String? = null
)

data class JunqiUiState(
    val screen: AppScreen = AppScreen.HOME,
    val homeMode: GameMode = GameMode.STANDARD_DARK,
    val homeOpponent: OpponentType = OpponentType.AI,
    val homeDifficulty: AiDifficulty = AiDifficulty.MEDIUM,
    val savedGameSummary: SavedGameSummary? = null,
    val gameState: GameState? = null,
    val selectedPos: BoardPos? = null,
    val legalDestinations: Map<BoardPos, Move> = emptyMap(),
    val animatingMove: AnimatingMoveState? = null,
    val clashEffect: ClashEffectState? = null,
    val toastMessage: String? = null,
    val isAiThinking: Boolean = false,
    val settings: GameSettings = GameSettings(),
    val stats: PlayerStats = PlayerStats(),
    val matchHistory: List<MatchRecord> = emptyList(),
    val savedSetups: List<SavedSetup> = emptyList(),
    val lastAutoBackupTimeMillis: Long = 0L,
    val lastManualBackupTimeMillis: Long = 0L,
    val supportsAutoBackup: Boolean = false,
    val pendingImportBundle: PlayerDataBundle? = null,
    val lanSession: LanSessionState = LanSessionState(),
    val showLanLobbyDialog: Boolean = false,
    val showRulesDialog: Boolean = false,
    val showSettingsDialog: Boolean = false,
    val showStatsDialog: Boolean = false,
    val showBackupDialog: Boolean = false,
    val showGraveyardSheet: Boolean = false,
    val showSurrenderConfirm: Boolean = false,
    val showSaveSetupDialog: Boolean = false
)

class JunqiViewModel(application: Application) : AndroidViewModel(application) {

    private val storage = LocalStorage(application)
    private val backupRepository = BackupRepository(application, storage)
    val soundManager = SoundManager()

    private val _uiState = MutableStateFlow(JunqiUiState())
    val uiState: StateFlow<JunqiUiState> = _uiState.asStateFlow()

    private var beliefTracker = BeliefTracker(Army.BLUE)
    private val recentAiMoves = ArrayDeque<Pair<Int, BoardPos>>()
    private var aiJob: Job? = null
    private var toastJob: Job? = null
    private var clashClearJob: Job? = null
    private var actionInProgress = false

    // LAN session internals
    private var multicastLock: WifiManager.MulticastLock? = null
    private val lanDiscovery = LanDiscovery(
        scope = viewModelScope,
        onAcquireLock = ::acquireMulticastLock,
        onReleaseLock = ::releaseMulticastLock
    )
    private val lanHostServer = LanHostServer(viewModelScope)
    private var lanConnection: LanConnection? = null
    private var hostFullGameState: GameState? = null
    private var pendingHostRedLayout: Map<BoardPos, PieceType>? = null
    private var pendingGuestBlueLayout: Map<BoardPos, PieceType>? = null
    private var activeLanMode: GameMode = GameMode.STANDARD_DARK
    private var activeLanLandmineRule: LandmineRule = LandmineRule.MINE_SURVIVES

    init {
        val loadedSettings = storage.loadSettings()
        soundManager.enabled = loadedSettings.soundEnabled
        val loadedStats = storage.loadStats()
        val loadedHistory = storage.loadMatchHistory()
        val loadedSetups = storage.loadCustomSetups()
        val savedGame = storage.loadActiveGame()
        val playerName = storage.loadPlayerName()

        _uiState.update {
            it.copy(
                settings = loadedSettings,
                stats = loadedStats,
                matchHistory = loadedHistory,
                savedSetups = loadedSetups,
                savedGameSummary = savedGame?.toSummary(),
                lastAutoBackupTimeMillis = storage.loadLastAutoBackupTime(),
                lastManualBackupTimeMillis = storage.loadLastManualBackupTime(),
                supportsAutoBackup = backupRepository.supportsAutoDownloadsBackup(),
                lanSession = LanSessionState(playerName = playerName)
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        aiJob?.cancel()
        toastJob?.cancel()
        clashClearJob?.cancel()
        stopLanResources(sendBye = true)
        soundManager.release()
    }

    fun selectHomeMode(mode: GameMode) {
        soundManager.playSelect()
        _uiState.update { it.copy(homeMode = mode) }
    }

    fun selectHomeOpponent(opponentType: OpponentType) {
        soundManager.playSelect()
        _uiState.update { it.copy(homeOpponent = opponentType) }
    }

    fun selectHomeDifficulty(difficulty: AiDifficulty) {
        soundManager.playSelect()
        _uiState.update { it.copy(homeDifficulty = difficulty) }
    }

    fun startNewGame() {
        val ui = _uiState.value
        aiJob?.cancel()
        actionInProgress = false
        recentAiMoves.clear()

        val newGame = if (ui.homeMode == GameMode.FLIP) {
            JunqiEngine.createFlipGame(
                opponentType = ui.homeOpponent,
                aiDifficulty = ui.homeDifficulty,
                landmineRule = ui.settings.landmineRule
            )
        } else {
            JunqiEngine.createStandardGame(
                mode = ui.homeMode,
                opponentType = ui.homeOpponent,
                aiDifficulty = ui.homeDifficulty,
                landmineRule = ui.settings.landmineRule
            )
        }

        beliefTracker = BeliefTracker(newGame.humanArmy.opponent())
        storage.saveActiveGame(newGame)

        soundManager.playSelect()
        _uiState.update {
            it.copy(
                screen = AppScreen.GAME,
                gameState = newGame,
                savedGameSummary = newGame.toSummary(),
                selectedPos = null,
                legalDestinations = emptyMap(),
                animatingMove = null,
                clashEffect = null,
                isAiThinking = false,
                showGraveyardSheet = false,
                showSurrenderConfirm = false,
                showSaveSetupDialog = false
            )
        }
    }

    fun resumeSavedGame() {
        val saved = storage.loadActiveGame() ?: run {
            _uiState.update { it.copy(savedGameSummary = null) }
            showToast("暂无可继续的对局")
            return
        }
        aiJob?.cancel()
        actionInProgress = false
        recentAiMoves.clear()
        beliefTracker = BeliefTracker(saved.humanArmy.opponent())
        beliefTracker.ensureInitialized(saved)

        soundManager.playSelect()
        _uiState.update {
            it.copy(
                screen = AppScreen.GAME,
                gameState = saved,
                selectedPos = null,
                legalDestinations = emptyMap(),
                animatingMove = null,
                clashEffect = null,
                isAiThinking = false
            )
        }
        maybeScheduleAiTurn()
    }

    fun discardSavedGame() {
        storage.clearActiveGame()
        _uiState.update { it.copy(savedGameSummary = null) }
    }

    fun restartCurrentMatch() {
        val current = _uiState.value.gameState ?: return
        aiJob?.cancel()
        actionInProgress = false
        recentAiMoves.clear()

        val restarted = if (current.mode == GameMode.FLIP) {
            JunqiEngine.createFlipGame(
                opponentType = current.opponentType,
                aiDifficulty = current.aiDifficulty,
                landmineRule = _uiState.value.settings.landmineRule
            )
        } else {
            JunqiEngine.createStandardGame(
                mode = current.mode,
                opponentType = current.opponentType,
                aiDifficulty = current.aiDifficulty,
                landmineRule = _uiState.value.settings.landmineRule
            )
        }

        beliefTracker = BeliefTracker(restarted.humanArmy.opponent())
        storage.saveActiveGame(restarted)
        soundManager.playSelect()

        _uiState.update {
            it.copy(
                gameState = restarted,
                savedGameSummary = restarted.toSummary(),
                selectedPos = null,
                legalDestinations = emptyMap(),
                animatingMove = null,
                clashEffect = null,
                isAiThinking = false,
                showSurrenderConfirm = false
            )
        }
    }

    fun returnToHome() {
        val current = _uiState.value.gameState
        if (current?.opponentType == OpponentType.LAN) {
            disconnectLanAndReturnHome()
            return
        }
        aiJob?.cancel()
        actionInProgress = false
        val summary = if (current != null && current.phase != GamePhase.GAME_OVER) {
            storage.saveActiveGame(current)
            current.toSummary()
        } else {
            storage.loadActiveGame()?.toSummary()
        }
        _uiState.update {
            it.copy(
                screen = AppScreen.HOME,
                selectedPos = null,
                legalDestinations = emptyMap(),
                animatingMove = null,
                isAiThinking = false,
                savedGameSummary = summary,
                showGraveyardSheet = false,
                showSurrenderConfirm = false,
                showSaveSetupDialog = false
            )
        }
    }

    fun localLanArmy(state: GameState): Army {
        val role = _uiState.value.lanSession.role
        return when (state.phase) {
            GamePhase.SETUP_RED -> Army.RED
            GamePhase.SETUP_BLUE -> Army.BLUE
            else -> if (role == LanRole.GUEST) state.humanArmy.opponent() else state.humanArmy
        }
    }

    // ==================== LAN / Hotspot Multiplayer ====================

    fun openLanLobby() {
        soundManager.playSelect()
        refreshNetworkInfoAndScan(startScan = true)
        _uiState.update {
            it.copy(
                showLanLobbyDialog = true,
                lanSession = it.lanSession.copy(
                    statusMessage = null,
                    disconnectNotice = null
                )
            )
        }
    }

    fun closeLanLobby() {
        if (_uiState.value.lanSession.status != LanConnectionStatus.CONNECTED) {
            stopLanResources(sendBye = false)
            _uiState.update {
                it.copy(
                    showLanLobbyDialog = false,
                    lanSession = it.lanSession.copy(
                        role = LanRole.NONE,
                        status = LanConnectionStatus.IDLE,
                        isScanning = false,
                        statusMessage = null
                    )
                )
            }
        } else {
            _uiState.update { it.copy(showLanLobbyDialog = false) }
        }
    }

    fun updatePlayerName(name: String) {
        val clean = name.take(12)
        storage.savePlayerName(clean)
        _uiState.update {
            it.copy(lanSession = it.lanSession.copy(playerName = clean))
        }
    }

    fun refreshLanScan() {
        soundManager.playSelect()
        refreshNetworkInfoAndScan(startScan = _uiState.value.lanSession.status != LanConnectionStatus.HOSTING)
    }

    fun startLanHosting() {
        val ui = _uiState.value
        val hostName = ui.lanSession.playerName.trim().ifEmpty { LocalStorage.DEFAULT_PLAYER_NAME }
        storage.savePlayerName(hostName)
        stopLanResources(sendBye = false)

        activeLanMode = ui.homeMode
        activeLanLandmineRule = ui.settings.landmineRule
        val netInfo = NetworkAddressHelper.inspectLocalNetwork(getApplication())

        val started = lanHostServer.start(
            preferredPort = LanProtocol.TCP_PORT,
            onClientAccepted = { socket ->
                val conn = LanConnection(
                    socket = socket,
                    scope = viewModelScope,
                    onMessage = { msg -> viewModelScope.launch(Dispatchers.Main) { onHostReceivedMessage(msg) } },
                    onDisconnected = { reason -> viewModelScope.launch(Dispatchers.Main) { onLanDisconnected(reason) } }
                )
                lanConnection = conn
                lanDiscovery.stop()
                conn.start()
            },
            onError = { err ->
                viewModelScope.launch(Dispatchers.Main) {
                    _uiState.update {
                        it.copy(
                            lanSession = it.lanSession.copy(
                                role = LanRole.NONE,
                                status = LanConnectionStatus.IDLE,
                                statusMessage = err
                            )
                        )
                    }
                }
            }
        )
        if (!started) return

        val actualPort = lanHostServer.actualPort
        lanDiscovery.startBroadcasting(
            hostName = hostName,
            mode = activeLanMode,
            landmineRule = activeLanLandmineRule,
            tcpPort = actualPort,
            broadcastProvider = { NetworkAddressHelper.inspectLocalNetwork(getApplication()).broadcastAddresses }
        )

        soundManager.playSelect()
        _uiState.update {
            it.copy(
                lanSession = it.lanSession.copy(
                    role = LanRole.HOST,
                    status = LanConnectionStatus.HOSTING,
                    playerName = hostName,
                    localIps = netInfo.allIps,
                    tcpPort = actualPort,
                    gatewayIp = netInfo.gatewayIp,
                    isScanning = false,
                    discoveredRooms = emptyList(),
                    statusMessage = "房间已开启，等待好友加入..."
                )
            )
        }
    }

    fun cancelLanHosting() {
        stopLanResources(sendBye = false)
        _uiState.update {
            it.copy(
                lanSession = it.lanSession.copy(
                    role = LanRole.NONE,
                    status = LanConnectionStatus.IDLE,
                    statusMessage = "已取消等待"
                )
            )
        }
    }

    fun joinLanRoom(hostIpRaw: String, port: Int = LanProtocol.TCP_PORT) {
        val hostIp = hostIpRaw.trim()
        if (hostIp.isEmpty()) {
            showToast("请输入房主 IP 地址")
            return
        }
        val guestName = _uiState.value.lanSession.playerName.trim().ifEmpty { LocalStorage.DEFAULT_PLAYER_NAME }
        storage.savePlayerName(guestName)
        stopLanResources(sendBye = false)

        _uiState.update {
            it.copy(
                lanSession = it.lanSession.copy(
                    role = LanRole.GUEST,
                    status = LanConnectionStatus.CONNECTING,
                    playerName = guestName,
                    isScanning = false,
                    statusMessage = "正在连接 $hostIp:$port ..."
                )
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            val result = LanClientConnector.connect(hostIp, port)
            withContext(Dispatchers.Main) {
                result.onSuccess { socket ->
                    val conn = LanConnection(
                        socket = socket,
                        scope = viewModelScope,
                        onMessage = { msg -> viewModelScope.launch(Dispatchers.Main) { onGuestReceivedMessage(msg) } },
                        onDisconnected = { reason -> viewModelScope.launch(Dispatchers.Main) { onLanDisconnected(reason) } }
                    )
                    lanConnection = conn
                    conn.start()
                    conn.sendAsync(LanMessage.Hello(guestName))
                }.onFailure {
                    _uiState.update {
                        it.copy(
                            lanSession = it.lanSession.copy(
                                role = LanRole.NONE,
                                status = LanConnectionStatus.IDLE,
                                statusMessage = "连接失败：请确认双方在同一 Wi-Fi 或手机热点，且房主已开启房间"
                            )
                        )
                    }
                    refreshNetworkInfoAndScan(startScan = true)
                }
            }
        }
    }

    fun requestLanRematch() {
        val session = _uiState.value.lanSession
        if (session.status != LanConnectionStatus.CONNECTED) return
        lanConnection?.sendAsync(LanMessage.RematchRequest)
        soundManager.playSelect()
        val bothReady = session.peerRequestedRematch
        _uiState.update {
            it.copy(lanSession = it.lanSession.copy(localRequestedRematch = true))
        }
        if (bothReady && session.role == LanRole.HOST) {
            startLanMatchAsHost()
        } else if (!bothReady) {
            showToast("已发出再来一局邀请，等待对方同意...")
        }
    }

    fun dismissLanDisconnectNotice() {
        disconnectLanAndReturnHome()
    }

    fun disconnectLanAndReturnHome() {
        aiJob?.cancel()
        actionInProgress = false
        stopLanResources(sendBye = true)
        hostFullGameState = null
        pendingHostRedLayout = null
        pendingGuestBlueLayout = null
        _uiState.update {
            it.copy(
                screen = AppScreen.HOME,
                gameState = null,
                selectedPos = null,
                legalDestinations = emptyMap(),
                animatingMove = null,
                clashEffect = null,
                isAiThinking = false,
                showLanLobbyDialog = false,
                showGraveyardSheet = false,
                showSurrenderConfirm = false,
                showSaveSetupDialog = false,
                savedGameSummary = storage.loadActiveGame()?.toSummary(),
                lanSession = LanSessionState(playerName = it.lanSession.playerName)
            )
        }
    }

    private fun refreshNetworkInfoAndScan(startScan: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val netInfo = NetworkAddressHelper.inspectLocalNetwork(getApplication())
            withContext(Dispatchers.Main) {
                _uiState.update {
                    it.copy(
                        lanSession = it.lanSession.copy(
                            localIps = netInfo.allIps,
                            gatewayIp = netInfo.gatewayIp,
                            isScanning = startScan,
                            discoveredRooms = if (startScan) emptyList() else it.lanSession.discoveredRooms
                        )
                    )
                }
            }
            if (startScan) {
                lanDiscovery.startScanning(
                    selfIpsProvider = {
                        NetworkAddressHelper.inspectLocalNetwork(getApplication()).allIps.toSet()
                    },
                    broadcastProvider = {
                        NetworkAddressHelper.inspectLocalNetwork(getApplication()).broadcastAddresses
                    },
                    onRoomFound = { room ->
                        viewModelScope.launch(Dispatchers.Main) {
                            _uiState.update { ui ->
                                val now = System.currentTimeMillis()
                                val updated = (ui.lanSession.discoveredRooms
                                    .filter { it.hostIp != room.hostIp && now - it.lastSeenMillis < 12_000L } + room)
                                    .sortedBy { it.hostName }
                                ui.copy(lanSession = ui.lanSession.copy(discoveredRooms = updated))
                            }
                        }
                    }
                )
            }
        }
    }

    private fun onHostReceivedMessage(msg: LanMessage) {
        when (msg) {
            is LanMessage.Hello -> {
                val hostName = _uiState.value.lanSession.playerName.trim().ifEmpty { LocalStorage.DEFAULT_PLAYER_NAME }
                lanConnection?.sendAsync(LanMessage.Welcome(hostName, activeLanMode, activeLanLandmineRule))
                _uiState.update {
                    it.copy(
                        lanSession = it.lanSession.copy(
                            status = LanConnectionStatus.CONNECTED,
                            peerName = msg.playerName,
                            statusMessage = null
                        ),
                        showLanLobbyDialog = false
                    )
                }
                startLanMatchAsHost()
            }
            is LanMessage.SubmitSetup -> {
                val err = SetupFormations.validateFullSetup(Army.BLUE, msg.layout)
                if (err != null) {
                    lanConnection?.sendAsync(LanMessage.ErrorNotice("蓝方阵型不合法：$err"))
                    return
                }
                pendingGuestBlueLayout = msg.layout
                _uiState.update {
                    it.copy(lanSession = it.lanSession.copy(peerSetupReady = true))
                }
                showToast("对方已完成布阵，准备就绪！")
                maybeLaunchHostLanBattle()
            }
            is LanMessage.MoveRequest -> {
                val full = hostFullGameState ?: return
                if (full.phase != GamePhase.PLAYING || !full.flipArmiesAssigned) return
                val guestArmy = full.humanArmy.opponent()
                if (full.currentTurn != guestArmy) {
                    lanConnection?.sendAsync(LanMessage.ErrorNotice("当前不是你的回合"))
                    return
                }
                val legal = MoveGenerator.generateMovesForPiece(full, msg.from)
                    .firstOrNull { it.to == msg.to }
                if (legal == null) {
                    lanConnection?.sendAsync(LanMessage.ErrorNotice("无效移动请求"))
                    return
                }
                executeMoveWithAnimation(full, legal, isAiMove = false)
            }
            is LanMessage.FlipRequest -> {
                val full = hostFullGameState ?: return
                if (full.mode != GameMode.FLIP || full.phase != GamePhase.PLAYING || !full.flipArmiesAssigned) {
                    lanConnection?.sendAsync(LanMessage.ErrorNotice("等待房主先翻开第一枚棋子"))
                    return
                }
                val guestArmy = full.humanArmy.opponent()
                if (full.currentTurn != guestArmy) {
                    lanConnection?.sendAsync(LanMessage.ErrorNotice("当前不是你的回合"))
                    return
                }
                val target = full.board[msg.pos]
                if (target == null || target.isFaceUp) {
                    lanConnection?.sendAsync(LanMessage.ErrorNotice("无法翻开该位置"))
                    return
                }
                executeFlip(full, msg.pos)
            }
            LanMessage.SurrenderRequest -> {
                val full = hostFullGameState ?: return
                if (full.phase == GamePhase.GAME_OVER) return
                val guestArmy = full.humanArmy.opponent()
                val updated = JunqiEngine.surrender(full, guestArmy)
                hostFullGameState = updated
                sendSanitizedStateToGuest(updated, null)
                handlePostStateUpdate(full, updated, null)
            }
            LanMessage.RematchRequest -> {
                val bothReady = _uiState.value.lanSession.localRequestedRematch
                _uiState.update {
                    it.copy(lanSession = it.lanSession.copy(peerRequestedRematch = true))
                }
                if (bothReady) {
                    startLanMatchAsHost()
                } else {
                    showToast("对方邀请再来一局！")
                }
            }
            else -> Unit
        }
    }

    private fun onGuestReceivedMessage(msg: LanMessage) {
        when (msg) {
            is LanMessage.Welcome -> {
                activeLanMode = msg.mode
                activeLanLandmineRule = msg.landmineRule
                soundManager.playSelect()
                _uiState.update {
                    it.copy(
                        lanSession = it.lanSession.copy(
                            status = LanConnectionStatus.CONNECTED,
                            peerName = msg.hostName,
                            localSetupReady = false,
                            peerSetupReady = false,
                            localRequestedRematch = false,
                            peerRequestedRematch = false,
                            statusMessage = null
                        ),
                        showLanLobbyDialog = false
                    )
                }
                if (msg.mode != GameMode.FLIP) {
                    val setupState = JunqiEngine.createLanSetupState(
                        mode = msg.mode,
                        localArmy = Army.BLUE,
                        landmineRule = msg.landmineRule
                    )
                    _uiState.update {
                        it.copy(
                            screen = AppScreen.GAME,
                            gameState = setupState,
                            selectedPos = null,
                            legalDestinations = emptyMap(),
                            animatingMove = null,
                            clashEffect = null,
                            showGraveyardSheet = false,
                            showSurrenderConfirm = false
                        )
                    }
                    showToast("已加入【${msg.hostName}】的房间，请布置蓝方阵型")
                } else {
                    _uiState.update {
                        it.copy(
                            screen = AppScreen.GAME,
                            selectedPos = null,
                            legalDestinations = emptyMap(),
                            showGraveyardSheet = false,
                            showSurrenderConfirm = false
                        )
                    }
                }
            }
            is LanMessage.SetupStatus -> {
                _uiState.update {
                    it.copy(lanSession = it.lanSession.copy(peerSetupReady = msg.ready))
                }
                if (msg.ready) showToast("房主已完成布阵，准备就绪！")
            }
            is LanMessage.StateSync -> {
                applyGuestStateSync(msg.state, msg.animMeta)
            }
            is LanMessage.ErrorNotice -> {
                vibrateLight()
                showToast(msg.message)
            }
            LanMessage.RematchRequest -> {
                val bothReady = _uiState.value.lanSession.localRequestedRematch
                _uiState.update {
                    it.copy(lanSession = it.lanSession.copy(peerRequestedRematch = true))
                }
                if (bothReady && activeLanMode != GameMode.FLIP) {
                    val setupState = JunqiEngine.createLanSetupState(
                        mode = activeLanMode,
                        localArmy = Army.BLUE,
                        landmineRule = activeLanLandmineRule
                    )
                    _uiState.update {
                        it.copy(
                            gameState = setupState,
                            lanSession = it.lanSession.copy(
                                localSetupReady = false,
                                peerSetupReady = false,
                                localRequestedRematch = false,
                                peerRequestedRematch = false
                            ),
                            selectedPos = null,
                            legalDestinations = emptyMap(),
                            showSurrenderConfirm = false
                        )
                    }
                } else if (!bothReady) {
                    showToast("对方邀请再来一局！")
                }
            }
            else -> Unit
        }
    }

    private fun startLanMatchAsHost() {
        pendingHostRedLayout = null
        pendingGuestBlueLayout = null
        soundManager.playSelect()

        if (activeLanMode == GameMode.FLIP) {
            val flipGame = JunqiEngine.createFlipGame(
                opponentType = OpponentType.LAN,
                aiDifficulty = AiDifficulty.MEDIUM,
                landmineRule = activeLanLandmineRule
            )
            hostFullGameState = flipGame
            _uiState.update {
                it.copy(
                    screen = AppScreen.GAME,
                    gameState = flipGame,
                    lanSession = it.lanSession.copy(
                        localSetupReady = false,
                        peerSetupReady = false,
                        localRequestedRematch = false,
                        peerRequestedRematch = false
                    ),
                    selectedPos = null,
                    legalDestinations = emptyMap(),
                    animatingMove = null,
                    clashEffect = null,
                    showGraveyardSheet = false,
                    showSurrenderConfirm = false
                )
            }
            sendSanitizedStateToGuest(flipGame, null)
        } else {
            val setupState = JunqiEngine.createLanSetupState(
                mode = activeLanMode,
                localArmy = Army.RED,
                landmineRule = activeLanLandmineRule
            )
            hostFullGameState = setupState
            _uiState.update {
                it.copy(
                    screen = AppScreen.GAME,
                    gameState = setupState,
                    lanSession = it.lanSession.copy(
                        localSetupReady = false,
                        peerSetupReady = false,
                        localRequestedRematch = false,
                        peerRequestedRematch = false
                    ),
                    selectedPos = null,
                    legalDestinations = emptyMap(),
                    animatingMove = null,
                    clashEffect = null,
                    showGraveyardSheet = false,
                    showSurrenderConfirm = false
                )
            }
        }
    }

    private fun maybeLaunchHostLanBattle() {
        val redLayout = pendingHostRedLayout ?: return
        val blueLayout = pendingGuestBlueLayout ?: return
        val battleState = JunqiEngine.startLanStandardBattle(
            mode = activeLanMode,
            landmineRule = activeLanLandmineRule,
            redLayout = redLayout,
            blueLayout = blueLayout
        ) ?: return

        hostFullGameState = battleState
        pendingHostRedLayout = null
        pendingGuestBlueLayout = null
        soundManager.playClashWin()
        _uiState.update {
            it.copy(
                gameState = battleState,
                lanSession = it.lanSession.copy(
                    localSetupReady = false,
                    peerSetupReady = false,
                    localRequestedRematch = false,
                    peerRequestedRematch = false
                ),
                selectedPos = null,
                legalDestinations = emptyMap()
            )
        }
        sendSanitizedStateToGuest(battleState, null)
        showToast("双方就绪，联机对战打响！")
    }

    private fun sendSanitizedStateToGuest(fullState: GameState, animMeta: LanMoveAnimMeta?) {
        val guestArmy = fullState.humanArmy.opponent()
        val sanitized = LanProtocol.sanitizeStateForGuest(fullState, guestArmy)
        lanConnection?.sendAsync(LanMessage.StateSync(sanitized, animMeta))
    }

    private fun applyGuestStateSync(syncedState: GameState, animMeta: LanMoveAnimMeta?) {
        val prevState = _uiState.value.gameState
        val isRematchReset = syncedState.turnCount == 0 && prevState?.phase == GamePhase.GAME_OVER

        viewModelScope.launch {
            if (animMeta != null && !animMeta.isFlip && animMeta.path.size >= 2 && prevState != null) {
                val movingPiece = prevState.board[animMeta.from]
                if (movingPiece != null) {
                    val totalDurationMs = (140 + (animMeta.path.size - 1) * 22).coerceAtMost(280)
                    val steps = (totalDurationMs / 16).coerceAtLeast(6)
                    for (step in 1..steps) {
                        val progress = step.toFloat() / steps.toFloat()
                        _uiState.update {
                            it.copy(animatingMove = AnimatingMoveState(movingPiece, animMeta.path, progress))
                        }
                        delay(16L)
                    }
                    _uiState.update { it.copy(animatingMove = null) }
                }
            }

            if (syncedState.phase == GamePhase.GAME_OVER) {
                recordMatchHistory(syncedState)
                val myArmy = localLanArmy(syncedState)
                when (syncedState.winner) {
                    myArmy -> soundManager.playVictory()
                    null -> soundManager.playClashWin()
                    else -> soundManager.playDefeat()
                }
                syncAutoBackupInBackground()
            } else if (animMeta != null) {
                if (animMeta.isFlip) {
                    soundManager.playFlip()
                } else {
                    when (animMeta.outcome) {
                        CombatOutcome.MOVE_ONLY -> soundManager.playMove()
                        CombatOutcome.ATTACKER_WINS, CombatOutcome.CAPTURE_FLAG -> {
                            soundManager.playClashWin()
                            vibrateMedium()
                        }
                        CombatOutcome.DEFENDER_WINS -> {
                            soundManager.playClashLoss()
                            vibrateMedium()
                        }
                        CombatOutcome.MUTUAL_DESTRUCTION -> {
                            soundManager.playExplosion()
                            vibrateMedium()
                        }
                    }
                }
                if (animMeta.revealedFlagArmy != null) {
                    showToast("${animMeta.revealedFlagArmy.displayName}司令阵亡，军旗位置已亮明！")
                }
                if (!animMeta.isFlip && animMeta.outcome != CombatOutcome.MOVE_ONLY) {
                    triggerClashEffect(animMeta.to, animMeta.outcome)
                }
            }

            _uiState.update { ui ->
                ui.copy(
                    screen = AppScreen.GAME,
                    gameState = syncedState,
                    selectedPos = null,
                    legalDestinations = emptyMap(),
                    showSurrenderConfirm = false,
                    lanSession = if (isRematchReset || (syncedState.turnCount == 0 && syncedState.phase == GamePhase.PLAYING)) {
                        ui.lanSession.copy(
                            localSetupReady = false,
                            peerSetupReady = false,
                            localRequestedRematch = false,
                            peerRequestedRematch = false
                        )
                    } else {
                        ui.lanSession
                    }
                )
            }
        }
    }

    private fun onLanDisconnected(reason: String) {
        val currentStatus = _uiState.value.lanSession.status
        if (currentStatus == LanConnectionStatus.IDLE || currentStatus == LanConnectionStatus.DISCONNECTED) {
            return
        }
        stopLanResources(sendBye = false)
        _uiState.update {
            it.copy(
                lanSession = it.lanSession.copy(
                    status = LanConnectionStatus.DISCONNECTED,
                    disconnectNotice = reason,
                    isScanning = false
                )
            )
        }
    }

    private fun stopLanResources(sendBye: Boolean) {
        lanDiscovery.stop()
        lanHostServer.stop()
        lanConnection?.close(sendBye = sendBye)
        lanConnection = null
    }

    private fun acquireMulticastLock() {
        try {
            if (multicastLock == null) {
                val wm = getApplication<Application>().getSystemService(Context.WIFI_SERVICE) as? WifiManager
                multicastLock = wm?.createMulticastLock("junqi_lan_discovery")?.apply {
                    setReferenceCounted(false)
                }
            }
            multicastLock?.acquire()
        } catch (_: Throwable) {
        }
    }

    private fun releaseMulticastLock() {
        try {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        } catch (_: Throwable) {
        }
    }

    fun onCellTapped(pos: BoardPos) {
        val ui = _uiState.value
        val state = ui.gameState ?: return
        if (ui.isAiThinking || actionInProgress || ui.animatingMove != null || state.awaitingPassDevice) {
            return
        }

        when (state.phase) {
            GamePhase.SETUP_RED, GamePhase.SETUP_BLUE -> handleSetupTap(state, pos)
            GamePhase.PLAYING -> handlePlayingTap(state, pos)
            GamePhase.GAME_OVER -> Unit
        }
    }

    private fun handleSetupTap(state: GameState, pos: BoardPos) {
        if (state.opponentType == OpponentType.LAN && _uiState.value.lanSession.localSetupReady) {
            showToast("我方阵型已锁定，正在等待对方布阵")
            return
        }
        val activeArmy = if (state.phase == GamePhase.SETUP_RED) Army.RED else Army.BLUE
        val tappedPiece = state.board[pos]
        val currentSelected = _uiState.value.selectedPos

        if (currentSelected == null) {
            if (tappedPiece != null && tappedPiece.army == activeArmy) {
                soundManager.playSelect()
                _uiState.update { it.copy(selectedPos = pos) }
            }
            return
        }

        if (currentSelected == pos) {
            soundManager.playSelect()
            _uiState.update { it.copy(selectedPos = null) }
            return
        }

        if (tappedPiece == null || tappedPiece.army != activeArmy) {
            _uiState.update { it.copy(selectedPos = null) }
            return
        }

        val (updatedState, error) = JunqiEngine.swapSetupPieces(state, currentSelected, pos)
        if (error != null) {
            vibrateLight()
            showToast(error)
            _uiState.update { it.copy(selectedPos = null) }
            return
        }

        soundManager.playMove()
        saveActiveIfLocal(updatedState)
        _uiState.update {
            it.copy(
                gameState = updatedState,
                savedGameSummary = if (updatedState.opponentType == OpponentType.LAN) it.savedGameSummary else updatedState.toSummary(),
                selectedPos = null
            )
        }
    }

    private fun handlePlayingTap(state: GameState, pos: BoardPos) {
        if (state.opponentType == OpponentType.AI && state.flipArmiesAssigned && state.currentTurn != state.humanArmy) {
            return
        }
        if (state.opponentType == OpponentType.LAN) {
            val role = _uiState.value.lanSession.role
            if (!state.flipArmiesAssigned && role == LanRole.GUEST) {
                showToast("等待房主先翻开第一枚棋子定阵")
                return
            }
            if (state.flipArmiesAssigned && state.currentTurn != localLanArmy(state)) {
                showToast("请等待对方行动")
                return
            }
        }

        val ui = _uiState.value
        val tappedPiece = state.board[pos]

        // In FLIP mode, tapping an unflipped piece flips it directly
        if (state.mode == GameMode.FLIP && tappedPiece != null && !tappedPiece.isFaceUp) {
            if (state.opponentType == OpponentType.LAN && ui.lanSession.role == LanRole.GUEST) {
                soundManager.playSelect()
                lanConnection?.sendAsync(LanMessage.FlipRequest(pos))
                return
            }
            executeFlip(state, pos)
            return
        }

        // If tapping a valid destination for the currently selected piece -> execute move
        val selectedMove = ui.legalDestinations[pos]
        if (selectedMove != null) {
            if (state.opponentType == OpponentType.LAN && ui.lanSession.role == LanRole.GUEST) {
                _uiState.update { it.copy(selectedPos = null, legalDestinations = emptyMap()) }
                lanConnection?.sendAsync(LanMessage.MoveRequest(selectedMove.from, selectedMove.to))
                return
            }
            executeMoveWithAnimation(state, selectedMove)
            return
        }

        // Helpful message if player tries to capture Flag in Flip mode while enemy mines remain
        if (ui.selectedPos != null && state.mode == GameMode.FLIP && tappedPiece != null &&
            tappedPiece.isFaceUp && tappedPiece.army != state.currentTurn &&
            tappedPiece.type == PieceType.FLAG && !MoveGenerator.canCaptureFlag(state, tappedPiece.army)
        ) {
            vibrateLight()
            showToast("请先清除敌方全部地雷后再扛军旗！")
            return
        }

        // Selecting a friendly face-up movable piece
        if (tappedPiece != null && tappedPiece.army == state.currentTurn && tappedPiece.isFaceUp) {
            if (!tappedPiece.type.movable) {
                vibrateLight()
                showToast("${tappedPiece.type.displayName}无法移动")
                _uiState.update { it.copy(selectedPos = null, legalDestinations = emptyMap()) }
                return
            }
            if (state.mode != GameMode.FLIP && BoardTopology.isHeadquarters(pos)) {
                vibrateLight()
                showToast("大本营内的棋子无法移出")
                _uiState.update { it.copy(selectedPos = null, legalDestinations = emptyMap()) }
                return
            }

            val moves = MoveGenerator.generateMovesForPiece(state, pos)
            if (moves.isEmpty()) {
                vibrateLight()
                showToast("该棋子当前无路可走")
                _uiState.update { it.copy(selectedPos = null, legalDestinations = emptyMap()) }
                return
            }

            soundManager.playSelect()
            _uiState.update {
                it.copy(
                    selectedPos = pos,
                    legalDestinations = moves.associateBy { move -> move.to }
                )
            }
            return
        }

        // Otherwise deselect
        if (ui.selectedPos != null) {
            _uiState.update { it.copy(selectedPos = null, legalDestinations = emptyMap()) }
        }
    }

    fun applyPresetFormation(preset: PresetFormation) {
        val state = _uiState.value.gameState ?: return
        if (state.opponentType == OpponentType.LAN && _uiState.value.lanSession.localSetupReady) {
            showToast("我方阵型已锁定，正在等待对方布阵")
            return
        }
        val activeArmy = when (state.phase) {
            GamePhase.SETUP_RED -> Army.RED
            GamePhase.SETUP_BLUE -> Army.BLUE
            else -> return
        }
        val layout = SetupFormations.presetLayout(preset, activeArmy)
        val updated = JunqiEngine.applySetupLayout(state, activeArmy, layout)
        soundManager.playSelect()
        saveActiveIfLocal(updated)
        _uiState.update {
            it.copy(
                gameState = updated,
                savedGameSummary = if (updated.opponentType == OpponentType.LAN) it.savedGameSummary else updated.toSummary(),
                selectedPos = null
            )
        }
        showToast("已应用「${preset.displayName}」")
    }

    fun randomizeSetup() {
        val state = _uiState.value.gameState ?: return
        if (state.opponentType == OpponentType.LAN && _uiState.value.lanSession.localSetupReady) {
            showToast("我方阵型已锁定，正在等待对方布阵")
            return
        }
        val activeArmy = when (state.phase) {
            GamePhase.SETUP_RED -> Army.RED
            GamePhase.SETUP_BLUE -> Army.BLUE
            else -> return
        }
        val layout = SetupFormations.randomLegalLayout(activeArmy)
        val updated = JunqiEngine.applySetupLayout(state, activeArmy, layout)
        soundManager.playFlip()
        saveActiveIfLocal(updated)
        _uiState.update {
            it.copy(
                gameState = updated,
                savedGameSummary = if (updated.opponentType == OpponentType.LAN) it.savedGameSummary else updated.toSummary(),
                selectedPos = null
            )
        }
        showToast("已随机生成合法阵型")
    }

    fun saveCurrentSetupToSlot(slot: Int, name: String) {
        val state = _uiState.value.gameState ?: return
        val activeArmy = when (state.phase) {
            GamePhase.SETUP_RED -> Army.RED
            GamePhase.SETUP_BLUE -> Army.BLUE
            else -> return
        }
        // Normalize to RED coordinates so saved setups work for either army
        val canonicalLayout = state.board.entries
            .filter { it.value.army == activeArmy }
            .associate { (pos, piece) ->
                val normPos = if (activeArmy == Army.RED) pos else BoardPos(BoardTopology.ROWS - 1 - pos.row, BoardTopology.COLS - 1 - pos.col)
                normPos to piece.type
            }
        if (SetupFormations.validateFullSetup(Army.RED, canonicalLayout) != null) {
            showToast("当前阵型不完整，无法保存")
            return
        }
        val cleanName = name.trim().ifEmpty { "自定义阵型 ${slot + 1}" }
        storage.saveCustomSetup(SavedSetup(slot, cleanName, canonicalLayout))
        _uiState.update {
            it.copy(
                savedSetups = storage.loadCustomSetups(),
                showSaveSetupDialog = false
            )
        }
        soundManager.playSelect()
        showToast("已保存「$cleanName」")
        syncAutoBackupInBackground()
    }

    fun loadSetupFromSlot(setup: SavedSetup) {
        val state = _uiState.value.gameState ?: return
        if (state.opponentType == OpponentType.LAN && _uiState.value.lanSession.localSetupReady) {
            showToast("我方阵型已锁定，正在等待对方布阵")
            return
        }
        val activeArmy = when (state.phase) {
            GamePhase.SETUP_RED -> Army.RED
            GamePhase.SETUP_BLUE -> Army.BLUE
            else -> return
        }
        val layout = if (activeArmy == Army.RED) {
            setup.layout
        } else {
            setup.layout.entries.associate { (pos, type) ->
                BoardPos(BoardTopology.ROWS - 1 - pos.row, BoardTopology.COLS - 1 - pos.col) to type
            }
        }
        val updated = JunqiEngine.applySetupLayout(state, activeArmy, layout)
        saveActiveIfLocal(updated)
        soundManager.playSelect()
        _uiState.update {
            it.copy(
                gameState = updated,
                savedGameSummary = if (updated.opponentType == OpponentType.LAN) it.savedGameSummary else updated.toSummary(),
                selectedPos = null,
                showSaveSetupDialog = false
            )
        }
        showToast("已载入「${setup.name}」")
    }

    fun confirmSetup() {
        val state = _uiState.value.gameState ?: return
        if (state.opponentType == OpponentType.LAN) {
            val activeArmy = if (state.phase == GamePhase.SETUP_RED) Army.RED else Army.BLUE
            val layout = state.board.entries
                .filter { it.value.army == activeArmy }
                .associate { (pos, piece) -> pos to piece.type }
            val err = SetupFormations.validateFullSetup(activeArmy, layout)
            if (err != null) {
                showToast(err)
                return
            }
            soundManager.playSelect()
            _uiState.update {
                it.copy(
                    selectedPos = null,
                    lanSession = it.lanSession.copy(localSetupReady = true)
                )
            }
            if (_uiState.value.lanSession.role == LanRole.HOST) {
                pendingHostRedLayout = layout
                lanConnection?.sendAsync(LanMessage.SetupStatus(true))
                maybeLaunchHostLanBattle()
            } else {
                lanConnection?.sendAsync(LanMessage.SubmitSetup(layout))
                showToast("已提交蓝方阵型，等待房主就绪...")
            }
            return
        }

        val updated = JunqiEngine.confirmSetup(state)
        if (updated.phase == GamePhase.PLAYING) {
            beliefTracker = BeliefTracker(updated.humanArmy.opponent())
            beliefTracker.ensureInitialized(updated)
        }
        soundManager.playSelect()
        storage.saveActiveGame(updated)
        _uiState.update {
            it.copy(
                gameState = updated,
                savedGameSummary = updated.toSummary(),
                selectedPos = null,
                legalDestinations = emptyMap()
            )
        }
        maybeScheduleAiTurn()
    }

    fun confirmPassDevice() {
        val state = _uiState.value.gameState ?: return
        val updated = JunqiEngine.confirmPassDevice(state)
        storage.saveActiveGame(updated)
        soundManager.playSelect()
        _uiState.update { it.copy(gameState = updated) }
    }

    fun confirmSurrender() {
        val state = _uiState.value.gameState ?: return
        aiJob?.cancel()
        if (state.opponentType == OpponentType.LAN) {
            if (_uiState.value.lanSession.role == LanRole.GUEST) {
                lanConnection?.sendAsync(LanMessage.SurrenderRequest)
            } else {
                val full = hostFullGameState ?: state
                val updated = JunqiEngine.surrender(full, localLanArmy(full))
                hostFullGameState = updated
                sendSanitizedStateToGuest(updated, null)
                handlePostStateUpdate(full, updated, null)
            }
            _uiState.update { it.copy(showSurrenderConfirm = false) }
            return
        }
        val surrenderingArmy = if (state.opponentType == OpponentType.AI) state.humanArmy else state.currentTurn
        val updated = JunqiEngine.surrender(state, surrenderingArmy)
        handlePostStateUpdate(state, updated, null)
        _uiState.update { it.copy(showSurrenderConfirm = false) }
    }

    private fun executeFlip(beforeState: GameState, pos: BoardPos) {
        if (actionInProgress) return
        actionInProgress = true
        soundManager.playFlip()
        vibrateLight()

        val afterState = JunqiEngine.applyFlip(beforeState, pos)
        if (afterState.opponentType == OpponentType.LAN && _uiState.value.lanSession.role == LanRole.HOST) {
            hostFullGameState = afterState
            val ev = afterState.lastEvent
            val animMeta = ev?.let {
                LanMoveAnimMeta(
                    from = it.from,
                    to = it.to,
                    path = it.path,
                    outcome = it.outcome,
                    attackerArmy = it.attackerArmy,
                    isFlip = true,
                    revealedFlagArmy = it.revealedFlagArmy
                )
            }
            sendSanitizedStateToGuest(afterState, animMeta)
        }
        if (!beforeState.flipArmiesAssigned && afterState.flipArmiesAssigned) {
            beliefTracker = BeliefTracker(afterState.humanArmy.opponent())
            val msg = if (afterState.opponentType == OpponentType.LAN) {
                "房主翻出${afterState.humanArmy.displayName}棋子，执${afterState.humanArmy.displayName}！"
            } else {
                "你翻出${afterState.humanArmy.displayName}棋子，正式执${afterState.humanArmy.displayName}！"
            }
            showToast(msg)
        }
        handlePostStateUpdate(beforeState, afterState, null)
        actionInProgress = false
        maybeScheduleAiTurn()
    }

    private fun executeMoveWithAnimation(beforeState: GameState, move: Move, isAiMove: Boolean = false) {
        if (actionInProgress) return
        actionInProgress = true
        val movingPiece = beforeState.board[move.from]

        _uiState.update {
            it.copy(
                selectedPos = null,
                legalDestinations = emptyMap()
            )
        }

        viewModelScope.launch {
            if (movingPiece != null && move.path.size >= 2) {
                val totalDurationMs = (140 + (move.path.size - 1) * 22).coerceAtMost(280)
                val steps = (totalDurationMs / 16).coerceAtLeast(6)
                for (step in 1..steps) {
                    val progress = step.toFloat() / steps.toFloat()
                    _uiState.update {
                        it.copy(animatingMove = AnimatingMoveState(movingPiece, move.path, progress))
                    }
                    delay(16L)
                }
            }

            _uiState.update { it.copy(animatingMove = null) }

            val afterState = JunqiEngine.applyMove(beforeState, move)
            val event = afterState.lastEvent
            if (afterState.opponentType == OpponentType.LAN && _uiState.value.lanSession.role == LanRole.HOST) {
                hostFullGameState = afterState
                val animMeta = event?.let {
                    LanMoveAnimMeta(
                        from = it.from,
                        to = it.to,
                        path = it.path,
                        outcome = it.outcome,
                        attackerArmy = it.attackerArmy,
                        isFlip = false,
                        revealedFlagArmy = it.revealedFlagArmy
                    )
                }
                sendSanitizedStateToGuest(afterState, animMeta)
            }
            if (event != null) {
                beliefTracker.onMoveObserved(beforeState, move, event, afterState)
                if (isAiMove && movingPiece != null) {
                    recentAiMoves.addLast(movingPiece.id to move.to)
                    if (recentAiMoves.size > 6) recentAiMoves.removeFirst()
                }
            }
            handlePostStateUpdate(beforeState, afterState, event?.to)
            actionInProgress = false
            maybeScheduleAiTurn()
        }
    }

    private fun handlePostStateUpdate(
        beforeState: GameState,
        afterState: GameState,
        clashPos: BoardPos?
    ) {
        val event = afterState.lastEvent
        if (afterState.phase == GamePhase.GAME_OVER) {
            recordMatchHistory(afterState)
            when (afterState.opponentType) {
                OpponentType.AI -> {
                    recordAiMatchResult(afterState)
                    when (afterState.winner) {
                        afterState.humanArmy -> soundManager.playVictory()
                        null -> soundManager.playClashWin()
                        else -> soundManager.playDefeat()
                    }
                    storage.clearActiveGame()
                }
                OpponentType.LAN -> {
                    val myArmy = localLanArmy(afterState)
                    when (afterState.winner) {
                        myArmy -> soundManager.playVictory()
                        null -> soundManager.playClashWin()
                        else -> soundManager.playDefeat()
                    }
                }
                OpponentType.LOCAL_2P -> {
                    soundManager.playVictory()
                    storage.clearActiveGame()
                }
            }
            syncAutoBackupInBackground()
        } else {
            saveActiveIfLocal(afterState)
            if (event != null && !event.isFlip) {
                when (event.outcome) {
                    CombatOutcome.MOVE_ONLY -> soundManager.playMove()
                    CombatOutcome.ATTACKER_WINS, CombatOutcome.CAPTURE_FLAG -> {
                        soundManager.playClashWin()
                        vibrateMedium()
                    }
                    CombatOutcome.DEFENDER_WINS -> {
                        soundManager.playClashLoss()
                        vibrateMedium()
                    }
                    CombatOutcome.MUTUAL_DESTRUCTION -> {
                        soundManager.playExplosion()
                        vibrateMedium()
                    }
                }
            }
        }

        if (event?.revealedFlagArmy != null && afterState.phase != GamePhase.GAME_OVER) {
            showToast("${event.revealedFlagArmy.displayName}司令阵亡，军旗位置已亮明！")
        }

        if (event != null && !event.isFlip && event.outcome != CombatOutcome.MOVE_ONLY && clashPos != null) {
            triggerClashEffect(clashPos, event.outcome)
        }

        _uiState.update {
            it.copy(
                gameState = afterState,
                savedGameSummary = if (afterState.opponentType == OpponentType.LAN) {
                    it.savedGameSummary
                } else if (afterState.phase == GamePhase.GAME_OVER) {
                    null
                } else {
                    afterState.toSummary()
                },
                selectedPos = null,
                legalDestinations = emptyMap()
            )
        }
    }

    private fun saveActiveIfLocal(state: GameState) {
        if (state.opponentType != OpponentType.LAN) {
            storage.saveActiveGame(state)
        }
    }

    private fun maybeScheduleAiTurn() {
        val state = _uiState.value.gameState ?: return
        if (state.phase != GamePhase.PLAYING) return
        if (state.opponentType != OpponentType.AI) return
        if (!state.flipArmiesAssigned || state.currentTurn == state.humanArmy) return

        aiJob?.cancel()
        aiJob = viewModelScope.launch {
            _uiState.update { it.copy(isAiThinking = true) }
            val startMs = System.currentTimeMillis()
            val action = withContext(Dispatchers.Default) {
                JunqiAi.chooseAction(state, beliefTracker, recentAiMoves.toList())
            }
            val elapsed = System.currentTimeMillis() - startMs
            if (elapsed < 420L) {
                delay(420L - elapsed)
            }
            _uiState.update { it.copy(isAiThinking = false) }

            val latestState = _uiState.value.gameState ?: return@launch
            if (latestState.phase != GamePhase.PLAYING || latestState.currentTurn == latestState.humanArmy) return@launch

            when (action) {
                is AiAction.DoFlip -> executeFlip(latestState, action.pos)
                is AiAction.DoMove -> executeMoveWithAnimation(latestState, action.move, isAiMove = true)
                null -> Unit
            }
        }
    }

    private fun recordMatchHistory(state: GameState) {
        val now = System.currentTimeMillis()
        val redRemaining = state.board.values.count { it.army == Army.RED }
        val blueRemaining = state.board.values.count { it.army == Army.BLUE }
        val record = MatchRecord(
            id = "${now}_${state.turnCount}_${UUID.randomUUID().toString().take(8)}",
            finishedAtMillis = now,
            mode = state.mode,
            opponentType = state.opponentType,
            aiDifficulty = state.aiDifficulty,
            playerArmy = if (state.opponentType == OpponentType.LAN) localLanArmy(state) else state.humanArmy,
            winner = state.winner,
            turnCount = state.turnCount,
            redRemaining = redRemaining,
            blueRemaining = blueRemaining,
            reason = state.gameOverReason ?: "对局结束"
        )
        val updated = (listOf(record) + _uiState.value.matchHistory)
            .take(PlayerDataBundle.MAX_MATCH_HISTORY)
        storage.saveMatchHistory(updated)
        _uiState.update { it.copy(matchHistory = updated) }
    }

    private fun recordAiMatchResult(state: GameState) {
        val prev = _uiState.value.stats
        val updated = when (state.winner) {
            state.humanArmy -> {
                val streak = prev.currentStreak + 1
                prev.copy(
                    wins = prev.wins + 1,
                    currentStreak = streak,
                    bestStreak = maxOf(prev.bestStreak, streak),
                    totalGames = prev.totalGames + 1
                )
            }
            null -> prev.copy(
                draws = prev.draws + 1,
                currentStreak = 0,
                totalGames = prev.totalGames + 1
            )
            else -> prev.copy(
                losses = prev.losses + 1,
                currentStreak = 0,
                totalGames = prev.totalGames + 1
            )
        }
        storage.saveStats(updated)
        _uiState.update { it.copy(stats = updated) }
    }

    private fun triggerClashEffect(pos: BoardPos, outcome: CombatOutcome) {
        clashClearJob?.cancel()
        val effect = ClashEffectState(pos, outcome, System.nanoTime())
        _uiState.update { it.copy(clashEffect = effect) }
        clashClearJob = viewModelScope.launch {
            delay(550L)
            _uiState.update { current ->
                if (current.clashEffect?.id == effect.id) current.copy(clashEffect = null) else current
            }
        }
    }

    fun showToast(message: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = message) }
        toastJob = viewModelScope.launch {
            delay(2600L)
            _uiState.update { current ->
                if (current.toastMessage == message) current.copy(toastMessage = null) else current
            }
        }
    }

    fun toggleSound() {
        val next = !_uiState.value.settings.soundEnabled
        val newSettings = _uiState.value.settings.copy(soundEnabled = next)
        soundManager.enabled = next
        storage.saveSettings(newSettings)
        _uiState.update { it.copy(settings = newSettings) }
        if (next) soundManager.playSelect()
    }

    fun toggleHaptic() {
        val newSettings = _uiState.value.settings.copy(hapticEnabled = !_uiState.value.settings.hapticEnabled)
        storage.saveSettings(newSettings)
        _uiState.update { it.copy(settings = newSettings) }
        soundManager.playSelect()
    }

    fun setLandmineRule(rule: LandmineRule) {
        val newSettings = _uiState.value.settings.copy(landmineRule = rule)
        storage.saveSettings(newSettings)
        _uiState.update { ui ->
            ui.copy(
                settings = newSettings,
                gameState = ui.gameState?.copy(landmineRule = rule)
            )
        }
        soundManager.playSelect()
    }

    fun toggleAutoBackup() {
        val next = !_uiState.value.settings.autoBackupEnabled
        val newSettings = _uiState.value.settings.copy(autoBackupEnabled = next)
        storage.saveSettings(newSettings)
        _uiState.update { it.copy(settings = newSettings) }
        soundManager.playSelect()
        if (next) {
            syncAutoBackupInBackground()
            showToast("已开启自动备份至下载目录")
        } else {
            showToast("已关闭自动备份")
        }
    }

    fun triggerManualAutoBackupSync() {
        val bundle = storage.exportBundle()
        val hasData = bundle.stats.totalGames > 0 ||
            bundle.matchHistory.isNotEmpty() ||
            bundle.savedSetups.isNotEmpty() ||
            bundle.activeGame != null
        if (!hasData) {
            showToast("当前暂无可备份的对战数据")
            return
        }
        syncAutoBackupInBackground(manualFeedback = true, forceRun = true)
    }

    private fun syncAutoBackupInBackground(manualFeedback: Boolean = false, forceRun: Boolean = false) {
        if (!backupRepository.supportsAutoDownloadsBackup()) {
            if (manualFeedback) showToast("当前系统版本请使用「导出备份文件」保存")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val rawBundle = storage.exportBundle()
            val bundle = if (forceRun && !rawBundle.settings.autoBackupEnabled) {
                rawBundle.copy(settings = rawBundle.settings.copy(autoBackupEnabled = true))
            } else {
                rawBundle
            }
            val savedAt = backupRepository.syncAutoBackupToDownloads(bundle)
            withContext(Dispatchers.Main) {
                if (savedAt != null) {
                    _uiState.update { it.copy(lastAutoBackupTimeMillis = savedAt) }
                    if (manualFeedback) {
                        soundManager.playSelect()
                        showToast("已备份到 Download/JunqiOffline/junqi_auto_backup.jqbak")
                    }
                } else if (manualFeedback) {
                    showToast("自动备份失败，请尝试手动导出备份文件")
                }
            }
        }
    }

    fun suggestedBackupFileName(): String = backupRepository.suggestedBackupFileName()

    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val bundle = storage.exportBundle()
            val result = backupRepository.writeBackupToUri(uri, bundle)
            withContext(Dispatchers.Main) {
                result.onSuccess { savedAt ->
                    soundManager.playSelect()
                    _uiState.update { it.copy(lastManualBackupTimeMillis = savedAt) }
                    showToast("备份文件已导出，卸载重装或换机时可直接导入恢复")
                }.onFailure {
                    showToast("导出失败，请更换保存位置后重试")
                }
            }
        }
    }

    fun prepareShareBackupFile(onReady: (Uri) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val bundle = storage.exportBundle()
            val result = backupRepository.createShareableBackupUri(bundle)
            withContext(Dispatchers.Main) {
                result.onSuccess { (uri, savedAt) ->
                    _uiState.update { it.copy(lastManualBackupTimeMillis = savedAt) }
                    onReady(uri)
                }.onFailure {
                    showToast("生成分享文件失败，请重试")
                }
            }
        }
    }

    fun generateMigrationCode(): String {
        val now = System.currentTimeMillis()
        val bundle = storage.exportBundle(now)
        val code = BackupCodec.encodeMigrationCode(bundle)
        storage.saveLastManualBackupTime(now)
        _uiState.update { it.copy(lastManualBackupTimeMillis = now) }
        soundManager.playSelect()
        return code
    }

    fun inspectBackupUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val decoded = backupRepository.readBackupFromUri(uri)
            withContext(Dispatchers.Main) {
                handleDecodeResult(decoded)
            }
        }
    }

    fun inspectMigrationCode(raw: String) {
        val decoded = BackupCodec.decode(raw)
        handleDecodeResult(decoded)
    }

    private fun handleDecodeResult(result: BackupDecodeResult) {
        when (result) {
            is BackupDecodeResult.Success -> {
                soundManager.playSelect()
                _uiState.update { it.copy(pendingImportBundle = result.bundle) }
            }
            is BackupDecodeResult.Error -> {
                vibrateLight()
                showToast(result.message)
            }
        }
    }

    fun cancelPendingImport() {
        _uiState.update { it.copy(pendingImportBundle = null) }
    }

    fun applyPendingImport(importMode: BackupImportMode) {
        val pending = _uiState.value.pendingImportBundle ?: return
        val localBundle = storage.exportBundle()
        val merged = BackupMerger.merge(localBundle, pending, importMode)
        storage.applyBundle(merged)
        soundManager.enabled = merged.settings.soundEnabled

        val restoredGame = merged.activeGame
        _uiState.update {
            it.copy(
                settings = merged.settings,
                stats = merged.stats,
                matchHistory = merged.matchHistory,
                savedSetups = merged.savedSetups,
                savedGameSummary = restoredGame?.toSummary(),
                pendingImportBundle = null,
                showBackupDialog = false
            )
        }
        soundManager.playVictory()
        syncAutoBackupInBackground()
        showToast("对战数据恢复成功！共 ${merged.stats.totalGames} 局战绩，${merged.matchHistory.size} 条记录")
    }

    fun resetStats() {
        val empty = PlayerStats()
        storage.saveStats(empty)
        storage.saveMatchHistory(emptyList())
        _uiState.update { it.copy(stats = empty, matchHistory = emptyList()) }
        soundManager.playSelect()
        showToast("战绩与对战记录已清空")
    }

    fun setShowRulesDialog(show: Boolean) {
        _uiState.update { it.copy(showRulesDialog = show) }
    }

    fun setShowSettingsDialog(show: Boolean) {
        _uiState.update { it.copy(showSettingsDialog = show) }
    }

    fun setShowStatsDialog(show: Boolean) {
        _uiState.update { it.copy(showStatsDialog = show) }
    }

    fun setShowBackupDialog(show: Boolean) {
        _uiState.update {
            it.copy(
                showBackupDialog = show,
                pendingImportBundle = if (!show) null else it.pendingImportBundle
            )
        }
    }

    fun setShowGraveyardSheet(show: Boolean) {
        _uiState.update { it.copy(showGraveyardSheet = show) }
    }

    fun setShowSurrenderConfirm(show: Boolean) {
        _uiState.update { it.copy(showSurrenderConfirm = show) }
    }

    fun setShowSaveSetupDialog(show: Boolean) {
        _uiState.update { it.copy(showSaveSetupDialog = show) }
    }

    private fun vibrateLight() = vibrateMs(18L)
    private fun vibrateMedium() = vibrateMs(42L)

    @Suppress("DEPRECATION")
    private fun vibrateMs(ms: Long) {
        if (!_uiState.value.settings.hapticEnabled) return
        try {
            val ctx = getApplication<Application>()
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                vibrator.vibrate(ms)
            }
        } catch (_: Throwable) {
        }
    }

    private fun GameState.toSummary(): SavedGameSummary = SavedGameSummary(
        mode = mode,
        opponentType = opponentType,
        turnCount = turnCount,
        phase = phase
    )
}
