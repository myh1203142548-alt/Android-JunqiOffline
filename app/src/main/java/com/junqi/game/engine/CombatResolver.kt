package com.junqi.game.engine

/**
 * Resolves single combat between an attacking piece and a defending piece.
 */
object CombatResolver {
    fun resolve(
        attacker: PieceType,
        defender: PieceType,
        landmineRule: LandmineRule = LandmineRule.MINE_SURVIVES
    ): CombatOutcome {
        if (defender == PieceType.FLAG) {
            return CombatOutcome.CAPTURE_FLAG
        }
        if (attacker == PieceType.BOMB || defender == PieceType.BOMB) {
            return CombatOutcome.MUTUAL_DESTRUCTION
        }
        if (defender == PieceType.LANDMINE) {
            return when {
                attacker == PieceType.ENGINEER -> CombatOutcome.ATTACKER_WINS
                landmineRule == LandmineRule.MINE_SURVIVES -> CombatOutcome.DEFENDER_WINS
                else -> CombatOutcome.MUTUAL_DESTRUCTION
            }
        }
        return when {
            attacker.rank > defender.rank -> CombatOutcome.ATTACKER_WINS
            attacker.rank < defender.rank -> CombatOutcome.DEFENDER_WINS
            else -> CombatOutcome.MUTUAL_DESTRUCTION
        }
    }
}
