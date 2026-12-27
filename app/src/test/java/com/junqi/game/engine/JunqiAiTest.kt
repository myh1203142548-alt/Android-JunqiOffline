package com.junqi.game.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class JunqiAiTest {

    @Test
    fun aiSelectsLegalActionsAcrossAllModesAndDifficulties() {
        for (diff in AiDifficulty.entries) {
            var stdDark = JunqiEngine.createStandardGame(
                mode = GameMode.STANDARD_DARK,
                opponentType = OpponentType.AI,
                aiDifficulty = diff,
                landmineRule = LandmineRule.MINE_SURVIVES,
                random = Random(7)
            )
            stdDark = JunqiEngine.confirmSetup(stdDark).copy(currentTurn = Army.BLUE)
            val darkTracker = BeliefTracker(Army.BLUE)
            val actionDark = JunqiAi.chooseAction(stdDark, darkTracker, emptyList(), Random(7))
            assertTrue("Expected DoMove in STANDARD_DARK $diff", actionDark is AiAction.DoMove)
            val moveDark = (actionDark as AiAction.DoMove).move
            assertTrue(moveDark in MoveGenerator.generateAllMoves(stdDark, Army.BLUE))

            var stdOpen = JunqiEngine.createStandardGame(
                mode = GameMode.STANDARD_OPEN,
                opponentType = OpponentType.AI,
                aiDifficulty = diff,
                landmineRule = LandmineRule.MINE_SURVIVES,
                random = Random(9)
            )
            stdOpen = JunqiEngine.confirmSetup(stdOpen).copy(currentTurn = Army.BLUE)
            val openTracker = BeliefTracker(Army.BLUE)
            val actionOpen = JunqiAi.chooseAction(stdOpen, openTracker, emptyList(), Random(9))
            assertTrue("Expected DoMove in STANDARD_OPEN $diff", actionOpen is AiAction.DoMove)

            var flip = JunqiEngine.createFlipGame(
                opponentType = OpponentType.AI,
                aiDifficulty = diff,
                landmineRule = LandmineRule.MINE_SURVIVES,
                random = Random(11)
            )
            val firstFlipPos = MoveGenerator.generateFlipPositions(flip).first()
            flip = JunqiEngine.applyFlip(flip, firstFlipPos)
            val flipTracker = BeliefTracker(flip.currentTurn)
            val actionFlip = JunqiAi.chooseAction(flip, flipTracker, emptyList(), Random(11))
            assertNotNull("Expected action in FLIP $diff", actionFlip)
        }
    }

    @Test
    fun simulatedAiVsAiMatchesProgressCleanlyWithoutErrors() {
        // 1. Standard Dark 50-turn simulation
        var darkState = JunqiEngine.createStandardGame(
            mode = GameMode.STANDARD_DARK,
            opponentType = OpponentType.AI,
            aiDifficulty = AiDifficulty.HARD,
            landmineRule = LandmineRule.MINE_SURVIVES,
            random = Random(42)
        )
        darkState = JunqiEngine.confirmSetup(darkState)
        val redTracker = BeliefTracker(Army.RED)
        val blueTracker = BeliefTracker(Army.BLUE)

        for (step in 1..50) {
            if (darkState.phase != GamePhase.PLAYING) break
            val tracker = if (darkState.currentTurn == Army.RED) redTracker else blueTracker
            val action = JunqiAi.chooseAction(darkState, tracker, emptyList(), Random(step)) as? AiAction.DoMove
                ?: break
            val next = JunqiEngine.applyMove(darkState, action.move)
            next.lastEvent?.let { ev ->
                redTracker.onMoveObserved(darkState, action.move, ev, next)
                blueTracker.onMoveObserved(darkState, action.move, ev, next)
            }
            darkState = next
        }
        assertTrue(darkState.turnCount > 0)

        // 2. Flip mode 60-turn simulation
        var flipState = JunqiEngine.createFlipGame(
            opponentType = OpponentType.AI,
            aiDifficulty = AiDifficulty.MEDIUM,
            landmineRule = LandmineRule.MINE_SURVIVES,
            random = Random(99)
        )
        flipState = JunqiEngine.applyFlip(flipState, MoveGenerator.generateFlipPositions(flipState).first())
        val flipRedTracker = BeliefTracker(Army.RED)
        val flipBlueTracker = BeliefTracker(Army.BLUE)

        for (step in 1..60) {
            if (flipState.phase != GamePhase.PLAYING) break
            val tracker = if (flipState.currentTurn == Army.RED) flipRedTracker else flipBlueTracker
            val action = JunqiAi.chooseAction(flipState, tracker, emptyList(), Random(step)) ?: break
            flipState = when (action) {
                is AiAction.DoMove -> JunqiEngine.applyMove(flipState, action.move)
                is AiAction.DoFlip -> JunqiEngine.applyFlip(flipState, action.pos)
            }
        }
        assertEquals(50 - (flipState.eliminatedRed.size + flipState.eliminatedBlue.size), flipState.board.size)
    }
}
