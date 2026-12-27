package com.junqi.game.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveGeneratorTest {

    private fun emptyStandardState(mode: GameMode = GameMode.STANDARD_OPEN): GameState = GameState(
        mode = mode,
        opponentType = OpponentType.AI,
        aiDifficulty = AiDifficulty.MEDIUM,
        landmineRule = LandmineRule.MINE_SURVIVES,
        phase = GamePhase.PLAYING,
        board = emptyMap(),
        currentTurn = Army.RED,
        humanArmy = Army.RED
    )

    @Test
    fun immovablePiecesAndStandardHqCannotMove() {
        val board = mapOf(
            BoardPos(11, 1) to Piece(1, Army.RED, PieceType.FLAG),
            BoardPos(10, 1) to Piece(2, Army.RED, PieceType.LANDMINE),
            BoardPos(11, 3) to Piece(3, Army.RED, PieceType.MARSHAL)
        )
        val stdState = emptyStandardState(GameMode.STANDARD_OPEN).copy(board = board)
        assertTrue(MoveGenerator.generateMovesForPiece(stdState, BoardPos(11, 1)).isEmpty())
        assertTrue(MoveGenerator.generateMovesForPiece(stdState, BoardPos(10, 1)).isEmpty())
        assertTrue(MoveGenerator.generateMovesForPiece(stdState, BoardPos(11, 3)).isEmpty())

        // In FLIP mode, movable piece inside HQ CAN move out
        val flipState = emptyStandardState(GameMode.FLIP).copy(board = board)
        val hqMoves = MoveGenerator.generateMovesForPiece(flipState, BoardPos(11, 3))
        assertTrue(hqMoves.isNotEmpty())
    }

    @Test
    fun campProtectsOccupyingPieceFromAttack() {
        val board = mapOf(
            BoardPos(7, 2) to Piece(1, Army.RED, PieceType.MARSHAL),
            BoardPos(7, 1) to Piece(2, Army.BLUE, PieceType.PLATOON), // inside Camp!
            BoardPos(6, 2) to Piece(3, Army.BLUE, PieceType.PLATOON)  // normal Station
        )
        val state = emptyStandardState().copy(board = board)
        val dests = MoveGenerator.generateMovesForPiece(state, BoardPos(7, 2)).map { it.to }.toSet()

        assertFalse(BoardPos(7, 1) in dests)
        assertTrue(BoardPos(6, 2) in dests)
    }

    @Test
    fun nonEngineerMovesStraightAlongRailwayOnlyAndStopsAtObstacles() {
        val board = mapOf(
            BoardPos(5, 0) to Piece(1, Army.RED, PieceType.DIVISION),
            BoardPos(3, 0) to Piece(2, Army.RED, PieceType.PLATOON), // blocks upward rail
            BoardPos(5, 3) to Piece(3, Army.BLUE, PieceType.COMPANY) // enemy on horizontal rail
        )
        val state = emptyStandardState().copy(board = board)
        val dests = MoveGenerator.generateMovesForPiece(state, BoardPos(5, 0)).map { it.to }.toSet()

        // Vertical rail up: can reach (4,0), blocked by friendly (3,0)
        assertTrue(BoardPos(4, 0) in dests)
        assertFalse(BoardPos(3, 0) in dests)
        assertFalse(BoardPos(2, 0) in dests)

        // Vertical rail down: (6,0)..(10,0)
        assertTrue(BoardPos(10, 0) in dests)
        // Cannot turn corner from (6,0) onto (6,1) or (6,2)
        assertFalse(BoardPos(6, 1) in dests)
        assertFalse(BoardPos(6, 2) in dests)

        // Horizontal rail right: (5,1), (5,2), attack (5,3), cannot pass (5,4)
        assertTrue(BoardPos(5, 1) in dests)
        assertTrue(BoardPos(5, 2) in dests)
        assertTrue(BoardPos(5, 3) in dests)
        assertFalse(BoardPos(5, 4) in dests)
    }

    @Test
    fun nonEngineerAtCenterFrontlineBridgeMovesOneRailStepToOtherFrontline() {
        val board = mapOf(
            BoardPos(5, 2) to Piece(1, Army.RED, PieceType.GENERAL)
        )
        val state = emptyStandardState().copy(board = board)
        val dests = MoveGenerator.generateMovesForPiece(state, BoardPos(5, 2)).map { it.to }.toSet()

        assertTrue(BoardPos(6, 2) in dests)
        assertFalse(BoardPos(7, 2) in dests) // road, not rail
        assertFalse(BoardPos(6, 1) in dests) // no turning corners
    }

    @Test
    fun engineerCanTurnMultipleCornersAlongOpenRailway() {
        val board = mapOf(
            BoardPos(5, 0) to Piece(1, Army.RED, PieceType.ENGINEER),
            BoardPos(10, 4) to Piece(2, Army.BLUE, PieceType.LANDMINE)
        )
        val state = emptyStandardState().copy(board = board)
        val moves = MoveGenerator.generateMovesForPiece(state, BoardPos(5, 0))
        val targetMove = moves.firstOrNull { it.to == BoardPos(10, 4) }

        assertTrue("Engineer should reach (10,4) through railway corners", targetMove != null)
        val path = targetMove!!.path
        assertEquals(BoardPos(5, 0), path.first())
        assertEquals(BoardPos(10, 4), path.last())
        for (i in 0 until path.size - 1) {
            assertTrue(
                "Step ${path[i]} -> ${path[i + 1]} must be valid railway edge",
                BoardTopology.isRailwayEdge(path[i], path[i + 1])
            )
        }
    }

    @Test
    fun flipModeProtectsFlagUntilAllEnemyMinesAreCleared() {
        val baseBoard = mapOf(
            BoardPos(6, 0) to Piece(1, Army.RED, PieceType.DIVISION, isFaceUp = true, isRevealedToOpponent = true),
            BoardPos(5, 0) to Piece(2, Army.BLUE, PieceType.FLAG, isFaceUp = true, isRevealedToOpponent = true),
            BoardPos(1, 1) to Piece(3, Army.BLUE, PieceType.LANDMINE, isFaceUp = false, isRevealedToOpponent = false)
        )
        val blockedState = emptyStandardState(GameMode.FLIP).copy(board = baseBoard, flipArmiesAssigned = true)
        val blockedDests = MoveGenerator.generateMovesForPiece(blockedState, BoardPos(6, 0)).map { it.to }.toSet()
        assertFalse("Flag cannot be captured while enemy still has a Landmine", BoardPos(5, 0) in blockedDests)

        val clearedBoard = baseBoard - BoardPos(1, 1)
        val openState = blockedState.copy(board = clearedBoard)
        val openDests = MoveGenerator.generateMovesForPiece(openState, BoardPos(6, 0)).map { it.to }.toSet()
        assertTrue("Flag becomes attackable once all enemy Landmines are gone", BoardPos(5, 0) in openDests)
    }
}
