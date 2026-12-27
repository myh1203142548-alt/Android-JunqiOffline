package com.junqi.game.engine

/**
 * Tracks public-information constraints on opponent pieces in STANDARD_DARK mode
 * without ever peeking at hidden enemy ranks.
 */
class BeliefTracker(val aiArmy: Army) {

    private val enemyArmy: Army = aiArmy.opponent()
    private val beliefs = mutableMapOf<Int, MutableSet<PieceType>>()
    private val hasMovedIds = mutableSetOf<Int>()
    private val initialPositions = mutableMapOf<Int, BoardPos>()
    private var initialized = false

    fun reset() {
        beliefs.clear()
        hasMovedIds.clear()
        initialPositions.clear()
        initialized = false
    }

    fun ensureInitialized(state: GameState) {
        if (initialized) {
            syncPublicFacts(state)
            return
        }
        initialized = true
        val enemyMarshalDead = if (enemyArmy == Army.RED) !state.redMarshalAlive else !state.blueMarshalAlive
        val backRows = BoardTopology.backTwoRows(enemyArmy)
        val frontRow = BoardTopology.frontRow(enemyArmy)
        val hqs = BoardTopology.hqPositions(enemyArmy)

        for ((pos, piece) in state.board) {
            if (piece.army != enemyArmy) continue
            initialPositions[piece.id] = pos
            if (piece.isRevealedToOpponent || state.mode != GameMode.STANDARD_DARK) {
                beliefs[piece.id] = mutableSetOf(piece.type)
                continue
            }

            val candidates = PieceType.entries.toMutableSet()
            if (enemyMarshalDead) {
                candidates.remove(PieceType.MARSHAL)
            }
            if (state.turnCount == 0) {
                // At the start of battle, positional placement rules strictly constrain enemy pieces
                if (pos !in hqs) candidates.remove(PieceType.FLAG)
                if (pos.row !in backRows) candidates.remove(PieceType.LANDMINE)
                if (pos.row == frontRow) candidates.remove(PieceType.BOMB)
            } else {
                // Loaded mid-game: if outside HQ, cannot be Flag; if outside back two rows, cannot be Landmine
                if (pos !in hqs) candidates.remove(PieceType.FLAG)
                if (pos.row !in backRows) candidates.remove(PieceType.LANDMINE)
                if (BoardTopology.isCamp(pos)) {
                    candidates.remove(PieceType.FLAG)
                    candidates.remove(PieceType.LANDMINE)
                    hasMovedIds.add(piece.id)
                }
            }
            beliefs[piece.id] = candidates
        }
    }

    fun onMoveObserved(beforeState: GameState, move: Move, event: CombatEvent, afterState: GameState) {
        ensureInitialized(beforeState)

        val attacker = beforeState.board[move.from]
        val defender = beforeState.board[move.to]

        if (attacker != null && attacker.army == enemyArmy) {
            hasMovedIds.add(attacker.id)
            val set = beliefs.getOrPut(attacker.id) { PieceType.entries.toMutableSet() }
            set.remove(PieceType.FLAG)
            set.remove(PieceType.LANDMINE)

            if (isRailwayCornerPath(move.path)) {
                set.clear()
                set.add(PieceType.ENGINEER)
            }

            // If defender belongs to AI, AI knows exact defender.type!
            if (defender != null && defender.army == aiArmy) {
                when (event.outcome) {
                    CombatOutcome.ATTACKER_WINS -> {
                        if (defender.type == PieceType.LANDMINE) {
                            set.clear()
                            set.add(PieceType.ENGINEER)
                        } else {
                            set.remove(PieceType.BOMB)
                            set.removeAll { it.rank <= defender.type.rank }
                        }
                    }
                    CombatOutcome.MUTUAL_DESTRUCTION -> {
                        if (defender.type == PieceType.LANDMINE) {
                            set.remove(PieceType.ENGINEER)
                        } else if (defender.type != PieceType.BOMB) {
                            set.retainAll { it == PieceType.BOMB || it.rank == defender.type.rank }
                        }
                    }
                    else -> Unit
                }
            }
        }

        if (defender != null && defender.army == enemyArmy && attacker != null && attacker.army == aiArmy) {
            val set = beliefs.getOrPut(defender.id) { PieceType.entries.toMutableSet() }
            when (event.outcome) {
                CombatOutcome.DEFENDER_WINS -> {
                    set.remove(PieceType.FLAG)
                    set.remove(PieceType.BOMB)
                    if (attacker.type == PieceType.ENGINEER) {
                        set.remove(PieceType.LANDMINE)
                        set.removeAll { it.rank <= PieceType.ENGINEER.rank }
                    } else {
                        val couldBeMine = beforeState.landmineRule == LandmineRule.MINE_SURVIVES &&
                            defender.id !in hasMovedIds &&
                            move.to.row in BoardTopology.backTwoRows(enemyArmy)
                        set.removeAll { candidate ->
                            if (candidate == PieceType.LANDMINE) !couldBeMine
                            else candidate.rank <= attacker.type.rank
                        }
                    }
                }
                CombatOutcome.MUTUAL_DESTRUCTION -> {
                    if (attacker.type != PieceType.BOMB) {
                        val couldBeMine = beforeState.landmineRule == LandmineRule.MUTUAL_DESTRUCTION &&
                            attacker.type != PieceType.ENGINEER &&
                            defender.id !in hasMovedIds &&
                            move.to.row in BoardTopology.backTwoRows(enemyArmy)
                        set.retainAll { candidate ->
                            candidate == PieceType.BOMB ||
                                candidate.rank == attacker.type.rank ||
                                (couldBeMine && candidate == PieceType.LANDMINE)
                        }
                    }
                }
                else -> Unit
            }
        }

        syncPublicFacts(afterState)
    }

    private fun syncPublicFacts(state: GameState) {
        val enemyMarshalDead = if (enemyArmy == Army.RED) !state.redMarshalAlive else !state.blueMarshalAlive
        var knownFlagId: Int? = null
        for ((pos, piece) in state.board) {
            if (piece.army != enemyArmy) continue
            if (piece.isRevealedToOpponent || state.mode != GameMode.STANDARD_DARK) {
                beliefs[piece.id] = mutableSetOf(piece.type)
                if (piece.type == PieceType.FLAG) knownFlagId = piece.id
            } else {
                val set = beliefs.getOrPut(piece.id) { PieceType.entries.toMutableSet() }
                if (enemyMarshalDead) {
                    set.remove(PieceType.MARSHAL)
                }
                if (pos !in BoardTopology.hqPositions(enemyArmy)) {
                    set.remove(PieceType.FLAG)
                }
                if (set.isEmpty()) {
                    set.addAll(PieceType.entries.filter { it != PieceType.FLAG && it != PieceType.LANDMINE })
                }
            }
        }
        if (knownFlagId != null) {
            for ((id, set) in beliefs) {
                if (id != knownFlagId) set.remove(PieceType.FLAG)
            }
        }
    }

    fun possibleTypes(state: GameState, piece: Piece, pos: BoardPos): Set<PieceType> {
        if (piece.army != enemyArmy) return setOf(piece.type)
        if (state.mode != GameMode.STANDARD_DARK || piece.isRevealedToOpponent) {
            return setOf(piece.type)
        }
        ensureInitialized(state)
        val set = beliefs[piece.id]
        if (set.isNullOrEmpty()) {
            return if (pos in BoardTopology.hqPositions(enemyArmy)) {
                setOf(PieceType.FLAG, PieceType.LANDMINE, PieceType.COMPANY, PieceType.PLATOON)
            } else {
                setOf(PieceType.REGIMENT, PieceType.BATTALION, PieceType.COMPANY, PieceType.PLATOON, PieceType.ENGINEER)
            }
        }
        return set
    }

    fun distribution(state: GameState, piece: Piece, pos: BoardPos): Map<PieceType, Double> {
        val candidates = possibleTypes(state, piece, pos)
        if (candidates.size == 1) return mapOf(candidates.first() to 1.0)

        val weights = mutableMapOf<PieceType, Double>()
        for (type in candidates) {
            var w = type.countPerArmy.toDouble()
            if (pos in BoardTopology.hqPositions(enemyArmy) && type == PieceType.FLAG) {
                w *= 4.5
            }
            if (pos.row in BoardTopology.backTwoRows(enemyArmy) && type == PieceType.LANDMINE && piece.id !in hasMovedIds) {
                w *= 1.8
            }
            if (piece.id in hasMovedIds && type == PieceType.BOMB) {
                w *= 0.85
            }
            weights[type] = w
        }
        val total = weights.values.sum().coerceAtLeast(1e-6)
        return weights.mapValues { it.value / total }
    }

    fun expectedValue(state: GameState, piece: Piece, pos: BoardPos): Double {
        val dist = distribution(state, piece, pos)
        return dist.entries.sumOf { (type, p) -> p * pieceBaseValue(type) }
    }

    private fun isRailwayCornerPath(path: List<BoardPos>): Boolean {
        if (path.size < 3) return false
        var hasRowChange = false
        var hasColChange = false
        for (i in 0 until path.size - 1) {
            val a = path[i]
            val b = path[i + 1]
            if (!BoardTopology.isRailwayEdge(a, b)) return false
            if (a.row != b.row) hasRowChange = true
            if (a.col != b.col) hasColChange = true
        }
        return hasRowChange && hasColChange
    }

    companion object {
        fun pieceBaseValue(type: PieceType): Double = when (type) {
            PieceType.FLAG -> 100_000.0
            PieceType.MARSHAL -> 920.0
            PieceType.GENERAL -> 720.0
            PieceType.BOMB -> 560.0
            PieceType.DIVISION -> 490.0
            PieceType.BRIGADE -> 370.0
            PieceType.REGIMENT -> 280.0
            PieceType.ENGINEER -> 260.0
            PieceType.BATTALION -> 210.0
            PieceType.LANDMINE -> 190.0
            PieceType.COMPANY -> 130.0
            PieceType.PLATOON -> 80.0
        }
    }
}
