package com.junqi.game.engine

/**
 * Side/faction in a two-player Military Chess (Junqi) match.
 */
enum class Army(val displayName: String) {
    RED("红方"),
    BLUE("蓝方");

    fun opponent(): Army = if (this == RED) BLUE else RED
}

/**
 * Official 12 piece ranks/types in 2-player Chinese Military Chess (25 pieces per army).
 */
enum class PieceType(
    val displayName: String,
    val rank: Int,
    val countPerArmy: Int,
    val movable: Boolean
) {
    MARSHAL("司令", 9, 1, true),
    GENERAL("军长", 8, 1, true),
    DIVISION("师长", 7, 2, true),
    BRIGADE("旅长", 6, 2, true),
    REGIMENT("团长", 5, 2, true),
    BATTALION("营长", 4, 2, true),
    COMPANY("连长", 3, 3, true),
    PLATOON("排长", 2, 3, true),
    ENGINEER("工兵", 1, 3, true),
    BOMB("炸弹", 0, 2, true),
    LANDMINE("地雷", -1, 3, false),
    FLAG("军旗", -2, 1, false);

    companion object {
        /** Full 25-piece roster for one army. */
        val fullRoster: List<PieceType> by lazy {
            entries.flatMap { type -> List(type.countPerArmy) { type } }
        }
    }
}

/**
 * An individual piece on the board.
 */
data class Piece(
    val id: Int,
    val army: Army,
    val type: PieceType,
    val isFaceUp: Boolean = true,
    val isRevealedToOpponent: Boolean = false
)

/**
 * Board coordinate on the 12x5 Junqi board.
 * Rows 0..5 belong to the upper (Blue) side; rows 6..11 belong to the lower (Red) side.
 */
data class BoardPos(val row: Int, val col: Int) {
    val isValid: Boolean
        get() = row in 0 until BoardTopology.ROWS && col in 0 until BoardTopology.COLS
}

enum class NodeType {
    STATION,
    CAMP,
    HEADQUARTERS
}

enum class GameMode(val displayName: String, val subtitle: String) {
    STANDARD_DARK("经典暗棋", "布阵 · 隐蔽军衔 · 经典博弈"),
    STANDARD_OPEN("经典明棋", "布阵 · 双方明牌 · 战术推演"),
    FLIP("趣味翻棋", "随机暗翻 · 排雷扛旗 · 节奏轻快")
}

enum class OpponentType(val displayName: String) {
    AI("人机对战"),
    LOCAL_2P("本地双人"),
    LAN("局域网联机")
}

enum class AiDifficulty(val displayName: String) {
    EASY("新兵"),
    MEDIUM("校官"),
    HARD("统帅")
}

enum class LandmineRule(val displayName: String, val description: String) {
    MINE_SURVIVES("地雷保留 (标准)", "非工兵踩雷后阵亡，地雷保留"),
    MUTUAL_DESTRUCTION("同归于尽 (经典)", "非工兵踩雷后双方同归于尽")
}

enum class GamePhase {
    SETUP_RED,
    SETUP_BLUE,
    PLAYING,
    GAME_OVER
}

enum class CombatOutcome {
    MOVE_ONLY,
    ATTACKER_WINS,
    DEFENDER_WINS,
    MUTUAL_DESTRUCTION,
    CAPTURE_FLAG
}

data class Move(
    val from: BoardPos,
    val to: BoardPos,
    val path: List<BoardPos>
)

data class CombatEvent(
    val attackerArmy: Army,
    val from: BoardPos,
    val to: BoardPos,
    val path: List<BoardPos>,
    val outcome: CombatOutcome,
    val attackerType: PieceType,
    val defenderType: PieceType?,
    val revealedFlagArmy: Army?,
    val isFlip: Boolean = false,
    val flippedPieceType: PieceType? = null
)

data class BattleLogEntry(
    val turnNumber: Int,
    val summary: String,
    val army: Army
)

/**
 * Immutable snapshot of an entire Junqi game.
 */
data class GameState(
    val mode: GameMode,
    val opponentType: OpponentType,
    val aiDifficulty: AiDifficulty,
    val landmineRule: LandmineRule,
    val phase: GamePhase,
    val board: Map<BoardPos, Piece>,
    val currentTurn: Army = Army.RED,
    val humanArmy: Army = Army.RED,
    val flipArmiesAssigned: Boolean = mode != GameMode.FLIP,
    val redMarshalAlive: Boolean = true,
    val blueMarshalAlive: Boolean = true,
    val eliminatedRed: List<PieceType> = emptyList(),
    val eliminatedBlue: List<PieceType> = emptyList(),
    val turnCount: Int = 0,
    val noCaptureTurns: Int = 0,
    val lastEvent: CombatEvent? = null,
    val battleLog: List<BattleLogEntry> = emptyList(),
    val winner: Army? = null,
    val gameOverReason: String? = null,
    val awaitingPassDevice: Boolean = false
)

data class SavedSetup(
    val slot: Int,
    val name: String,
    val layout: Map<BoardPos, PieceType>
)

data class PlayerStats(
    val wins: Int = 0,
    val losses: Int = 0,
    val draws: Int = 0,
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val totalGames: Int = 0
)

data class GameSettings(
    val soundEnabled: Boolean = true,
    val hapticEnabled: Boolean = true,
    val landmineRule: LandmineRule = LandmineRule.MINE_SURVIVES,
    val autoBackupEnabled: Boolean = true
)

data class MatchRecord(
    val id: String,
    val finishedAtMillis: Long,
    val mode: GameMode,
    val opponentType: OpponentType,
    val aiDifficulty: AiDifficulty,
    val playerArmy: Army,
    val winner: Army?,
    val turnCount: Int,
    val redRemaining: Int,
    val blueRemaining: Int,
    val reason: String
)

enum class BackupImportMode {
    MERGE,
    OVERWRITE
}

data class PlayerDataBundle(
    val version: Int = CURRENT_VERSION,
    val exportedAtMillis: Long,
    val stats: PlayerStats,
    val matchHistory: List<MatchRecord>,
    val savedSetups: List<SavedSetup>,
    val settings: GameSettings,
    val activeGame: GameState?
) {
    companion object {
        const val CURRENT_VERSION = 1
        const val MAX_MATCH_HISTORY = 100
    }
}
