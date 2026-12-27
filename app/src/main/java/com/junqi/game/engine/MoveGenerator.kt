package com.junqi.game.engine

/**
 * Generates all legal moves and flip positions according to official Junqi rules.
 */
object MoveGenerator {

    fun remainingLandmines(state: GameState, army: Army): Int =
        state.board.values.count { it.army == army && it.type == PieceType.LANDMINE }

    fun canCaptureFlag(state: GameState, targetArmy: Army): Boolean {
        if (state.mode != GameMode.FLIP) return true
        return remainingLandmines(state, targetArmy) == 0
    }

    fun generateMovesForPiece(state: GameState, from: BoardPos): List<Move> {
        if (state.phase != GamePhase.PLAYING) return emptyList()
        val piece = state.board[from] ?: return emptyList()
        if (!piece.isFaceUp || !piece.type.movable) return emptyList()
        // In standard modes, pieces inside Headquarters are immobilized
        if (state.mode != GameMode.FLIP && BoardTopology.isHeadquarters(from)) return emptyList()

        val enemyMinesRemaining = if (state.mode == GameMode.FLIP) {
            remainingLandmines(state, piece.army.opponent())
        } else {
            0
        }

        fun canAttack(target: Piece, targetPos: BoardPos): Boolean {
            if (!target.isFaceUp) return false
            if (target.army == piece.army) return false
            if (BoardTopology.isCamp(targetPos)) return false
            if (state.mode == GameMode.FLIP && target.type == PieceType.FLAG && enemyMinesRemaining > 0) {
                return false
            }
            return true
        }

        val moves = mutableListOf<Move>()
        val seenTargets = mutableSetOf<BoardPos>()

        // 1. Highway / Road single-step moves (including Camp diagonals)
        for (next in BoardTopology.roadNeighbors[from].orEmpty()) {
            val occupant = state.board[next]
            if (occupant == null || canAttack(occupant, next)) {
                if (seenTargets.add(next)) {
                    moves.add(Move(from, next, listOf(from, next)))
                }
            }
        }

        // 2. Railway moves
        if (BoardTopology.railwayNeighbors[from].orEmpty().isNotEmpty()) {
            if (piece.type == PieceType.ENGINEER) {
                // Engineer can traverse any number of empty railway stations and turn corners via BFS
                val visited = mutableSetOf(from)
                val parent = mutableMapOf<BoardPos, BoardPos>()
                val queue = ArrayDeque<BoardPos>()
                queue.add(from)

                while (queue.isNotEmpty()) {
                    val curr = queue.removeFirst()
                    for (next in BoardTopology.railwayNeighbors[curr].orEmpty()) {
                        if (!visited.add(next)) continue
                        parent[next] = curr
                        val occupant = state.board[next]
                        if (occupant == null) {
                            if (seenTargets.add(next)) {
                                moves.add(Move(from, next, reconstructPath(from, next, parent)))
                            }
                            queue.add(next)
                        } else if (canAttack(occupant, next)) {
                            if (seenTargets.add(next)) {
                                moves.add(Move(from, next, reconstructPath(from, next, parent)))
                            }
                        }
                    }
                }
            } else {
                // Non-engineer moves strictly in straight cardinal lines along railways
                val directions = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
                for ((dr, dc) in directions) {
                    var curr = from
                    val path = mutableListOf(from)
                    while (true) {
                        val next = BoardPos(curr.row + dr, curr.col + dc)
                        if (!next.isValid || !BoardTopology.isRailwayEdge(curr, next)) break
                        path.add(next)
                        val occupant = state.board[next]
                        if (occupant == null) {
                            if (seenTargets.add(next)) {
                                moves.add(Move(from, next, path.toList()))
                            }
                            curr = next
                        } else {
                            if (canAttack(occupant, next) && seenTargets.add(next)) {
                                moves.add(Move(from, next, path.toList()))
                            }
                            break
                        }
                    }
                }
            }
        }

        return moves
    }

    fun generateAllMoves(state: GameState, army: Army): List<Move> {
        if (state.phase != GamePhase.PLAYING) return emptyList()
        val result = mutableListOf<Move>()
        for ((pos, piece) in state.board) {
            if (piece.army == army && piece.isFaceUp && piece.type.movable) {
                result.addAll(generateMovesForPiece(state, pos))
            }
        }
        return result
    }

    fun generateFlipPositions(state: GameState): List<BoardPos> {
        if (state.mode != GameMode.FLIP || state.phase != GamePhase.PLAYING) return emptyList()
        return state.board.entries
            .filter { !it.value.isFaceUp }
            .map { it.key }
    }

    private fun reconstructPath(
        start: BoardPos,
        end: BoardPos,
        parent: Map<BoardPos, BoardPos>
    ): List<BoardPos> {
        val reversed = mutableListOf<BoardPos>()
        var curr: BoardPos? = end
        while (curr != null) {
            reversed.add(curr)
            if (curr == start) break
            curr = parent[curr]
        }
        return reversed.asReversed()
    }
}
