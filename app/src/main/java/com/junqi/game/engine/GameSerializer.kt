package com.junqi.game.engine

/**
 * Pure-Kotlin lossless serializer with zero external dependencies so both Android
 * runtime and JVM unit tests work completely offline.
 */
object GameSerializer {

    fun serializeGameState(state: GameState): String {
        val sb = StringBuilder()
        sb.append("V1\n")
        sb.append(
            listOf(
                state.mode.name,
                state.opponentType.name,
                state.aiDifficulty.name,
                state.landmineRule.name,
                state.phase.name,
                state.currentTurn.name,
                state.humanArmy.name,
                state.flipArmiesAssigned.toString(),
                state.redMarshalAlive.toString(),
                state.blueMarshalAlive.toString(),
                state.turnCount.toString(),
                state.noCaptureTurns.toString(),
                state.winner?.name ?: "NONE",
                escape(state.gameOverReason ?: ""),
                state.awaitingPassDevice.toString()
            ).joinToString("|")
        ).append('\n')

        // Eliminated red & blue
        sb.append(state.eliminatedRed.joinToString(",") { it.name }).append('\n')
        sb.append(state.eliminatedBlue.joinToString(",") { it.name }).append('\n')

        // Board entries
        val boardEncoded = state.board.entries.joinToString(";") { (pos, p) ->
            "${pos.row},${pos.col},${p.id},${p.army.name},${p.type.name},${p.isFaceUp},${p.isRevealedToOpponent}"
        }
        sb.append(boardEncoded).append('\n')

        // Battle log entries
        val logsEncoded = state.battleLog.joinToString(";") { entry ->
            "${entry.turnNumber},${entry.army.name},${escape(entry.summary)}"
        }
        sb.append(logsEncoded)
        return sb.toString()
    }

    fun deserializeGameState(raw: String): GameState? {
        return try {
            val lines = raw.split('\n')
            if (lines.size < 6 || lines[0] != "V1") return null

            val meta = lines[1].split('|')
            if (meta.size < 15) return null

            val mode = GameMode.valueOf(meta[0])
            val opponentType = OpponentType.valueOf(meta[1])
            val aiDifficulty = AiDifficulty.valueOf(meta[2])
            val landmineRule = LandmineRule.valueOf(meta[3])
            val phase = GamePhase.valueOf(meta[4])
            val currentTurn = Army.valueOf(meta[5])
            val humanArmy = Army.valueOf(meta[6])
            val flipArmiesAssigned = meta[7].toBooleanStrict()
            val redMarshalAlive = meta[8].toBooleanStrict()
            val blueMarshalAlive = meta[9].toBooleanStrict()
            val turnCount = meta[10].toInt()
            val noCaptureTurns = meta[11].toInt()
            val winner = if (meta[12] == "NONE") null else Army.valueOf(meta[12])
            val gameOverReason = unescape(meta[13]).ifEmpty { null }
            val awaitingPassDevice = meta[14].toBooleanStrict()

            val eliminatedRed = if (lines[2].isEmpty()) emptyList() else lines[2].split(',').map { PieceType.valueOf(it) }
            val eliminatedBlue = if (lines[3].isEmpty()) emptyList() else lines[3].split(',').map { PieceType.valueOf(it) }

            val board = mutableMapOf<BoardPos, Piece>()
            if (lines[4].isNotEmpty()) {
                for (token in lines[4].split(';')) {
                    val parts = token.split(',')
                    if (parts.size != 7) return null
                    val pos = BoardPos(parts[0].toInt(), parts[1].toInt())
                    val piece = Piece(
                        id = parts[2].toInt(),
                        army = Army.valueOf(parts[3]),
                        type = PieceType.valueOf(parts[4]),
                        isFaceUp = parts[5].toBooleanStrict(),
                        isRevealedToOpponent = parts[6].toBooleanStrict()
                    )
                    board[pos] = piece
                }
            }

            val battleLog = mutableListOf<BattleLogEntry>()
            if (lines[5].isNotEmpty()) {
                for (token in lines[5].split(';')) {
                    val parts = token.split(',', limit = 3)
                    if (parts.size != 3) continue
                    battleLog.add(
                        BattleLogEntry(
                            turnNumber = parts[0].toInt(),
                            army = Army.valueOf(parts[1]),
                            summary = unescape(parts[2])
                        )
                    )
                }
            }

            GameState(
                mode = mode,
                opponentType = opponentType,
                aiDifficulty = aiDifficulty,
                landmineRule = landmineRule,
                phase = phase,
                board = board,
                currentTurn = currentTurn,
                humanArmy = humanArmy,
                flipArmiesAssigned = flipArmiesAssigned,
                redMarshalAlive = redMarshalAlive,
                blueMarshalAlive = blueMarshalAlive,
                eliminatedRed = eliminatedRed,
                eliminatedBlue = eliminatedBlue,
                turnCount = turnCount,
                noCaptureTurns = noCaptureTurns,
                lastEvent = null,
                battleLog = battleLog,
                winner = winner,
                gameOverReason = gameOverReason,
                awaitingPassDevice = awaitingPassDevice
            )
        } catch (_: Exception) {
            null
        }
    }

    fun serializeSavedSetup(setup: SavedSetup): String {
        val entries = setup.layout.entries.joinToString(";") { (pos, type) ->
            "${pos.row},${pos.col},${type.name}"
        }
        return "${setup.slot}|${escape(setup.name)}|$entries"
    }

    fun deserializeSavedSetup(raw: String): SavedSetup? {
        return try {
            val parts = raw.split('|', limit = 3)
            if (parts.size != 3) return null
            val slot = parts[0].toInt()
            val name = unescape(parts[1])
            val layout = mutableMapOf<BoardPos, PieceType>()
            if (parts[2].isNotEmpty()) {
                for (token in parts[2].split(';')) {
                    val p = token.split(',')
                    if (p.size != 3) return null
                    layout[BoardPos(p[0].toInt(), p[1].toInt())] = PieceType.valueOf(p[2])
                }
            }
            SavedSetup(slot, name, layout)
        } catch (_: Exception) {
            null
        }
    }

    fun serializeStats(stats: PlayerStats): String =
        "${stats.wins},${stats.losses},${stats.draws},${stats.currentStreak},${stats.bestStreak},${stats.totalGames}"

    fun deserializeStats(raw: String?): PlayerStats {
        if (raw.isNullOrBlank()) return PlayerStats()
        return try {
            val p = raw.split(',')
            if (p.size != 6) return PlayerStats()
            PlayerStats(
                wins = p[0].toInt(),
                losses = p[1].toInt(),
                draws = p[2].toInt(),
                currentStreak = p[3].toInt(),
                bestStreak = p[4].toInt(),
                totalGames = p[5].toInt()
            )
        } catch (_: Exception) {
            PlayerStats()
        }
    }

    fun serializeSettings(settings: GameSettings): String =
        "${settings.soundEnabled},${settings.hapticEnabled},${settings.landmineRule.name},${settings.autoBackupEnabled}"

    fun deserializeSettings(raw: String?): GameSettings {
        if (raw.isNullOrBlank()) return GameSettings()
        return try {
            val p = raw.split(',')
            if (p.size != 3 && p.size != 4) return GameSettings()
            GameSettings(
                soundEnabled = p[0].toBooleanStrict(),
                hapticEnabled = p[1].toBooleanStrict(),
                landmineRule = LandmineRule.valueOf(p[2]),
                autoBackupEnabled = if (p.size == 4) p[3].toBooleanStrict() else true
            )
        } catch (_: Exception) {
            GameSettings()
        }
    }

    fun serializeMatchHistory(records: List<MatchRecord>): String =
        records.joinToString("\n") { r ->
            listOf(
                escape(r.id),
                r.finishedAtMillis.toString(),
                r.mode.name,
                r.opponentType.name,
                r.aiDifficulty.name,
                r.playerArmy.name,
                r.winner?.name ?: "NONE",
                r.turnCount.toString(),
                r.redRemaining.toString(),
                r.blueRemaining.toString(),
                escape(r.reason)
            ).joinToString("|")
        }

    fun deserializeMatchHistory(raw: String?): List<MatchRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        val result = mutableListOf<MatchRecord>()
        for (line in raw.split('\n')) {
            if (line.isBlank()) continue
            try {
                val p = line.split('|')
                if (p.size != 11) continue
                result.add(
                    MatchRecord(
                        id = unescape(p[0]),
                        finishedAtMillis = p[1].toLong(),
                        mode = GameMode.valueOf(p[2]),
                        opponentType = OpponentType.valueOf(p[3]),
                        aiDifficulty = AiDifficulty.valueOf(p[4]),
                        playerArmy = Army.valueOf(p[5]),
                        winner = if (p[6] == "NONE") null else Army.valueOf(p[6]),
                        turnCount = p[7].toInt(),
                        redRemaining = p[8].toInt(),
                        blueRemaining = p[9].toInt(),
                        reason = unescape(p[10])
                    )
                )
            } catch (_: Exception) {
                // Skip malformed record line while preserving valid history entries
            }
        }
        return result
    }

    fun serializeBundlePayload(bundle: PlayerDataBundle): String {
        val setupsEncoded = bundle.savedSetups.joinToString(";") { escape(serializeSavedSetup(it)) }
        val historyEncoded = escape(serializeMatchHistory(bundle.matchHistory))
        val activeGameEncoded = bundle.activeGame?.let { escape(serializeGameState(it)) } ?: ""
        return listOf(
            "BUNDLE_V1",
            "${bundle.version}|${bundle.exportedAtMillis}",
            serializeStats(bundle.stats),
            serializeSettings(bundle.settings),
            setupsEncoded,
            historyEncoded,
            activeGameEncoded
        ).joinToString("\n")
    }

    fun deserializeBundlePayload(raw: String): PlayerDataBundle? {
        return try {
            val lines = raw.split('\n')
            if (lines.size < 7 || lines[0] != "BUNDLE_V1") return null

            val meta = lines[1].split('|')
            if (meta.size != 2) return null
            val version = meta[0].toInt()
            if (version > PlayerDataBundle.CURRENT_VERSION || version < 1) return null
            val exportedAtMillis = meta[1].toLong()

            val stats = deserializeStats(lines[2])
            val settings = deserializeSettings(lines[3])

            val savedSetups = mutableListOf<SavedSetup>()
            if (lines[4].isNotEmpty()) {
                for (token in lines[4].split(';')) {
                    if (token.isEmpty()) continue
                    deserializeSavedSetup(unescape(token))?.let { savedSetups.add(it) }
                }
            }

            val matchHistory = if (lines[5].isEmpty()) {
                emptyList()
            } else {
                deserializeMatchHistory(unescape(lines[5]))
            }

            val activeGame = if (lines[6].isEmpty()) {
                null
            } else {
                deserializeGameState(unescape(lines[6]))
            }

            PlayerDataBundle(
                version = version,
                exportedAtMillis = exportedAtMillis,
                stats = stats,
                matchHistory = matchHistory,
                savedSetups = savedSetups,
                settings = settings,
                activeGame = activeGame
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun escape(text: String): String = buildString(text.length) {
        for (ch in text) {
            when (ch) {
                '%' -> append("%25")
                '|' -> append("%7C")
                ';' -> append("%3B")
                ',' -> append("%2C")
                '\n' -> append("%0A")
                '\r' -> append("%0D")
                else -> append(ch)
            }
        }
    }

    private fun unescape(text: String): String {
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            if (text[i] == '%' && i + 2 < text.length) {
                val hex = text.substring(i + 1, i + 3)
                val decoded = when (hex) {
                    "25" -> '%'
                    "7C" -> '|'
                    "3B" -> ';'
                    "2C" -> ','
                    "0A" -> '\n'
                    "0D" -> '\r'
                    else -> null
                }
                if (decoded != null) {
                    sb.append(decoded)
                    i += 3
                    continue
                }
            }
            sb.append(text[i])
            i++
        }
        return sb.toString()
    }
}
