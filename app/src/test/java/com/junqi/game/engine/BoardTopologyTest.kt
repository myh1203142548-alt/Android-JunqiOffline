package com.junqi.game.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardTopologyTest {

    @Test
    fun boardDimensionsAndSpecialNodesAreExact() {
        assertEquals(60, BoardTopology.allPositions.size)
        assertEquals(10, BoardTopology.camps.size)
        assertEquals(4, BoardTopology.headquarters.size)
        assertEquals(25, BoardTopology.setupPositions(Army.RED).size)
        assertEquals(25, BoardTopology.setupPositions(Army.BLUE).size)
    }

    @Test
    fun mountainGapsBlockFrontlineCrossingsAtCols1And3() {
        assertFalse(BoardTopology.isRailwayEdge(BoardPos(5, 1), BoardPos(6, 1)))
        assertFalse(BoardTopology.isRoadEdge(BoardPos(5, 1), BoardPos(6, 1)))
        assertFalse(BoardTopology.isRailwayEdge(BoardPos(5, 3), BoardPos(6, 3)))
        assertFalse(BoardTopology.isRoadEdge(BoardPos(5, 3), BoardPos(6, 3)))
        assertTrue(BoardTopology.isMountainBlocked(BoardPos(5, 1), BoardPos(6, 1)))
        assertTrue(BoardTopology.isMountainBlocked(BoardPos(5, 3), BoardPos(6, 3)))
    }

    @Test
    fun frontlineRailwaysConnectAtCols0And2And4Only() {
        assertTrue(BoardTopology.isRailwayEdge(BoardPos(5, 0), BoardPos(6, 0)))
        assertTrue(BoardTopology.isRailwayEdge(BoardPos(5, 2), BoardPos(6, 2)))
        assertTrue(BoardTopology.isRailwayEdge(BoardPos(5, 4), BoardPos(6, 4)))

        // Center column vertical edges behind frontline are roads, NOT railways
        assertFalse(BoardTopology.isRailwayEdge(BoardPos(4, 2), BoardPos(5, 2)))
        assertTrue(BoardTopology.isRoadEdge(BoardPos(4, 2), BoardPos(5, 2)))
        assertFalse(BoardTopology.isRailwayEdge(BoardPos(6, 2), BoardPos(7, 2)))
        assertTrue(BoardTopology.isRoadEdge(BoardPos(6, 2), BoardPos(7, 2)))
    }

    @Test
    fun backRows0And11HaveNoRailways() {
        for (col in 0 until BoardTopology.COLS) {
            assertTrue(BoardTopology.railwayNeighbors[BoardPos(0, col)].orEmpty().isEmpty())
            assertTrue(BoardTopology.railwayNeighbors[BoardPos(11, col)].orEmpty().isEmpty())
        }
    }

    @Test
    fun campsHaveFourDiagonalRoadNeighborsAndAllEdgesAreSymmetric() {
        for (camp in BoardTopology.camps) {
            val neighbors = BoardTopology.roadNeighbors[camp].orEmpty()
            val diagCount = neighbors.count { n ->
                kotlin.math.abs(n.row - camp.row) == 1 && kotlin.math.abs(n.col - camp.col) == 1
            }
            assertEquals("Camp $camp must have 4 diagonal neighbors", 4, diagCount)
        }

        for (pos in BoardTopology.allPositions) {
            for (n in BoardTopology.roadNeighbors[pos].orEmpty()) {
                assertTrue("Road asymmetry $pos -> $n", pos in BoardTopology.roadNeighbors[n].orEmpty())
            }
            for (n in BoardTopology.railwayNeighbors[pos].orEmpty()) {
                assertTrue("Rail asymmetry $pos -> $n", pos in BoardTopology.railwayNeighbors[n].orEmpty())
            }
        }
    }
}
