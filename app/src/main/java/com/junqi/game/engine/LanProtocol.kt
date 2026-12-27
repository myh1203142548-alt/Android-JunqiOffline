package com.junqi.game.engine

/**
 * Pure-Kotlin line-framed LAN/hotspot protocol and hidden-information sanitizer.
 * Zero Android dependencies so it is 100% JVM-testable.
 */
object LanProtocol {
    const val TCP_PORT = 28765
    const val DISCOVERY_UDP_PORT = 28766
    const val PROTOCOL_VERSION = "V1"
    const val DISCOVERY_PROBE = "JUNQI_DISCOVER|V1"
    private const val BEACON_PREFIX = "JUNQI_BEACON"

    fun encodeDiscoveryBeacon(
        hostName: String,
        mode: GameMode,
        landmineRule: LandmineRule,
        tcpPort: Int
    ): String = listOf(
        BEACON_PREFIX,
        PROTOCOL_VERSION,
        tcpPort.toString(),
        mode.name,
        landmineRule.name,
        escape(hostName.trim().ifEmpty { "指挥官" })
    ).joinToString("|")

    fun decodeDiscoveryBeacon(
        raw: String,
        senderIp: String,
        nowMillis: Long = System.currentTimeMillis()
    ): DiscoveredLanRoom? {
        return try {
            val parts = raw.trim().split('|')
            if (parts.size != 6 || parts[0] != BEACON_PREFIX || parts[1] != PROTOCOL_VERSION) {
                return null
            }
            val port = parts[2].toInt()
            if (port !in 1..65535) return null
            val mode = GameMode.valueOf(parts[3])
            val landmineRule = LandmineRule.valueOf(parts[4])
            val hostName = unescape(parts[5]).ifEmpty { "指挥官" }
            DiscoveredLanRoom(
                hostIp = senderIp,
                tcpPort = port,
                hostName = hostName,
                mode = mode,
                landmineRule = landmineRule,
                lastSeenMillis = nowMillis
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Strips secret opponent piece ranks (in STANDARD_DARK) or unflipped tile identities
     * (in FLIP) before sending authoritative state from Host to Guest.
     * On GAME_OVER, returns the full board so both players can review the final layout.
     */
    fun sanitizeStateForGuest(state: GameState, guestArmy: Army): GameState {
        if (state.phase == GamePhase.GAME_OVER) {
            return state.copy(lastEvent = null)
        }
        return when (state.mode) {
            GameMode.STANDARD_DARK -> {
                val sanitizedBoard = state.board.mapValues { (_, piece) ->
                    if (piece.army != guestArmy && !piece.isRevealedToOpponent) {
                        piece.copy(type = PieceType.PLATOON)
                    } else {
                        piece
                    }
                }
                state.copy(
                    board = sanitizedBoard,
                    eliminatedRed = if (guestArmy == Army.RED) state.eliminatedRed else emptyList(),
                    eliminatedBlue = if (guestArmy == Army.BLUE) state.eliminatedBlue else emptyList(),
                    lastEvent = null
                )
            }
            GameMode.FLIP -> {
                val sanitizedBoard = state.board.mapValues { (_, piece) ->
                    if (!piece.isFaceUp) {
                        piece.copy(army = Army.RED, type = PieceType.PLATOON)
                    } else {
                        piece
                    }
                }
                state.copy(
                    board = sanitizedBoard,
                    lastEvent = null
                )
            }
            GameMode.STANDARD_OPEN -> state.copy(lastEvent = null)
        }
    }

    fun encode(msg: LanMessage): String = when (msg) {
        is LanMessage.Hello -> "HELLO|$PROTOCOL_VERSION|${escape(msg.playerName)}"
        is LanMessage.Welcome -> listOf(
            "WELCOME",
            PROTOCOL_VERSION,
            escape(msg.hostName),
            msg.mode.name,
            msg.landmineRule.name
        ).joinToString("|")
        is LanMessage.SetupStatus -> "SETUP_STATUS|${msg.ready}"
        is LanMessage.SubmitSetup -> {
            val encoded = msg.layout.entries.joinToString(";") { (pos, type) ->
                "${pos.row},${pos.col},${type.name}"
            }
            "SUBMIT_SETUP|$encoded"
        }
        is LanMessage.MoveRequest -> "MOVE_REQ|${msg.from.row},${msg.from.col},${msg.to.row},${msg.to.col}"
        is LanMessage.FlipRequest -> "FLIP_REQ|${msg.pos.row},${msg.pos.col}"
        is LanMessage.StateSync -> {
            val statePayload = escape(GameSerializer.serializeGameState(msg.state))
            val animPayload = msg.animMeta?.let { encodeAnimMeta(it) } ?: "NONE"
            "STATE_SYNC|$animPayload|$statePayload"
        }
        LanMessage.SurrenderRequest -> "SURRENDER_REQ"
        LanMessage.RematchRequest -> "REMATCH_REQ"
        is LanMessage.ErrorNotice -> "ERROR|${escape(msg.message)}"
        is LanMessage.Ping -> "PING|${msg.timestamp}"
        is LanMessage.Pong -> "PONG|${msg.timestamp}"
        LanMessage.Bye -> "BYE"
    }

    fun decode(line: String): LanMessage? {
        if (line.isBlank()) return null
        return try {
            val parts = line.trim().split('|')
            when (parts[0]) {
                "HELLO" -> {
                    if (parts.size != 3 || parts[1] != PROTOCOL_VERSION) return null
                    LanMessage.Hello(unescape(parts[2]).ifEmpty { "指挥官" })
                }
                "WELCOME" -> {
                    if (parts.size != 5 || parts[1] != PROTOCOL_VERSION) return null
                    LanMessage.Welcome(
                        hostName = unescape(parts[2]).ifEmpty { "指挥官" },
                        mode = GameMode.valueOf(parts[3]),
                        landmineRule = LandmineRule.valueOf(parts[4])
                    )
                }
                "SETUP_STATUS" -> {
                    if (parts.size != 2) return null
                    LanMessage.SetupStatus(parts[1].toBooleanStrict())
                }
                "SUBMIT_SETUP" -> {
                    if (parts.size != 2) return null
                    val layout = mutableMapOf<BoardPos, PieceType>()
                    if (parts[1].isNotEmpty()) {
                        for (token in parts[1].split(';')) {
                            val p = token.split(',')
                            if (p.size != 3) return null
                            layout[BoardPos(p[0].toInt(), p[1].toInt())] = PieceType.valueOf(p[2])
                        }
                    }
                    LanMessage.SubmitSetup(layout)
                }
                "MOVE_REQ" -> {
                    if (parts.size != 2) return null
                    val c = parts[1].split(',')
                    if (c.size != 4) return null
                    LanMessage.MoveRequest(
                        from = BoardPos(c[0].toInt(), c[1].toInt()),
                        to = BoardPos(c[2].toInt(), c[3].toInt())
                    )
                }
                "FLIP_REQ" -> {
                    if (parts.size != 2) return null
                    val c = parts[1].split(',')
                    if (c.size != 2) return null
                    LanMessage.FlipRequest(BoardPos(c[0].toInt(), c[1].toInt()))
                }
                "STATE_SYNC" -> {
                    if (parts.size != 3) return null
                    val animMeta = if (parts[1] == "NONE") null else decodeAnimMeta(parts[1])
                    val state = GameSerializer.deserializeGameState(unescape(parts[2])) ?: return null
                    LanMessage.StateSync(state = state, animMeta = animMeta)
                }
                "SURRENDER_REQ" -> LanMessage.SurrenderRequest
                "REMATCH_REQ" -> LanMessage.RematchRequest
                "ERROR" -> {
                    if (parts.size != 2) return null
                    LanMessage.ErrorNotice(unescape(parts[1]))
                }
                "PING" -> {
                    if (parts.size != 2) return null
                    LanMessage.Ping(parts[1].toLong())
                }
                "PONG" -> {
                    if (parts.size != 2) return null
                    LanMessage.Pong(parts[1].toLong())
                }
                "BYE" -> LanMessage.Bye
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun encodeAnimMeta(meta: LanMoveAnimMeta): String {
        val pathStr = meta.path.joinToString("_") { "${it.row}:${it.col}" }
        return listOf(
            meta.from.row.toString(),
            meta.from.col.toString(),
            meta.to.row.toString(),
            meta.to.col.toString(),
            meta.outcome.name,
            meta.attackerArmy.name,
            meta.isFlip.toString(),
            meta.revealedFlagArmy?.name ?: "NONE",
            pathStr
        ).joinToString(",")
    }

    private fun decodeAnimMeta(raw: String): LanMoveAnimMeta? {
        return try {
            val p = raw.split(',', limit = 9)
            if (p.size != 9) return null
            val path = if (p[8].isEmpty()) {
                emptyList()
            } else {
                p[8].split('_').map { step ->
                    val rc = step.split(':')
                    BoardPos(rc[0].toInt(), rc[1].toInt())
                }
            }
            LanMoveAnimMeta(
                from = BoardPos(p[0].toInt(), p[1].toInt()),
                to = BoardPos(p[2].toInt(), p[3].toInt()),
                outcome = CombatOutcome.valueOf(p[4]),
                attackerArmy = Army.valueOf(p[5]),
                isFlip = p[6].toBooleanStrict(),
                revealedFlagArmy = if (p[7] == "NONE") null else Army.valueOf(p[7]),
                path = path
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
                val decoded = when (text.substring(i + 1, i + 3)) {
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

data class DiscoveredLanRoom(
    val hostIp: String,
    val tcpPort: Int,
    val hostName: String,
    val mode: GameMode,
    val landmineRule: LandmineRule,
    val lastSeenMillis: Long
)

data class LanMoveAnimMeta(
    val from: BoardPos,
    val to: BoardPos,
    val path: List<BoardPos>,
    val outcome: CombatOutcome,
    val attackerArmy: Army,
    val isFlip: Boolean,
    val revealedFlagArmy: Army?
)

sealed class LanMessage {
    data class Hello(val playerName: String) : LanMessage()
    data class Welcome(
        val hostName: String,
        val mode: GameMode,
        val landmineRule: LandmineRule
    ) : LanMessage()
    data class SetupStatus(val ready: Boolean) : LanMessage()
    data class SubmitSetup(val layout: Map<BoardPos, PieceType>) : LanMessage()
    data class MoveRequest(val from: BoardPos, val to: BoardPos) : LanMessage()
    data class FlipRequest(val pos: BoardPos) : LanMessage()
    data class StateSync(val state: GameState, val animMeta: LanMoveAnimMeta?) : LanMessage()
    data object SurrenderRequest : LanMessage()
    data object RematchRequest : LanMessage()
    data class ErrorNotice(val message: String) : LanMessage()
    data class Ping(val timestamp: Long) : LanMessage()
    data class Pong(val timestamp: Long) : LanMessage()
    data object Bye : LanMessage()
}
