package com.junqi.game.engine

import kotlin.math.abs
import kotlin.random.Random

sealed class AiAction {
    data class DoMove(val move: Move) : AiAction()
    data class DoFlip(val pos: BoardPos) : AiAction()
}

/**
 * Multi-difficulty offline AI supporting STANDARD_DARK (via honest BeliefTracker),
 * STANDARD_OPEN, and FLIP modes.
 */
object JunqiAi {

    fun chooseAction(
        state: GameState,
        beliefTracker: BeliefTracker,
        recentMoves: List<Pair<Int, BoardPos>> = emptyList(),
        random: Random = Random.Default
    ): AiAction? {
        if (state.phase != GamePhase.PLAYING) return null
        val aiArmy = state.currentTurn
        beliefTracker.ensureInitialized(state)

        return if (state.mode == GameMode.FLIP) {
            chooseFlipModeAction(state, aiArmy, recentMoves, random)
        } else {
            chooseStandardAction(state, aiArmy, beliefTracker, recentMoves, random)
        }
    }

    private fun chooseStandardAction(
        state: GameState,
        aiArmy: Army,
        beliefTracker: BeliefTracker,
        recentMoves: List<Pair<Int, BoardPos>>,
        random: Random
    ): AiAction? {
        val allMoves = MoveGenerator.generateAllMoves(state, aiArmy)
        if (allMoves.isEmpty()) return null

        val scored = allMoves.map { move ->
            val score = scoreStandardMove(state, aiArmy, move, beliefTracker, recentMoves)
            move to score
        }.sortedByDescending { it.second }

        val chosen = when (state.aiDifficulty) {
            AiDifficulty.EASY -> {
                val top = scored.take(5)
                val jittered = top.map { it.first to (it.second + random.nextDouble(-120.0, 120.0)) }
                jittered.maxBy { it.second }.first
            }
            AiDifficulty.MEDIUM -> {
                val topScore = scored.first().second
                val nearBest = scored.filter { it.second >= topScore - 25.0 }.take(3)
                nearBest[random.nextInt(nearBest.size)].first
            }
            AiDifficulty.HARD -> {
                // 2-ply lookahead over the top 12 candidates
                val candidates = scored.take(12)
                var bestMove = candidates.first().first
                var bestValue = Double.NEGATIVE_INFINITY
                for ((move, baseScore) in candidates) {
                    val replyPenalty = estimateWorstEnemyReply(state, aiArmy, move, beliefTracker)
                    val total = baseScore - 0.65 * replyPenalty
                    if (total > bestValue) {
                        bestValue = total
                        bestMove = move
                    }
                }
                bestMove
            }
        }
        return AiAction.DoMove(chosen)
    }

    private fun scoreStandardMove(
        state: GameState,
        aiArmy: Army,
        move: Move,
        beliefTracker: BeliefTracker,
        recentMoves: List<Pair<Int, BoardPos>>
    ): Double {
        val attacker = state.board[move.from] ?: return -10_000.0
        val defender = state.board[move.to]
        val enemyArmy = aiArmy.opponent()
        var score = 0.0

        // Anti-repetition penalty
        if (recentMoves.any { it.first == attacker.id && it.second == move.to }) {
            score -= 130.0
        }

        // Positional progress toward enemy HQs
        val enemyHqs = BoardTopology.hqPositions(enemyArmy)
        val revealedEnemyFlag = state.board.entries.firstOrNull { (_, p) ->
            p.army == enemyArmy && p.type == PieceType.FLAG && (state.mode != GameMode.STANDARD_DARK || p.isRevealedToOpponent)
        }?.key

        val targetGoal = revealedEnemyFlag ?: enemyHqs.minByOrNull { dist(move.to, it) } ?: BoardPos(0, 2)
        val distBefore = dist(move.from, targetGoal)
        val distAfter = dist(move.to, targetGoal)
        score += (distBefore - distAfter) * 18.0

        // Camp occupation & departure trade-offs
        if (BoardTopology.isCamp(move.to)) {
            score += if (attacker.type.rank >= 6) 58.0 else 38.0
        }
        if (BoardTopology.isCamp(move.from) && defender == null) {
            score -= 22.0
        }

        // Protect own Flag HQ perimeter
        val ownFlagPos = state.board.entries.firstOrNull { (_, p) -> p.army == aiArmy && p.type == PieceType.FLAG }?.key
        if (ownFlagPos != null && dist(move.from, ownFlagPos) <= 2 && defender == null) {
            score -= 14.0
        }

        // Keep Marshal and Bombs slightly conservative unless engaging high-value targets
        if (attacker.type == PieceType.MARSHAL && defender == null && state.turnCount < 10) {
            score -= 18.0
        }
        if (attacker.type == PieceType.BOMB && defender == null) {
            score -= 10.0
        }

        if (defender == null) {
            // Stepping near enemy back rows with Engineer or cheap probe
            if (move.to.row in BoardTopology.backTwoRows(enemyArmy) && attacker.type == PieceType.ENGINEER) {
                score += 65.0
            }
            if (revealedEnemyFlag != null && distAfter <= 1) {
                score += 180.0
            }
            // Check if moving onto an exposed square threatened by adjacent enemy
            if (state.aiDifficulty != AiDifficulty.EASY && !BoardTopology.isCamp(move.to)) {
                score -= immediateThreatPenalty(state, aiArmy, attacker, move.to, beliefTracker) * 0.35
            }
            return score
        }

        // Combat evaluation
        val distMap = beliefTracker.distribution(state, defender, move.to)
        var expectedCombat = 0.0
        for ((defType, prob) in distMap) {
            val outcome = CombatResolver.resolve(attacker.type, defType, state.landmineRule)
            val attackerVal = BeliefTracker.pieceBaseValue(attacker.type)
            val defenderVal = BeliefTracker.pieceBaseValue(defType)
            val delta = when (outcome) {
                CombatOutcome.CAPTURE_FLAG -> 120_000.0
                CombatOutcome.ATTACKER_WINS -> {
                    val mineBonus = if (defType == PieceType.LANDMINE && attacker.type == PieceType.ENGINEER) 260.0 else 0.0
                    defenderVal + 140.0 + mineBonus
                }
                CombatOutcome.DEFENDER_WINS -> -attackerVal - 140.0
                CombatOutcome.MUTUAL_DESTRUCTION -> {
                    val bombBonus = if (attacker.type == PieceType.BOMB && defType.rank >= 7) 260.0 else 0.0
                    (defenderVal - attackerVal) * 0.95 + bombBonus
                }
                CombatOutcome.MOVE_ONLY -> 0.0
            }
            expectedCombat += prob * delta
        }

        // Bonus for probing unmoved HQ pieces with low-rank scouts
        if (move.to in enemyHqs && attacker.type.rank in 1..4) {
            expectedCombat += 90.0
        }

        return score + expectedCombat
    }

    private fun estimateWorstEnemyReply(
        state: GameState,
        aiArmy: Army,
        aiMove: Move,
        beliefTracker: BeliefTracker
    ): Double {
        val enemyArmy = aiArmy.opponent()
        val attacker = state.board[aiMove.from] ?: return 0.0
        val defender = state.board[aiMove.to]

        // Immediate victory has no counter-reply penalty
        if (defender != null && defender.type == PieceType.FLAG &&
            (state.mode != GameMode.STANDARD_DARK || defender.isRevealedToOpponent)
        ) {
            return -50_000.0
        }

        val simBoard = state.board.toMutableMap()
        simBoard.remove(aiMove.from)
        var pieceAtDest: Piece? = attacker
        if (defender != null && (state.mode != GameMode.STANDARD_DARK || defender.isRevealedToOpponent)) {
            when (CombatResolver.resolve(attacker.type, defender.type, state.landmineRule)) {
                CombatOutcome.DEFENDER_WINS -> pieceAtDest = defender
                CombatOutcome.MUTUAL_DESTRUCTION -> pieceAtDest = null
                else -> Unit
            }
        }
        if (pieceAtDest != null) {
            simBoard[aiMove.to] = pieceAtDest
        } else {
            simBoard.remove(aiMove.to)
        }

        val simState = state.copy(board = simBoard, currentTurn = enemyArmy)
        val enemyMoves = MoveGenerator.generateAllMoves(simState, enemyArmy)
        if (enemyMoves.isEmpty()) return -20_000.0

        var maxEnemyGain = 0.0
        for (eMove in enemyMoves) {
            val target = simState.board[eMove.to] ?: continue
            if (target.army != aiArmy) continue
            val ePiece = simState.board[eMove.from] ?: continue
            val distMap = beliefTracker.distribution(state, ePiece, eMove.from)
            var gain = 0.0
            for ((eType, prob) in distMap) {
                val out = CombatResolver.resolve(eType, target.type, state.landmineRule)
                val targetVal = BeliefTracker.pieceBaseValue(target.type)
                val eVal = BeliefTracker.pieceBaseValue(eType)
                val g = when (out) {
                    CombatOutcome.CAPTURE_FLAG -> 100_000.0
                    CombatOutcome.ATTACKER_WINS -> targetVal + 60.0
                    CombatOutcome.MUTUAL_DESTRUCTION -> targetVal - eVal * 0.65
                    CombatOutcome.DEFENDER_WINS -> -eVal * 0.4
                    CombatOutcome.MOVE_ONLY -> 0.0
                }
                gain += prob * g
            }
            if (gain > maxEnemyGain) maxEnemyGain = gain
        }
        return maxEnemyGain
    }

    private fun immediateThreatPenalty(
        state: GameState,
        aiArmy: Army,
        piece: Piece,
        pos: BoardPos,
        beliefTracker: BeliefTracker
    ): Double {
        val enemyArmy = aiArmy.opponent()
        val neighbors = (BoardTopology.roadNeighbors[pos].orEmpty() + BoardTopology.railwayNeighbors[pos].orEmpty()).distinct()
        var threat = 0.0
        for (n in neighbors) {
            val neighborPiece = state.board[n] ?: continue
            if (neighborPiece.army != enemyArmy) continue
            val distMap = beliefTracker.distribution(state, neighborPiece, n)
            for ((eType, prob) in distMap) {
                if (!eType.movable) continue
                val out = CombatResolver.resolve(eType, piece.type, state.landmineRule)
                if (out == CombatOutcome.ATTACKER_WINS) {
                    threat += prob * BeliefTracker.pieceBaseValue(piece.type)
                }
            }
        }
        return threat
    }

    private fun chooseFlipModeAction(
        state: GameState,
        aiArmy: Army,
        recentMoves: List<Pair<Int, BoardPos>>,
        random: Random
    ): AiAction? {
        val flipPositions = MoveGenerator.generateFlipPositions(state)
        val moves = if (state.flipArmiesAssigned) MoveGenerator.generateAllMoves(state, aiArmy) else emptyList()

        val scoredMoves = moves.map { move ->
            move to scoreFlipModeMove(state, aiArmy, move, recentMoves)
        }.sortedByDescending { it.second }

        val bestFlipPos = if (flipPositions.isNotEmpty()) {
            flipPositions.maxByOrNull { pos ->
                var s = random.nextDouble(0.0, 8.0)
                val adjacentOwn = (BoardTopology.roadNeighbors[pos].orEmpty() + BoardTopology.railwayNeighbors[pos].orEmpty())
                    .count { n -> state.board[n]?.let { it.isFaceUp && it.army == aiArmy } == true }
                s += adjacentOwn * 10.0
                if (pos.row in 4..7) s += 6.0
                s
            }
        } else {
            null
        }

        val flipBaseline = when (state.aiDifficulty) {
            AiDifficulty.EASY -> 85.0
            AiDifficulty.MEDIUM -> 50.0
            AiDifficulty.HARD -> 42.0
        }

        val bestMove = scoredMoves.firstOrNull()
        if (bestMove != null && (bestFlipPos == null || bestMove.second >= flipBaseline)) {
            if (state.aiDifficulty == AiDifficulty.EASY && scoredMoves.size > 1 && random.nextDouble() < 0.35) {
                val pool = scoredMoves.take(3)
                return AiAction.DoMove(pool[random.nextInt(pool.size)].first)
            }
            return AiAction.DoMove(bestMove.first)
        }

        if (bestFlipPos != null) {
            return AiAction.DoFlip(bestFlipPos)
        }
        return bestMove?.let { AiAction.DoMove(it.first) }
    }

    private fun scoreFlipModeMove(
        state: GameState,
        aiArmy: Army,
        move: Move,
        recentMoves: List<Pair<Int, BoardPos>>
    ): Double {
        val attacker = state.board[move.from] ?: return -10_000.0
        val defender = state.board[move.to]
        val enemyArmy = aiArmy.opponent()
        var score = 0.0

        if (recentMoves.any { it.first == attacker.id && it.second == move.to }) {
            score -= 140.0
        }

        if (defender != null) {
            val outcome = CombatResolver.resolve(attacker.type, defender.type, state.landmineRule)
            val attVal = BeliefTracker.pieceBaseValue(attacker.type)
            val defVal = BeliefTracker.pieceBaseValue(defender.type)
            score += when (outcome) {
                CombatOutcome.CAPTURE_FLAG -> 120_000.0
                CombatOutcome.ATTACKER_WINS -> {
                    val mineBonus = if (defender.type == PieceType.LANDMINE) 420.0 else 0.0
                    defVal + 160.0 + mineBonus
                }
                CombatOutcome.MUTUAL_DESTRUCTION -> {
                    if (attacker.type == PieceType.BOMB && defender.type.rank >= 7) 360.0
                    else (defVal - attVal) + 30.0
                }
                CombatOutcome.DEFENDER_WINS -> -attVal - 400.0
                CombatOutcome.MOVE_ONLY -> 0.0
            }
            return score
        }

        // Empty move evaluation in Flip mode: escape threats, enter Camps, chase Mines/Flag
        if (BoardTopology.isCamp(move.to)) {
            score += 48.0
        }
        if (BoardTopology.isCamp(move.from)) {
            score -= 20.0
        }

        val currentThreat = isSquareThreatenedInFlip(state, aiArmy, attacker, move.from)
        val destThreat = if (BoardTopology.isCamp(move.to)) false else isSquareThreatenedInFlip(state, aiArmy, attacker, move.to)
        if (currentThreat && !destThreat) {
            score += BeliefTracker.pieceBaseValue(attacker.type) * 0.45 + 75.0
        } else if (!currentThreat && destThreat) {
            score -= BeliefTracker.pieceBaseValue(attacker.type) * 0.5 + 80.0
        }

        // Chase revealed enemy Landmine with Engineer or revealed Flag when mines == 0
        if (attacker.type == PieceType.ENGINEER) {
            val visibleMine = state.board.entries.firstOrNull { (_, p) ->
                p.army == enemyArmy && p.isFaceUp && p.type == PieceType.LANDMINE
            }?.key
            if (visibleMine != null) {
                score += (dist(move.from, visibleMine) - dist(move.to, visibleMine)) * 28.0
            }
        }
        if (MoveGenerator.canCaptureFlag(state, enemyArmy)) {
            val visibleFlag = state.board.entries.firstOrNull { (_, p) ->
                p.army == enemyArmy && p.isFaceUp && p.type == PieceType.FLAG
            }?.key
            if (visibleFlag != null) {
                score += (dist(move.from, visibleFlag) - dist(move.to, visibleFlag)) * 42.0
            }
        }

        return score
    }

    private fun isSquareThreatenedInFlip(
        state: GameState,
        aiArmy: Army,
        piece: Piece,
        pos: BoardPos
    ): Boolean {
        val enemyArmy = aiArmy.opponent()
        val adjacent = BoardTopology.roadNeighbors[pos].orEmpty() + BoardTopology.railwayNeighbors[pos].orEmpty()
        for (n in adjacent) {
            val enemy = state.board[n] ?: continue
            if (enemy.army == enemyArmy && enemy.isFaceUp && enemy.type.movable) {
                if (CombatResolver.resolve(enemy.type, piece.type, state.landmineRule) == CombatOutcome.ATTACKER_WINS) {
                    return true
                }
            }
        }
        return false
    }

    private fun dist(a: BoardPos, b: BoardPos): Int = abs(a.row - b.row) + abs(a.col - b.col)
}
