package com.junqi.game.network

import com.junqi.game.engine.LanMessage
import com.junqi.game.engine.LanProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Thread-safe line-framed TCP peer connection with automatic Ping/Pong keep-alive.
 */
class LanConnection(
    private val socket: Socket,
    private val scope: CoroutineScope,
    private val onMessage: (LanMessage) -> Unit,
    private val onDisconnected: (String) -> Unit
) {
    private val writeMutex = Mutex()
    private val closed = AtomicBoolean(false)
    private val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
    private val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))

    private var readJob: Job? = null
    private var heartbeatJob: Job? = null

    init {
        runCatching {
            socket.tcpNoDelay = true
            socket.soTimeout = READ_TIMEOUT_MS
        }
    }

    fun start() {
        readJob = scope.launch(Dispatchers.IO) {
            try {
                while (isActive && !closed.get()) {
                    val line = reader.readLine() ?: break
                    val msg = LanProtocol.decode(line) ?: continue
                    when (msg) {
                        is LanMessage.Ping -> send(LanMessage.Pong(msg.timestamp))
                        is LanMessage.Pong -> Unit
                        LanMessage.Bye -> {
                            onDisconnected("对方已退出联机房间")
                            closeInternal(sendBye = false)
                            return@launch
                        }
                        else -> onMessage(msg)
                    }
                }
                if (!closed.get()) {
                    onDisconnected("网络连接已断开")
                }
            } catch (_: Throwable) {
                if (!closed.get()) {
                    onDisconnected("与对方连接超时或中断")
                }
            } finally {
                closeInternal(sendBye = false)
            }
        }

        heartbeatJob = scope.launch(Dispatchers.IO) {
            while (isActive && !closed.get()) {
                delay(PING_INTERVAL_MS)
                if (closed.get()) break
                send(LanMessage.Ping(System.currentTimeMillis()))
            }
        }
    }

    suspend fun send(msg: LanMessage): Boolean {
        if (closed.get()) return false
        return try {
            val encoded = LanProtocol.encode(msg)
            writeMutex.withLock {
                if (closed.get()) return@withLock false
                writer.write(encoded)
                writer.newLine()
                writer.flush()
                true
            }
        } catch (_: Throwable) {
            if (!closed.get()) {
                onDisconnected("发送数据失败，连接已断开")
                closeInternal(sendBye = false)
            }
            false
        }
    }

    fun sendAsync(msg: LanMessage) {
        scope.launch(Dispatchers.IO) {
            send(msg)
        }
    }

    fun close(sendBye: Boolean = true) {
        if (sendBye && !closed.get()) {
            scope.launch(Dispatchers.IO) {
                try {
                    val byeLine = LanProtocol.encode(LanMessage.Bye)
                    writeMutex.withLock {
                        writer.write(byeLine)
                        writer.newLine()
                        writer.flush()
                    }
                } catch (_: Throwable) {
                } finally {
                    closeInternal(sendBye = false)
                }
            }
        } else {
            closeInternal(sendBye = false)
        }
    }

    private fun closeInternal(sendBye: Boolean) {
        if (!closed.compareAndSet(false, true)) return
        readJob?.cancel()
        heartbeatJob?.cancel()
        try {
            socket.close()
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val PING_INTERVAL_MS = 3_000L
        private const val READ_TIMEOUT_MS = 15_000
    }
}

/**
 * Single-opponent TCP room server listening on `LanProtocol.TCP_PORT` (falls back to ephemeral port if busy).
 */
class LanHostServer(
    private val scope: CoroutineScope
) {
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    var actualPort: Int = LanProtocol.TCP_PORT
        private set

    fun start(
        preferredPort: Int = LanProtocol.TCP_PORT,
        onClientAccepted: (Socket) -> Unit,
        onError: (String) -> Unit
    ): Boolean {
        stop()
        val ss = try {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(preferredPort))
            }
        } catch (_: Throwable) {
            try {
                ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(0))
                }
            } catch (e: Throwable) {
                onError("无法开启本地联机端口：${e.message ?: "未知错误"}")
                return false
            }
        }

        serverSocket = ss
        actualPort = ss.localPort
        acceptJob = scope.launch(Dispatchers.IO) {
            try {
                val clientSocket = ss.accept()
                // Close listening socket after accepting the opponent to keep the room 1v1
                runCatching { ss.close() }
                serverSocket = null
                onClientAccepted(clientSocket)
            } catch (_: Throwable) {
                // Server stopped normally while waiting
            }
        }
        return true
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        try {
            serverSocket?.close()
        } catch (_: Throwable) {
        }
        serverSocket = null
    }
}

/**
 * Connects as Guest to a Host TCP server on the same Wi-Fi or mobile hotspot.
 */
object LanClientConnector {
    fun connect(
        hostIp: String,
        port: Int,
        timeoutMs: Int = 5_000
    ): Result<Socket> = runCatching {
        val socket = Socket()
        socket.tcpNoDelay = true
        socket.connect(InetSocketAddress(hostIp.trim(), port), timeoutMs)
        socket
    }
}
