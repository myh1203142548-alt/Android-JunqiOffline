package com.junqi.game.engine

import kotlin.random.Random

enum class PresetFormation(val displayName: String, val description: String) {
    BALANCED("均衡防御阵", "左右均衡布防，主将坐镇中路支援，工兵翼侧待命"),
    BLITZ("闪电突击阵", "司令军长前压铁路线，抢占前线行营先发制人"),
    FORTRESS("铁桶固守阵", "高阶将领护卫双炸弹与三角雷阵，层层阻击"),
    DECOY("迷惑诱敌阵", "真假大本营虚实结合，精锐伏击侧翼通道")
}

/**
 * Validates setup placements and generates preset / random legal formations.
 */
object SetupFormations {

    /**
     * Returns null if placing [type] at [pos] for [army] is valid, or an error string otherwise.
     */
    fun validatePlacement(army: Army, pos: BoardPos, type: PieceType): String? {
        if (!pos.isValid || !BoardTopology.isTerritory(pos, army)) {
            return "棋子只能布置在己方阵地"
        }
        if (BoardTopology.isCamp(pos)) {
            return "布阵阶段行营内不能放置棋子"
        }
        return when (type) {
            PieceType.FLAG -> if (pos in BoardTopology.hqPositions(army)) null else "军旗必须放置在大本营"
            PieceType.LANDMINE -> if (pos.row in BoardTopology.backTwoRows(army)) null else "地雷只能放置在最后两排"
            PieceType.BOMB -> if (pos.row != BoardTopology.frontRow(army)) null else "炸弹不能放置在第一排"
            else -> null
        }
    }

    fun canSwapSetup(
        army: Army,
        posA: BoardPos,
        typeA: PieceType,
        posB: BoardPos,
        typeB: PieceType
    ): String? {
        validatePlacement(army, posB, typeA)?.let { return it }
        validatePlacement(army, posA, typeB)?.let { return it }
        return null
    }

    fun validateFullSetup(army: Army, layout: Map<BoardPos, PieceType>): String? {
        val expectedPositions = BoardTopology.setupPositions(army).toSet()
        if (layout.size != expectedPositions.size || layout.keys != expectedPositions) {
            return "阵型棋子数量或位置不完整（需25枚棋子）"
        }

        val counts = layout.values.groupingBy { it }.eachCount()
        for (type in PieceType.entries) {
            if (counts[type] != type.countPerArmy) {
                return "${type.displayName}数量不正确（应为${type.countPerArmy}枚）"
            }
        }

        for ((pos, type) in layout) {
            validatePlacement(army, pos, type)?.let { return it }
        }
        return null
    }

    fun presetLayout(preset: PresetFormation, army: Army): Map<BoardPos, PieceType> {
        val redLayout = when (preset) {
            PresetFormation.BALANCED -> redBalancedLayout()
            PresetFormation.BLITZ -> redBlitzLayout()
            PresetFormation.FORTRESS -> redFortressLayout()
            PresetFormation.DECOY -> redDecoyLayout()
        }
        return if (army == Army.RED) {
            redLayout
        } else {
            redLayout.entries.associate { (pos, type) ->
                BoardPos(BoardTopology.ROWS - 1 - pos.row, BoardTopology.COLS - 1 - pos.col) to type
            }
        }
    }

    fun randomLegalLayout(army: Army, random: Random = Random.Default): Map<BoardPos, PieceType> {
        val result = mutableMapOf<BoardPos, PieceType>()
        val hqs = BoardTopology.hqPositions(army).toList()
        val flagPos = hqs[random.nextInt(hqs.size)]
        result[flagPos] = PieceType.FLAG

        val availableBackTwo = BoardTopology.setupPositions(army)
            .filter { it.row in BoardTopology.backTwoRows(army) && it != flagPos }
            .shuffled(random)
        for (i in 0 until PieceType.LANDMINE.countPerArmy) {
            result[availableBackTwo[i]] = PieceType.LANDMINE
        }

        val frontRow = BoardTopology.frontRow(army)
        val availableForBomb = BoardTopology.setupPositions(army)
            .filter { it !in result && it.row != frontRow }
            .shuffled(random)
        for (i in 0 until PieceType.BOMB.countPerArmy) {
            result[availableForBomb[i]] = PieceType.BOMB
        }

        val remainingPositions = BoardTopology.setupPositions(army)
            .filter { it !in result }
            .shuffled(random)
        val remainingPieces = PieceType.fullRoster
            .filter { it != PieceType.FLAG && it != PieceType.LANDMINE && it != PieceType.BOMB }
            .shuffled(random)

        for (i in remainingPositions.indices) {
            result[remainingPositions[i]] = remainingPieces[i]
        }
        return result
    }

    private fun redBalancedLayout(): Map<BoardPos, PieceType> = mapOf(
        // Row 6 (Frontline)
        BoardPos(6, 0) to PieceType.DIVISION,
        BoardPos(6, 1) to PieceType.PLATOON,
        BoardPos(6, 2) to PieceType.COMPANY,
        BoardPos(6, 3) to PieceType.PLATOON,
        BoardPos(6, 4) to PieceType.BRIGADE,
        // Row 7 (cols 0, 2, 4)
        BoardPos(7, 0) to PieceType.MARSHAL,
        BoardPos(7, 2) to PieceType.BOMB,
        BoardPos(7, 4) to PieceType.GENERAL,
        // Row 8 (cols 0, 1, 3, 4)
        BoardPos(8, 0) to PieceType.ENGINEER,
        BoardPos(8, 1) to PieceType.REGIMENT,
        BoardPos(8, 3) to PieceType.BATTALION,
        BoardPos(8, 4) to PieceType.DIVISION,
        // Row 9 (cols 0, 2, 4)
        BoardPos(9, 0) to PieceType.BOMB,
        BoardPos(9, 2) to PieceType.REGIMENT,
        BoardPos(9, 4) to PieceType.ENGINEER,
        // Row 10 (Back-2)
        BoardPos(10, 0) to PieceType.BRIGADE,
        BoardPos(10, 1) to PieceType.LANDMINE,
        BoardPos(10, 2) to PieceType.BATTALION,
        BoardPos(10, 3) to PieceType.LANDMINE,
        BoardPos(10, 4) to PieceType.COMPANY,
        // Row 11 (HQ row)
        BoardPos(11, 0) to PieceType.ENGINEER,
        BoardPos(11, 1) to PieceType.FLAG,
        BoardPos(11, 2) to PieceType.LANDMINE,
        BoardPos(11, 3) to PieceType.COMPANY,
        BoardPos(11, 4) to PieceType.PLATOON
    )

    private fun redBlitzLayout(): Map<BoardPos, PieceType> = mapOf(
        // Row 6 (Frontline)
        BoardPos(6, 0) to PieceType.MARSHAL,
        BoardPos(6, 1) to PieceType.COMPANY,
        BoardPos(6, 2) to PieceType.BRIGADE,
        BoardPos(6, 3) to PieceType.PLATOON,
        BoardPos(6, 4) to PieceType.GENERAL,
        // Row 7
        BoardPos(7, 0) to PieceType.BOMB,
        BoardPos(7, 2) to PieceType.DIVISION,
        BoardPos(7, 4) to PieceType.ENGINEER,
        // Row 8
        BoardPos(8, 0) to PieceType.DIVISION,
        BoardPos(8, 1) to PieceType.REGIMENT,
        BoardPos(8, 3) to PieceType.REGIMENT,
        BoardPos(8, 4) to PieceType.BOMB,
        // Row 9
        BoardPos(9, 0) to PieceType.ENGINEER,
        BoardPos(9, 2) to PieceType.BATTALION,
        BoardPos(9, 4) to PieceType.BRIGADE,
        // Row 10
        BoardPos(10, 0) to PieceType.BATTALION,
        BoardPos(10, 1) to PieceType.COMPANY,
        BoardPos(10, 2) to PieceType.LANDMINE,
        BoardPos(10, 3) to PieceType.LANDMINE,
        BoardPos(10, 4) to PieceType.PLATOON,
        // Row 11
        BoardPos(11, 0) to PieceType.PLATOON,
        BoardPos(11, 1) to PieceType.COMPANY,
        BoardPos(11, 2) to PieceType.ENGINEER,
        BoardPos(11, 3) to PieceType.FLAG,
        BoardPos(11, 4) to PieceType.LANDMINE
    )

    private fun redFortressLayout(): Map<BoardPos, PieceType> = mapOf(
        // Row 6 (Frontline)
        BoardPos(6, 0) to PieceType.COMPANY,
        BoardPos(6, 1) to PieceType.PLATOON,
        BoardPos(6, 2) to PieceType.PLATOON,
        BoardPos(6, 3) to PieceType.COMPANY,
        BoardPos(6, 4) to PieceType.REGIMENT,
        // Row 7
        BoardPos(7, 0) to PieceType.BRIGADE,
        BoardPos(7, 2) to PieceType.BATTALION,
        BoardPos(7, 4) to PieceType.DIVISION,
        // Row 8
        BoardPos(8, 0) to PieceType.MARSHAL,
        BoardPos(8, 1) to PieceType.BOMB,
        BoardPos(8, 3) to PieceType.BOMB,
        BoardPos(8, 4) to PieceType.GENERAL,
        // Row 9
        BoardPos(9, 0) to PieceType.DIVISION,
        BoardPos(9, 2) to PieceType.BRIGADE,
        BoardPos(9, 4) to PieceType.REGIMENT,
        // Row 10
        BoardPos(10, 0) to PieceType.LANDMINE,
        BoardPos(10, 1) to PieceType.ENGINEER,
        BoardPos(10, 2) to PieceType.LANDMINE,
        BoardPos(10, 3) to PieceType.ENGINEER,
        BoardPos(10, 4) to PieceType.BATTALION,
        // Row 11
        BoardPos(11, 0) to PieceType.LANDMINE,
        BoardPos(11, 1) to PieceType.FLAG,
        BoardPos(11, 2) to PieceType.COMPANY,
        BoardPos(11, 3) to PieceType.ENGINEER,
        BoardPos(11, 4) to PieceType.PLATOON
    )

    private fun redDecoyLayout(): Map<BoardPos, PieceType> = mapOf(
        // Row 6 (Frontline)
        BoardPos(6, 0) to PieceType.ENGINEER,
        BoardPos(6, 1) to PieceType.COMPANY,
        BoardPos(6, 2) to PieceType.PLATOON,
        BoardPos(6, 3) to PieceType.COMPANY,
        BoardPos(6, 4) to PieceType.DIVISION,
        // Row 7
        BoardPos(7, 0) to PieceType.BATTALION,
        BoardPos(7, 2) to PieceType.MARSHAL,
        BoardPos(7, 4) to PieceType.BOMB,
        // Row 8
        BoardPos(8, 0) to PieceType.GENERAL,
        BoardPos(8, 1) to PieceType.BRIGADE,
        BoardPos(8, 3) to PieceType.REGIMENT,
        BoardPos(8, 4) to PieceType.BRIGADE,
        // Row 9
        BoardPos(9, 0) to PieceType.BOMB,
        BoardPos(9, 2) to PieceType.DIVISION,
        BoardPos(9, 4) to PieceType.ENGINEER,
        // Row 10
        BoardPos(10, 0) to PieceType.PLATOON,
        BoardPos(10, 1) to PieceType.LANDMINE,
        BoardPos(10, 2) to PieceType.REGIMENT,
        BoardPos(10, 3) to PieceType.LANDMINE,
        BoardPos(10, 4) to PieceType.BATTALION,
        // Row 11
        BoardPos(11, 0) to PieceType.COMPANY,
        BoardPos(11, 1) to PieceType.PLATOON,
        BoardPos(11, 2) to PieceType.ENGINEER,
        BoardPos(11, 3) to PieceType.FLAG,
        BoardPos(11, 4) to PieceType.LANDMINE
    )
}
