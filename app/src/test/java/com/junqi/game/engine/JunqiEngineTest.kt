package com.junqi.game.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JunqiEngineTest {

    @Test
    fun marshalDeathImmediatelyRevealsOwnFlag() {
        val board = mapOf(
            BoardPos(6, 0) to Piece(1, Army.RED, PieceType.MARSHAL, isFaceUp = true, isRevealedToOpponent = false),
            BoardPos(5, 0) to Piece(2, Army.BLUE, PieceType.BOMB, isFaceUp = true, isRevealedToOpponent = false),
            BoardPos(11, 1) to Piece(3, Army.RED, PieceType.FLAG, isFaceUp = true, isRevealedToOpponent = false),
            BoardPos(0, 1) to Piece(4, Army.BLUE, PieceType.FLAG, isFaceUp = true, isRevealedToOpponent = false),
            BoardPos(0, 0) to Piece(5, Army.BLUE, PieceType.PLATOON, isFaceUp = true, isRevealedToOpponent = false)
        )
        val state = GameState(
            mode = GameMode.STANDARD_DARK,
            opponentType = OpponentType.AI,
            aiDifficulty = AiDifficulty.MEDIUM,
            landmineRule = LandmineRule.MINE_SURVIVES,
            phase = GamePhase.PLAYING,
            board = board,
            currentTurn = Army.RED
        )

        val next = JunqiEngine.applyMove(state, Move(BoardPos(6, 0), BoardPos(5, 0), listOf(BoardPos(6, 0), BoardPos(5, 0))))
        assertFalse(next.redMarshalAlive)
        assertTrue(next.board[BoardPos(11, 1)]!!.isRevealedToOpponent)
        assertEquals(Army.RED, next.lastEvent?.revealedFlagArmy)
    }

    @Test
    fun darkModeBattleLogDoesNotLeakHiddenPieceRanks() {
        val board = mapOf(
            BoardPos(6, 0) to Piece(1, Army.RED, PieceType.DIVISION, isFaceUp = true, isRevealedToOpponent = false),
            BoardPos(5, 0) to Piece(2, Army.BLUE, PieceType.PLATOON, isFaceUp = true, isRevealedToOpponent = false),
            BoardPos(11, 1) to Piece(3, Army.RED, PieceType.FLAG, isFaceUp = true, isRevealedToOpponent = false),
            BoardPos(0, 1) to Piece(4, Army.BLUE, PieceType.FLAG, isFaceUp = true, isRevealedToOpponent = false),
            BoardPos(0, 0) to Piece(5, Army.BLUE, PieceType.COMPANY, isFaceUp = true, isRevealedToOpponent = false)
        )
        val state = GameState(
            mode = GameMode.STANDARD_DARK,
            opponentType = OpponentType.AI,
            aiDifficulty = AiDifficulty.MEDIUM,
            landmineRule = LandmineRule.MINE_SURVIVES,
            phase = GamePhase.PLAYING,
            board = board,
            currentTurn = Army.RED
        )
        val next = JunqiEngine.applyMove(state, Move(BoardPos(6, 0), BoardPos(5, 0), listOf(BoardPos(6, 0), BoardPos(5, 0))))
        val summary = next.battleLog.last().summary
        assertFalse("Dark mode log leaked rank name: $summary", summary.contains("师长") || summary.contains("排长"))
    }

    @Test
    fun opponentWithZeroLegalMovesAutomaticallyLoses() {
        // Blue only has a Flag inside HQ (and a Landmine) left after Red moves
        val board = mapOf(
            BoardPos(6, 0) to Piece(1, Army.RED, PieceType.PLATOON, isFaceUp = true, isRevealedToOpponent = true),
            BoardPos(11, 1) to Piece(2, Army.RED, PieceType.FLAG, isFaceUp = true, isRevealedToOpponent = true),
            BoardPos(0, 1) to Piece(3, Army.BLUE, PieceType.FLAG, isFaceUp = true, isRevealedToOpponent = true)
        )
        val state = GameState(
            mode = GameMode.STANDARD_OPEN,
            opponentType = OpponentType.AI,
            aiDifficulty = AiDifficulty.MEDIUM,
            landmineRule = LandmineRule.MINE_SURVIVES,
            phase = GamePhase.PLAYING,
            board = board,
            currentTurn = Army.RED
        )
        val next = JunqiEngine.applyMove(state, Move(BoardPos(6, 0), BoardPos(5, 0), listOf(BoardPos(6, 0), BoardPos(5, 0))))
        assertEquals(GamePhase.GAME_OVER, next.phase)
        assertEquals(Army.RED, next.winner)
    }

    @Test
    fun serializerRoundTripPreservesStateAndAuxiliaryData() {
        var game = JunqiEngine.createStandardGame(
            mode = GameMode.STANDARD_DARK,
            opponentType = OpponentType.AI,
            aiDifficulty = AiDifficulty.HARD,
            landmineRule = LandmineRule.MUTUAL_DESTRUCTION
        )
        game = JunqiEngine.confirmSetup(game)
        val raw = GameSerializer.serializeGameState(game)
        val restored = GameSerializer.deserializeGameState(raw)
        assertNotNull(restored)
        assertEquals(game.mode, restored!!.mode)
        assertEquals(game.aiDifficulty, restored.aiDifficulty)
        assertEquals(game.landmineRule, restored.landmineRule)
        assertEquals(game.phase, restored.phase)
        assertEquals(game.board.size, restored.board.size)
        assertEquals(game.board, restored.board)

        val setup = SavedSetup(0, "主力阵型|1", SetupFormations.presetLayout(PresetFormation.BALANCED, Army.RED))
        val restoredSetup = GameSerializer.deserializeSavedSetup(GameSerializer.serializeSavedSetup(setup))
        assertEquals(setup, restoredSetup)

        val stats = PlayerStats(wins = 8, losses = 3, draws = 1, currentStreak = 4, bestStreak = 5, totalGames = 12)
        assertEquals(stats, GameSerializer.deserializeStats(GameSerializer.serializeStats(stats)))

        val settings = GameSettings(
            soundEnabled = false,
            hapticEnabled = true,
            landmineRule = LandmineRule.MUTUAL_DESTRUCTION,
            autoBackupEnabled = false
        )
        assertEquals(settings, GameSerializer.deserializeSettings(GameSerializer.serializeSettings(settings)))

        // Backward compatibility with legacy 3-field settings format
        val legacySettings = GameSerializer.deserializeSettings("true,false,MINE_SURVIVES")
        assertEquals(
            GameSettings(
                soundEnabled = true,
                hapticEnabled = false,
                landmineRule = LandmineRule.MINE_SURVIVES,
                autoBackupEnabled = true
            ),
            legacySettings
        )

        val records = listOf(
            MatchRecord(
                id = "r1",
                finishedAtMillis = 1_760_000_000_000L,
                mode = GameMode.STANDARD_DARK,
                opponentType = OpponentType.AI,
                aiDifficulty = AiDifficulty.HARD,
                playerArmy = Army.RED,
                winner = Army.RED,
                turnCount = 31,
                redRemaining = 10,
                blueRemaining = 6,
                reason = "红方成功扛取敌方军旗|备注;1"
            )
        )
        assertEquals(records, GameSerializer.deserializeMatchHistory(GameSerializer.serializeMatchHistory(records)))
    }
}
