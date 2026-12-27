package com.junqi.game.engine

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class SetupFormationsTest {

    @Test
    fun allPresetsAreValidForBothArmies() {
        for (preset in PresetFormation.entries) {
            for (army in Army.entries) {
                val layout = SetupFormations.presetLayout(preset, army)
                val err = SetupFormations.validateFullSetup(army, layout)
                assertNull("Preset $preset for $army invalid: $err", err)
            }
        }
    }

    @Test
    fun fiftyRandomLayoutsPerArmyAreAlwaysValid() {
        val rng = Random(12345)
        for (army in Army.entries) {
            repeat(50) {
                val layout = SetupFormations.randomLegalLayout(army, rng)
                val err = SetupFormations.validateFullSetup(army, layout)
                assertNull("Random layout for $army invalid: $err", err)
            }
        }
    }

    @Test
    fun placementValidationRejectsIllegalPositions() {
        assertNotNull(SetupFormations.validatePlacement(Army.RED, BoardPos(11, 2), PieceType.FLAG))
        assertNotNull(SetupFormations.validatePlacement(Army.RED, BoardPos(9, 0), PieceType.LANDMINE))
        assertNotNull(SetupFormations.validatePlacement(Army.RED, BoardPos(6, 0), PieceType.BOMB))
        assertNotNull(SetupFormations.validatePlacement(Army.RED, BoardPos(7, 1), PieceType.MARSHAL)) // Camp
        assertNotNull(SetupFormations.validatePlacement(Army.RED, BoardPos(0, 0), PieceType.PLATOON)) // Enemy side

        assertNull(SetupFormations.validatePlacement(Army.RED, BoardPos(11, 1), PieceType.FLAG))
        assertNull(SetupFormations.validatePlacement(Army.RED, BoardPos(10, 0), PieceType.LANDMINE))
        assertNull(SetupFormations.validatePlacement(Army.RED, BoardPos(7, 0), PieceType.BOMB))
    }
}
