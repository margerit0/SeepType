// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android.clipboard

import android.content.Context
import android.os.SystemClock
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext

internal sealed interface ClipboardSyncState {
    data class Idle(val message: String? = null) : ClipboardSyncState
    data object Connecting : ClipboardSyncState
    data class Invitation(val code: String, val addresses: List<String>) : ClipboardSyncState
    data object Connected : ClipboardSyncState
}

/** Network sessions are explicit and live only for the lifetime of the app process. */
internal class ClipboardSync(private val repository: ClipboardHistoryRepository) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutable = MutableStateFlow<ClipboardSyncState>(ClipboardSyncState.Idle())
    val state: StateFlow<ClipboardSyncState> = mutable
    private var current: Session? = null

    init {
        scope.launch {
            repository.state.collect {
                if (!it.history.enabled && current != null) disconnect()
            }
        }
    }

    fun host() = start("无法创建连接。请检查设备网络或端口是否被占用。", ::listen)

    fun join(address: String, code: String) {
        val host = address.trim().removeSurrounding("[", "]")
        val invitation = ClipboardInvitation.parse(code)
        if (invitation == null || !host.matches(Regex("[A-Za-z0-9._:%-]{1,253}"))) {
            if (current == null) mutable.value = ClipboardSyncState.Idle("请输入对方的地址和完整邀请码。")
            return
        }
        start("连接失败。请检查地址、网络和邀请码。") { session ->
            val socket = ClipboardSyncProtocol.client(invitation).socketFactory.createSocket() as SSLSocket
            session.using(socket) {
                socket.connect(InetSocketAddress(host, PORT), HANDSHAKE_TIMEOUT_MS)
                val (input, output) = streams(socket)
                ClipboardSyncProtocol.authenticateGuest(input, output, invitation)
                exchange(session, socket, input, output)
            }
        }
    }

    fun disconnect() = finish(null)

    // Called on the IME main thread. Capture the session before a copy enters the storage queue.
    fun afterLocalCopy(text: String, timestamp: Long): (() -> Unit)? {
        val session = current ?: return null
        if (timestamp <= session.startedAt || ClipboardInvitation.containsCode(text)) return null
        return {
            val sent = session.outgoing.trySend(text)
            if (sent.isFailure && !sent.isClosed) {
                scope.launch {
                    if (current === session) finish("复制速度超过连接的传输能力，请重新连接。")
                }
            }
        }
    }

    private fun start(failureMessage: String, connect: suspend (Session) -> Unit) {
        if (current != null || !repository.state.value.history.enabled) return
        val session = Session()
        current = session
        mutable.value = ClipboardSyncState.Connecting
        session.job = scope.launch {
            val message = try {
                withContext(Dispatchers.IO) { connect(session) }
                "邀请码已过期，请创建新邀请。"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (session.startedAt == Long.MAX_VALUE) failureMessage else "连接已断开，请重新连接。"
            }
            if (current === session) finish(message)
        }
    }

    private fun finish(message: String?) {
        val session = current
        current = null
        mutable.value = ClipboardSyncState.Idle(message)
        if (session != null) {
            val sockets = session.stop()
            session.job?.cancel()
            scope.launch(Dispatchers.IO) { sockets.forEach { runCatching { it.close() } } }
        }
    }

    private suspend fun listen(session: Session) {
        val (context, invitation) = ClipboardSyncProtocol.server()
        val listener = context.serverSocketFactory.createServerSocket() as SSLServerSocket
        session.using(listener) {
            listener.reuseAddress = true
            listener.enabledProtocols = arrayOf("TLSv1.3")
            listener.bind(InetSocketAddress(PORT))
            listener.soTimeout = 1_000
            val addresses = runCatching {
                NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().flatMap { it.inetAddresses.toList() }
                    .filterNot { it.isLoopbackAddress || it.isLinkLocalAddress }
                    .mapNotNull { it.hostAddress }.distinct().sorted()
            }.getOrDefault(emptyList())
            withContext(Dispatchers.Main.immediate) {
                mutable.value = ClipboardSyncState.Invitation(invitation.code, addresses)
            }
            val expires = SystemClock.elapsedRealtime() + INVITATION_LIFETIME_MS
            while (SystemClock.elapsedRealtime() < expires) {
                val socket = try {
                    listener.accept() as SSLSocket
                } catch (_: SocketTimeoutException) {
                    continue
                }
                session.using(socket) peer@{
                    val authenticated = try {
                        val (input, output) = streams(socket)
                        ClipboardSyncProtocol.authenticateHost(input, output, invitation, expires)
                        input to output
                    } catch (_: IOException) {
                        return@peer
                    }
                    listener.close()
                    exchange(session, socket, authenticated.first, authenticated.second)
                }
            }
        }
    }

    private fun streams(socket: SSLSocket): Pair<DataInputStream, DataOutputStream> {
        socket.soTimeout = HANDSHAKE_TIMEOUT_MS
        socket.enabledProtocols = arrayOf("TLSv1.3")
        socket.startHandshake()
        return DataInputStream(socket.inputStream) to DataOutputStream(socket.outputStream)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun exchange(
        session: Session,
        socket: SSLSocket,
        input: DataInputStream,
        output: DataOutputStream,
    ) = coroutineScope {
        withContext(Dispatchers.Main.immediate) {
            session.startedAt = System.currentTimeMillis()
            mutable.value = ClipboardSyncState.Connected
        }
        socket.soTimeout = IDLE_TIMEOUT_MS
        val writer = launch {
            try {
                while (true) {
                    val text = select<String?> {
                        session.outgoing.onReceive { it }
                        onTimeout(HEARTBEAT_MS) { null }
                    }
                    ClipboardSyncProtocol.write(output, text)
                }
            } finally {
                socket.close() // Unblock the reader when writing fails.
            }
        }
        try {
            while (true) {
                val text = ClipboardSyncProtocol.read(input) ?: continue
                withContext(Dispatchers.Main.immediate) { repository.receive(text) }
            }
        } finally {
            writer.cancel()
            socket.close() // Unblock the writer when reading fails.
        }
    }

    private class Session {
        val outgoing = Channel<String>(32)
        var startedAt = Long.MAX_VALUE
        var job: Job? = null
        private val sockets = mutableSetOf<Closeable>()
        private var stopped = false

        suspend fun <T : Closeable> using(socket: T, block: suspend () -> Unit) = socket.use {
            synchronized(this) {
                if (stopped) throw CancellationException()
                sockets.add(socket)
            }
            try {
                block()
            } finally {
                synchronized(this) { sockets.remove(socket) }
            }
        }

        @Synchronized
        fun stop(): List<Closeable> {
            stopped = true
            outgoing.cancel()
            return sockets.toList()
        }
    }

    companion object {
        const val PORT = 47681
        private const val INVITATION_LIFETIME_MS = 5 * 60_000L
        private const val HANDSHAKE_TIMEOUT_MS = 8_000
        private const val HEARTBEAT_MS = 4_000L
        private const val IDLE_TIMEOUT_MS = 16_000

        @Volatile private var instance: ClipboardSync? = null
        fun get(context: Context): ClipboardSync = instance ?: synchronized(this) {
            instance ?: ClipboardSync(ClipboardHistoryRepository.get(context)).also { instance = it }
        }
    }
}
