package com.junqi.game.engine

import com.junqi.game.network.LanClientConnector
import com.junqi.game.network.LanConnection
import com.junqi.game.network.LanHostServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanProtocolAndTransportTest {

    @Test
    fun allLanMessagesAndDiscoveryBeaconRoundTripCleanly() {
        val redLayout = SetupFormations.presetLayout(PresetFormation.BALANCED, Army.RED)
        val blueLayout = SetupFormations.presetLayout(PresetFormation.DECOY, Army.BLUE)
        val battleState = JunqiEngine.startLanStandardBattle(
            mode = GameMode.STANDARD_DARK,
            landmineRule = LandmineRule.MUTUAL_DESTRUCTION,
            redLayout = redLayout,
            blueLayout = blueLayout
        )!!
        val animMeta = LanMoveAnimMeta(
            from = BoardPos(6, 0),
            to = BoardPos(5, 0),
            path = listOf(BoardPos(6, 0), BoardPos(5, 0)),
            outcome = CombatOutcome.ATTACKER_WINS,
            attackerArmy = Army.RED,
            isFlip = false,
            revealedFlagArmy = Army.BLUE
        )

        val messages = listOf<LanMessage>(
            LanMessage.Hello("房客|A;B,C%"),
            LanMessage.Welcome("房主|测试\n名称", GameMode.STANDARD_DARK, LandmineRule.MINE_SURVIVES),
            LanMessage.SetupStatus(true),
            LanMessage.SubmitSetup(blueLayout),
            LanMessage.MoveRequest(BoardPos(6, 0), BoardPos(5, 0)),
            LanMessage.FlipRequest(BoardPos(3, 1)),
            LanMessage.StateSync(battleState.copy(lastEvent = null), animMeta),
            LanMessage.StateSync(battleState.copy(lastEvent = null), null),
            LanMessage.SurrenderRequest,
            LanMessage.RematchRequest,
            LanMessage.ErrorNotice("阵型无效|请检查;地雷,军旗"),
            LanMessage.Ping(123456789L),
            LanMessage.Pong(123456799L),
            LanMessage.Bye
        )

        for (msg in messages) {
            val encoded = LanProtocol.encode(msg)
            assertTrue("Encoded line must not contain newline: $msg", !encoded.contains('\n'))
            val decoded = LanProtocol.decode(encoded)
            assertEquals("Round-trip mismatch for $msg", msg, decoded)
        }

        assertNull(LanProtocol.decode(""))
        assertNull(LanProtocol.decode("INVALID|DATA"))

        val beacon = LanProtocol.encodeDiscoveryBeacon("热点|房主", GameMode.FLIP, LandmineRule.MINE_SURVIVES, 28765)
        val room = LanProtocol.decodeDiscoveryBeacon(beacon, "192.168.43.1", nowMillis = 999L)
        assertNotNull(room)
        assertEquals("192.168.43.1", room!!.hostIp)
        assertEquals(28765, room.tcpPort)
        assertEquals("热点|房主", room.hostName)
        assertEquals(GameMode.FLIP, room.mode)
        assertEquals(LandmineRule.MINE_SURVIVES, room.landmineRule)
        assertEquals(999L, room.lastSeenMillis)
    }

    @Test
    fun sanitizerMasksHiddenEnemyRanksAndUnflippedTiles() {
        val redLayout = SetupFormations.presetLayout(PresetFormation.BALANCED, Army.RED)
        val blueLayout = SetupFormations.presetLayout(PresetFormation.FORTRESS, Army.BLUE)
        val darkState = JunqiEngine.startLanStandardBattle(
            mode = GameMode.STANDARD_DARK,
            landmineRule = LandmineRule.MINE_SURVIVES,
            redLayout = redLayout,
            blueLayout = blueLayout
        )!!.copy(
            eliminatedRed = listOf(PieceType.DIVISION),
            eliminatedBlue = listOf(PieceType.COMPANY)
        )

        val sanitizedDark = LanProtocol.sanitizeStateForGuest(darkState, Army.BLUE)
        // Red Marshal at (7,0) must be masked to placeholder PLATOON for Blue guest
        val redMarshalMasked = sanitizedDark.board[BoardPos(7, 0)]!!
        assertEquals(Army.RED, redMarshalMasked.army)
        assertEquals(PieceType.PLATOON, redMarshalMasked.type)
        // Eliminated Red list cleared, Blue own list intact
        assertTrue(sanitizedDark.eliminatedRed.isEmpty())
        assertEquals(listOf(PieceType.COMPANY), sanitizedDark.eliminatedBlue)
        // Blue's own pieces remain completely intact
        assertEquals(blueLayout[BoardPos(4, 4)], sanitizedDark.board[BoardPos(4, 4)]!!.type)

        // Revealed Red Flag after Marshal death stays visible
        val flagPos = darkState.board.entries.first { it.value.army == Army.RED && it.value.type == PieceType.FLAG }.key
        val withRevealedFlag = darkState.copy(
            board = darkState.board.toMutableMap().apply {
                this[flagPos] = this[flagPos]!!.copy(isRevealedToOpponent = true)
            }
        )
        val sanitizedWithFlag = LanProtocol.sanitizeStateForGuest(withRevealedFlag, Army.BLUE)
        assertEquals(PieceType.FLAG, sanitizedWithFlag.board[flagPos]!!.type)

        // GAME_OVER reveals full board
        val finished = darkState.copy(phase = GamePhase.GAME_OVER, winner = Army.BLUE)
        val sanitizedOver = LanProtocol.sanitizeStateForGuest(finished, Army.BLUE)
        assertEquals(PieceType.MARSHAL, sanitizedOver.board[BoardPos(7, 0)]!!.type)

        // FLIP mode masks unflipped tiles
        val flipGame = JunqiEngine.createFlipGame(OpponentType.LAN, AiDifficulty.MEDIUM, LandmineRule.MINE_SURVIVES)
        val firstPos = flipGame.board.keys.first()
        val afterFlip = JunqiEngine.applyFlip(flipGame, firstPos)
        val sanitizedFlip = LanProtocol.sanitizeStateForGuest(afterFlip, afterFlip.humanArmy.opponent())
        assertEquals(afterFlip.board[firstPos]!!.type, sanitizedFlip.board[firstPos]!!.type)
        val stillHidden = sanitizedFlip.board.entries.first { it.key != firstPos }.value
        assertEquals(false, stillHidden.isFaceUp)
        assertEquals(Army.RED, stillHidden.army)
        assertEquals(PieceType.PLATOON, stillHidden.type)
    }

    @Test
    fun loopbackTcpServerAndClientExecuteFullMatchLifecycle() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = LanHostServer(scope)
        val hostConnReady = CompletableDeferred<LanConnection>()
        val hostHello = CompletableDeferred<LanMessage.Hello>()
        val hostSetup = CompletableDeferred<LanMessage.SubmitSetup>()
        val hostMoveReq = CompletableDeferred<LanMessage.MoveRequest>()
        val hostSurrender = CompletableDeferred<LanMessage.SurrenderRequest>()
        val hostDisconnected = CompletableDeferred<String>()

        val guestWelcome = CompletableDeferred<LanMessage.Welcome>()
        val guestSetupStatus = CompletableDeferred<LanMessage.SetupStatus>()
        val guestSync1 = CompletableDeferred<LanMessage.StateSync>()
        val guestSync2 = CompletableDeferred<LanMessage.StateSync>()
        val guestGameOver = CompletableDeferred<LanMessage.StateSync>()

        try {
            val started = server.start(
                preferredPort = 0,
                onClientAccepted = { socket ->
                    val conn = LanConnection(
                        socket = socket,
                        scope = scope,
                        onMessage = { msg ->
                            when (msg) {
                                is LanMessage.Hello -> hostHello.complete(msg)
                                is LanMessage.SubmitSetup -> hostSetup.complete(msg)
                                is LanMessage.MoveRequest -> hostMoveReq.complete(msg)
                                LanMessage.SurrenderRequest -> hostSurrender.complete(LanMessage.SurrenderRequest)
                                else -> Unit
                            }
                        },
                        onDisconnected = { reason -> hostDisconnected.complete(reason) }
                    )
                    conn.start()
                    hostConnReady.complete(conn)
                },
                onError = { error(it) }
            )
            assertTrue(started)

            val guestSocket = LanClientConnector.connect("127.0.0.1", server.actualPort).getOrThrow()
            var syncCount = 0
            val guestConn = LanConnection(
                socket = guestSocket,
                scope = scope,
                onMessage = { msg ->
                    when (msg) {
                        is LanMessage.Welcome -> guestWelcome.complete(msg)
                        is LanMessage.SetupStatus -> guestSetupStatus.complete(msg)
                        is LanMessage.StateSync -> {
                            syncCount++
                            when (syncCount) {
                                1 -> guestSync1.complete(msg)
                                2 -> guestSync2.complete(msg)
                                else -> guestGameOver.complete(msg)
                            }
                        }
                        else -> Unit
                    }
                },
                onDisconnected = {}
            )
            guestConn.start()

            withTimeout(5_000) {
                val hostConn = hostConnReady.await()
                assertTrue(guestConn.send(LanMessage.Hello("客机玩家")))
                assertEquals("客机玩家", hostHello.await().playerName)

                assertTrue(hostConn.send(LanMessage.Welcome("房主", GameMode.STANDARD_DARK, LandmineRule.MINE_SURVIVES)))
                assertEquals("房主", guestWelcome.await().hostName)

                val redLayout = SetupFormations.presetLayout(PresetFormation.BALANCED, Army.RED)
                val blueLayout = SetupFormations.presetLayout(PresetFormation.BALANCED, Army.BLUE)

                assertTrue(hostConn.send(LanMessage.SetupStatus(true)))
                assertTrue(guestSetupStatus.await().ready)

                assertTrue(guestConn.send(LanMessage.SubmitSetup(blueLayout)))
                assertEquals(blueLayout, hostSetup.await().layout)

                var authoritative = JunqiEngine.startLanStandardBattle(
                    mode = GameMode.STANDARD_DARK,
                    landmineRule = LandmineRule.MINE_SURVIVES,
                    redLayout = redLayout,
                    blueLayout = blueLayout
                )!!
                assertTrue(hostConn.send(LanMessage.StateSync(LanProtocol.sanitizeStateForGuest(authoritative, Army.BLUE), null)))
                val firstSync = guestSync1.await()
                assertEquals(GamePhase.PLAYING, firstSync.state.phase)
                // Red Marshal at (7,0) must be masked in transit
                assertEquals(PieceType.PLATOON, firstSync.state.board[BoardPos(7, 0)]!!.type)

                // Red (Host) makes first legal move (6,0) -> (5,0)
                val redMove = MoveGenerator.generateMovesForPiece(authoritative, BoardPos(6, 0)).first { it.to == BoardPos(5, 0) }
                authoritative = JunqiEngine.applyMove(authoritative, redMove)
                assertTrue(hostConn.send(LanMessage.StateSync(LanProtocol.sanitizeStateForGuest(authoritative, Army.BLUE), null)))
                val secondSync = guestSync2.await()
                assertEquals(Army.BLUE, secondSync.state.currentTurn)

                // Blue (Guest) requests a move
                val blueMove = MoveGenerator.generateMovesForPiece(authoritative, BoardPos(5, 4)).first()
                assertTrue(guestConn.send(LanMessage.MoveRequest(blueMove.from, blueMove.to)))
                assertEquals(blueMove.to, hostMoveReq.await().to)

                // Blue surrenders -> Host broadcasts full GAME_OVER state
                assertTrue(guestConn.send(LanMessage.SurrenderRequest))
                hostSurrender.await()
                authoritative = JunqiEngine.surrender(authoritative, Army.BLUE)
                assertTrue(hostConn.send(LanMessage.StateSync(LanProtocol.sanitizeStateForGuest(authoritative, Army.BLUE), null)))
                val overSync = guestGameOver.await()
                assertEquals(GamePhase.GAME_OVER, overSync.state.phase)
                assertEquals(Army.RED, overSync.state.winner)
                // On GAME_OVER, Red Marshal is revealed!
                assertEquals(PieceType.MARSHAL, overSync.state.board[BoardPos(7, 0)]!!.type)

                guestConn.close(sendBye = true)
                assertEquals("对方已退出联机房间", hostDisconnected.await())
                hostConn.close(sendBye = false)
            }
        } finally {
            server.stop()
            scope.cancel()
        }
    }

    @Test
    fun boardPerspectiveFlipPreservesAllTopologyAndEdges() {
        fun flip(pos: BoardPos) = BoardPos(BoardTopology.ROWS - 1 - pos.row, BoardTopology.COLS - 1 - pos.col)

        for (pos in BoardTopology.allPositions) {
            val f = flip(pos)
            assertEquals("Camp symmetry failed for $pos", BoardTopology.isCamp(pos), BoardTopology.isCamp(f))
            assertEquals("HQ symmetry failed for $pos", BoardTopology.isHeadquarters(pos), BoardTopology.isHeadquarters(f))
            for (n in BoardTopology.railwayNeighbors[pos].orEmpty()) {
                assertTrue("Rail symmetry failed $pos-$n", BoardTopology.isRailwayEdge(f, flip(n)))
            }
            for (n in BoardTopology.roadNeighbors[pos].orEmpty()) {
                assertTrue("Road symmetry failed $pos-$n", BoardTopology.isRoadEdge(f, flip(n)))
            }
        }
    }
}
