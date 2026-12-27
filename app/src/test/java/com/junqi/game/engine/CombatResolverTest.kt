package com.junqi.game.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class CombatResolverTest {

    @Test
    fun rankHierarchyMatchesOfficialOrder() {
        val ordered = listOf(
            PieceType.MARSHAL,
            PieceType.GENERAL,
            PieceType.DIVISION,
            PieceType.BRIGADE,
            PieceType.REGIMENT,
            PieceType.BATTALION,
            PieceType.COMPANY,
            PieceType.PLATOON,
            PieceType.ENGINEER
        )
        for (i in ordered.indices) {
            assertEquals(CombatOutcome.MUTUAL_DESTRUCTION, CombatResolver.resolve(ordered[i], ordered[i]))
            for (j in i + 1 until ordered.size) {
                assertEquals(CombatOutcome.ATTACKER_WINS, CombatResolver.resolve(ordered[i], ordered[j]))
                assertEquals(CombatOutcome.DEFENDER_WINS, CombatResolver.resolve(ordered[j], ordered[i]))
            }
        }
    }

    @Test
    fun bombDestroysEverythingExceptCapturingFlag() {
        for (type in PieceType.entries) {
            if (type == PieceType.FLAG) {
                assertEquals(CombatOutcome.CAPTURE_FLAG, CombatResolver.resolve(PieceType.BOMB, type))
            } else {
                assertEquals(CombatOutcome.MUTUAL_DESTRUCTION, CombatResolver.resolve(PieceType.BOMB, type))
                assertEquals(CombatOutcome.MUTUAL_DESTRUCTION, CombatResolver.resolve(type, PieceType.BOMB))
            }
        }
    }

    @Test
    fun engineerDefusesLandmineAndOtherRanksRespectLandmineRule() {
        assertEquals(
            CombatOutcome.ATTACKER_WINS,
            CombatResolver.resolve(PieceType.ENGINEER, PieceType.LANDMINE, LandmineRule.MINE_SURVIVES)
        )
        assertEquals(
            CombatOutcome.ATTACKER_WINS,
            CombatResolver.resolve(PieceType.ENGINEER, PieceType.LANDMINE, LandmineRule.MUTUAL_DESTRUCTION)
        )

        assertEquals(
            CombatOutcome.DEFENDER_WINS,
            CombatResolver.resolve(PieceType.MARSHAL, PieceType.LANDMINE, LandmineRule.MINE_SURVIVES)
        )
        assertEquals(
            CombatOutcome.MUTUAL_DESTRUCTION,
            CombatResolver.resolve(PieceType.MARSHAL, PieceType.LANDMINE, LandmineRule.MUTUAL_DESTRUCTION)
        )
    }
}
