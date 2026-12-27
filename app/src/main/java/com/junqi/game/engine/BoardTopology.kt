package com.junqi.game.engine

/**
 * Exact 12x5 Junqi (陆战棋) board topology:
 * - 60 stations total (rows 0..11, cols 0..4)
 * - 4 Headquarters (大本营), 10 Camps (行营), 46 normal Stations (兵站)
 * - Mountain boundaries (山界) block (5,1)-(6,1) and (5,3)-(6,3)
 * - Railways along rows 1, 5, 6, 10, cols 0 & 4 (rows 1..10), and center frontline (5,2)-(6,2)
 * - Highways/roads on all remaining orthogonal edges within each half and 4 diagonals of each Camp
 */
object BoardTopology {
    const val ROWS = 12
    const val COLS = 5
    const val MAX_NO_COMBAT_HALF_MOVES = 100 // 50 full rounds without combat/flip -> Draw

    val allPositions: List<BoardPos> = buildList {
        for (r in 0 until ROWS) {
            for (c in 0 until COLS) {
                add(BoardPos(r, c))
            }
        }
    }

    val blueHeadquarters: Set<BoardPos> = setOf(
        BoardPos(0, 1),
        BoardPos(0, 3)
    )

    val redHeadquarters: Set<BoardPos> = setOf(
        BoardPos(11, 1),
        BoardPos(11, 3)
    )

    val headquarters: Set<BoardPos> = blueHeadquarters + redHeadquarters

    val blueCamps: Set<BoardPos> = setOf(
        BoardPos(2, 1),
        BoardPos(2, 3),
        BoardPos(3, 2),
        BoardPos(4, 1),
        BoardPos(4, 3)
    )

    val redCamps: Set<BoardPos> = setOf(
        BoardPos(7, 1),
        BoardPos(7, 3),
        BoardPos(8, 2),
        BoardPos(9, 1),
        BoardPos(9, 3)
    )

    val camps: Set<BoardPos> = blueCamps + redCamps

    /** Mountain barriers between row 5 and row 6 at cols 1 and 3. */
    val mountainBlockedPairs: Set<Pair<BoardPos, BoardPos>> = setOf(
        BoardPos(5, 1) to BoardPos(6, 1),
        BoardPos(6, 1) to BoardPos(5, 1),
        BoardPos(5, 3) to BoardPos(6, 3),
        BoardPos(6, 3) to BoardPos(5, 3)
    )

    val railwayNeighbors: Map<BoardPos, List<BoardPos>>
    val roadNeighbors: Map<BoardPos, List<BoardPos>>

    private val railwayEdgeSet: Set<Pair<BoardPos, BoardPos>>
    private val roadEdgeSet: Set<Pair<BoardPos, BoardPos>>

    init {
        val railMap = allPositions.associateWith { mutableSetOf<BoardPos>() }
        val railEdges = mutableSetOf<Pair<BoardPos, BoardPos>>()

        fun addRailEdge(a: BoardPos, b: BoardPos) {
            railMap.getValue(a).add(b)
            railMap.getValue(b).add(a)
            railEdges.add(a to b)
            railEdges.add(b to a)
        }

        // Horizontal railways on rows 1, 5, 6, 10 across cols 0..4
        for (row in listOf(1, 5, 6, 10)) {
            for (col in 0 until COLS - 1) {
                addRailEdge(BoardPos(row, col), BoardPos(row, col + 1))
            }
        }

        // Vertical railways on outer columns 0 and 4 across rows 1..10 (includes frontline crossings)
        for (col in listOf(0, 4)) {
            for (row in 1 until 10) {
                addRailEdge(BoardPos(row, col), BoardPos(row + 1, col))
            }
        }

        // Center frontline railway bridge (5,2) <-> (6,2) ONLY
        addRailEdge(BoardPos(5, 2), BoardPos(6, 2))

        val roadMap = allPositions.associateWith { mutableSetOf<BoardPos>() }
        val roadEdges = mutableSetOf<Pair<BoardPos, BoardPos>>()

        fun addRoadEdge(a: BoardPos, b: BoardPos) {
            if ((a to b) in railEdges || (a to b) in mountainBlockedPairs) return
            roadMap.getValue(a).add(b)
            roadMap.getValue(b).add(a)
            roadEdges.add(a to b)
            roadEdges.add(b to a)
        }

        // Orthogonal road connections within Blue half (rows 0..5) and Red half (rows 6..11)
        for (row in 0 until ROWS) {
            for (col in 0 until COLS) {
                val p = BoardPos(row, col)
                if (col + 1 < COLS) {
                    addRoadEdge(p, BoardPos(row, col + 1))
                }
                if (row + 1 < ROWS) {
                    // Never connect row 5 -> row 6 by road (frontline crossings are either railways or mountains)
                    if (row != 5) {
                        addRoadEdge(p, BoardPos(row + 1, col))
                    }
                }
            }
        }

        // Diagonal road connections radiating from all 10 Camps
        val diagOffsets = listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)
        for (camp in camps) {
            for ((dr, dc) in diagOffsets) {
                val neighbor = BoardPos(camp.row + dr, camp.col + dc)
                if (neighbor.isValid) {
                    addRoadEdge(camp, neighbor)
                }
            }
        }

        railwayNeighbors = railMap.mapValues { (_, set) -> set.toList() }
        roadNeighbors = roadMap.mapValues { (_, set) -> set.toList() }
        railwayEdgeSet = railEdges
        roadEdgeSet = roadEdges
    }

    fun nodeType(pos: BoardPos): NodeType = when (pos) {
        in headquarters -> NodeType.HEADQUARTERS
        in camps -> NodeType.CAMP
        else -> NodeType.STATION
    }

    fun isCamp(pos: BoardPos): Boolean = pos in camps

    fun isHeadquarters(pos: BoardPos): Boolean = pos in headquarters

    fun isTerritory(pos: BoardPos, army: Army): Boolean = when (army) {
        Army.BLUE -> pos.row in 0..5
        Army.RED -> pos.row in 6..11
    }

    fun hqPositions(army: Army): Set<BoardPos> = when (army) {
        Army.BLUE -> blueHeadquarters
        Army.RED -> redHeadquarters
    }

    fun backTwoRows(army: Army): IntRange = when (army) {
        Army.BLUE -> 0..1
        Army.RED -> 10..11
    }

    fun frontRow(army: Army): Int = when (army) {
        Army.BLUE -> 5
        Army.RED -> 6
    }

    /** The 25 valid non-camp positions in an army's home half for piece setup. */
    fun setupPositions(army: Army): List<BoardPos> =
        allPositions.filter { isTerritory(it, army) && !isCamp(it) }

    fun isRailwayEdge(a: BoardPos, b: BoardPos): Boolean = (a to b) in railwayEdgeSet

    fun isRoadEdge(a: BoardPos, b: BoardPos): Boolean = (a to b) in roadEdgeSet

    fun isMountainBlocked(a: BoardPos, b: BoardPos): Boolean = (a to b) in mountainBlockedPairs
}
