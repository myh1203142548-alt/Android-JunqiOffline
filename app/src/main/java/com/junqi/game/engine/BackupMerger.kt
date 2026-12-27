package com.junqi.game.engine

/**
 * Pure merge / overwrite engine for restoring player battle data across reinstalls and phones.
 * MERGE mode is idempotent: re-importing the same backup never double-counts matches or stats.
 */
object BackupMerger {

    fun merge(
        local: PlayerDataBundle,
        imported: PlayerDataBundle,
        mode: BackupImportMode
    ): PlayerDataBundle {
        if (mode == BackupImportMode.OVERWRITE) {
            return imported.copy(
                matchHistory = imported.matchHistory
                    .sortedByDescending { it.finishedAtMillis }
                    .take(PlayerDataBundle.MAX_MATCH_HISTORY),
                savedSetups = imported.savedSetups
                    .distinctBy { it.slot }
                    .sortedBy { it.slot }
            )
        }

        // 1. Deduplicate matchHistory by id and fallback key (finishedAtMillis, mode, turnCount)
        val seenIds = mutableSetOf<String>()
        val seenFallback = mutableSetOf<Triple<Long, GameMode, Int>>()
        val mergedHistory = mutableListOf<MatchRecord>()
        val newAiRecords = mutableListOf<MatchRecord>()

        for (record in local.matchHistory) {
            val key = record.fallbackKey()
            if (seenIds.add(record.id) && seenFallback.add(key)) {
                mergedHistory.add(record)
            }
        }
        for (record in imported.matchHistory) {
            val key = record.fallbackKey()
            if (record.id !in seenIds && key !in seenFallback) {
                seenIds.add(record.id)
                seenFallback.add(key)
                mergedHistory.add(record)
                if (record.opponentType == OpponentType.AI) {
                    newAiRecords.add(record)
                }
            }
        }
        val finalHistory = mergedHistory
            .sortedByDescending { it.finishedAtMillis }
            .take(PlayerDataBundle.MAX_MATCH_HISTORY)

        // 2. Idempotent PlayerStats merge
        val mergedStats = mergeStats(local.stats, imported.stats, newAiRecords, finalHistory)

        // 3. Merge custom setups: keep existing local slots, fill empty slots from imported
        val setupsBySlot = linkedMapOf<Int, SavedSetup>()
        for (setup in local.savedSetups) {
            setupsBySlot[setup.slot] = setup
        }
        for (setup in imported.savedSetups) {
            if (setup.slot !in setupsBySlot) {
                setupsBySlot[setup.slot] = setup
            }
        }

        // 4. Preserve local active game if present, otherwise recover imported active game
        val mergedActiveGame = local.activeGame ?: imported.activeGame

        // 5. Adopt imported settings only on a fresh/empty install
        val isLocalEmpty = local.stats.totalGames == 0 &&
            local.matchHistory.isEmpty() &&
            local.savedSetups.isEmpty() &&
            local.activeGame == null
        val mergedSettings = if (isLocalEmpty) imported.settings else local.settings

        return PlayerDataBundle(
            version = PlayerDataBundle.CURRENT_VERSION,
            exportedAtMillis = maxOf(local.exportedAtMillis, imported.exportedAtMillis),
            stats = mergedStats,
            matchHistory = finalHistory,
            savedSetups = setupsBySlot.values.sortedBy { it.slot },
            settings = mergedSettings,
            activeGame = mergedActiveGame
        )
    }

    private fun mergeStats(
        localStats: PlayerStats,
        importedStats: PlayerStats,
        newAiRecords: List<MatchRecord>,
        mergedHistory: List<MatchRecord>
    ): PlayerStats {
        if (localStats.totalGames == 0) return importedStats
        if (importedStats.totalGames == 0) return localStats

        var addWins = 0
        var addLosses = 0
        var addDraws = 0
        for (record in newAiRecords) {
            when (record.winner) {
                record.playerArmy -> addWins++
                null -> addDraws++
                else -> addLosses++
            }
        }

        val wins = maxOf(localStats.wins + addWins, importedStats.wins)
        val losses = maxOf(localStats.losses + addLosses, importedStats.losses)
        val draws = maxOf(localStats.draws + addDraws, importedStats.draws)
        val total = wins + losses + draws
        val bestStreak = maxOf(localStats.bestStreak, importedStats.bestStreak)

        val currentStreak = if (newAiRecords.isNotEmpty()) {
            val aiHistory = mergedHistory.filter { it.opponentType == OpponentType.AI }
            var streak = 0
            for (r in aiHistory) {
                if (r.winner == r.playerArmy) streak++ else break
            }
            streak
        } else {
            localStats.currentStreak
        }

        return PlayerStats(
            wins = wins,
            losses = losses,
            draws = draws,
            currentStreak = currentStreak,
            bestStreak = maxOf(bestStreak, currentStreak),
            totalGames = total
        )
    }

    private fun MatchRecord.fallbackKey(): Triple<Long, GameMode, Int> =
        Triple(finishedAtMillis, mode, turnCount)
}
