package com.junqi.game.network

import com.junqi.game.engine.DiscoveredLanRoom
import com.junqi.game.engine.GameMode
import com.junqi.game.engine.LandmineRule
import com.junqi.game.engine.LanProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException

/**
 * Pure-Kotlin UDP LAN/hotspot room announcer and scanner.
 */
class LanDiscovery(
    private val scope: CoroutineScope,
    private val onAcquireLock: () -> Unit = {},
    private val onReleaseLock: () -> Unit = {}
) {
    private var socket: DatagramSocket? = null
    private var sendJob: Job? = null
    private var recvJob: Job? = null

    fun startBroadcasting(
        hostName: String,
        mode: GameMode,
        landmineRule: LandmineRule,
        tcpPort: Int,
        broadcastProvider: () -> List<InetAddress>
    ) {
        stop()
        onAcquireLock()
        val beaconBytes = LanProtocol.encodeDiscoveryBeacon(hostName, mode, landmineRule, tcpPort)
            .toByteArray(Charsets.UTF_8)

        val udpSocket = openSocket(preferFixedPort = true) ?: run {
            onReleaseLock()
            return
        }
        socket = udpSocket

        // Periodic broadcast beacon
        sendJob = scope.launch(Dispatchers.IO) {
            while (isActive && !udpSocket.isClosed) {
                for (target in broadcastProvider()) {
                    try {
                        val packet = DatagramPacket(
                            beaconBytes,
                            beaconBytes.size,
                            target,
                            LanProtocol.DISCOVERY_UDP_PORT
                        )
                        udpSocket.send(packet)
                    } catch (_: Throwable) {
                    }
                }
                delay(BROADCAST_INTERVAL_MS)
            }
        }

        // Immediate unicast reply to active probes
        recvJob = scope.launch(Dispatchers.IO) {
            val buf = ByteArray(1024)
            while (isActive && !udpSocket.isClosed) {
                try {
                    val packet = DatagramPacket(buf, buf.size)
                    udpSocket.receive(packet)
                    val text = String(packet.data, packet.offset, packet.length, Charsets.UTF_8).trim()
                    if (text == LanProtocol.DISCOVERY_PROBE) {
                        val reply = DatagramPacket(
                            beaconBytes,
                            beaconBytes.size,
                            packet.address,
                            packet.port
                        )
                        udpSocket.send(reply)
                    }
                } catch (_: SocketTimeoutException) {
                    // Loop to check isActive
                } catch (_: Throwable) {
                    break
                }
            }
        }
    }

    fun startScanning(
        selfIpsProvider: () -> Set<String>,
        broadcastProvider: () -> List<InetAddress>,
        onRoomFound: (DiscoveredLanRoom) -> Unit
    ) {
        stop()
        onAcquireLock()
        val probeBytes = LanProtocol.DISCOVERY_PROBE.toByteArray(Charsets.UTF_8)

        val udpSocket = openSocket(preferFixedPort = true) ?: run {
            onReleaseLock()
            return
        }
        socket = udpSocket

        sendJob = scope.launch(Dispatchers.IO) {
            while (isActive && !udpSocket.isClosed) {
                for (target in broadcastProvider()) {
                    try {
                        val packet = DatagramPacket(
                            probeBytes,
                            probeBytes.size,
                            target,
                            LanProtocol.DISCOVERY_UDP_PORT
                        )
                        udpSocket.send(packet)
                    } catch (_: Throwable) {
                    }
                }
                delay(PROBE_INTERVAL_MS)
            }
        }

        recvJob = scope.launch(Dispatchers.IO) {
            val buf = ByteArray(2048)
            while (isActive && !udpSocket.isClosed) {
                try {
                    val packet = DatagramPacket(buf, buf.size)
                    udpSocket.receive(packet)
                    val senderIp = packet.address?.hostAddress ?: continue
                    if (senderIp in selfIpsProvider()) continue
                    val text = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
                    val room = LanProtocol.decodeDiscoveryBeacon(text, senderIp)
                    if (room != null) {
                        onRoomFound(room)
                    }
                } catch (_: SocketTimeoutException) {
                    // Loop to check isActive
                } catch (_: Throwable) {
                    break
                }
            }
        }
    }

    fun stop() {
        sendJob?.cancel()
        recvJob?.cancel()
        sendJob = null
        recvJob = null
        try {
            socket?.close()
        } catch (_: Throwable) {
        }
        socket = null
        onReleaseLock()
    }

    private fun openSocket(preferFixedPort: Boolean): DatagramSocket? {
        if (preferFixedPort) {
            try {
                return DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    soTimeout = 1000
                    bind(InetSocketAddress(LanProtocol.DISCOVERY_UDP_PORT))
                }
            } catch (_: Throwable) {
                // Fall back to ephemeral port (active probes still receive unicast replies)
            }
        }
        return try {
            DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                soTimeout = 1000
                bind(InetSocketAddress(0))
            }
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        private const val BROADCAST_INTERVAL_MS = 1200L
        private const val PROBE_INTERVAL_MS = 2500L
    }
}
