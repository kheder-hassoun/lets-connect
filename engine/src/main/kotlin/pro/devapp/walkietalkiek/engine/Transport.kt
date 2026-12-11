package pro.devapp.walkietalkiek.engine

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Where the engine's bytes travel. The protocol is identical on every transport:
 * [SocketTransport] uses the phone's normal network (LAN, or a VPN app such as NetBird), and
 * an embedded-NetBird transport carries the same TCP and UDP through its own tunnel.
 */
interface Transport {
    /** Starts listening for control connections; [port] 0 picks a free one. */
    @Throws(IOException::class)
    fun listenTcp(port: Int): TcpServer

    /** Opens the datagram socket audio uses; [port] 0 picks a free one. */
    @Throws(IOException::class)
    fun openUdp(port: Int): UdpEndpoint

    /** Opens a control connection. Blocks up to [timeoutMs]. */
    @Throws(IOException::class)
    fun connectTcp(host: String, port: Int, timeoutMs: Int): TcpStream
}

interface TcpServer : Closeable {
    val localPort: Int
    val isClosed: Boolean

    /** Blocks until a peer connects. Throws [IOException] when closed. */
    @Throws(IOException::class)
    fun accept(): TcpStream
}

interface TcpStream : Closeable {
    val input: InputStream
    val output: OutputStream

    /** Numeric address of the other end. */
    val remoteHost: String

    /**
     * Makes reads fail with a [java.net.SocketTimeoutException] once [ms] have passed
     * (0 = never). Used for the handshake; liveness afterwards is PING/PONG.
     */
    fun setReadTimeout(ms: Int)
}

class UdpMessage(val length: Int, val host: String, val port: Int)

interface UdpEndpoint : Closeable {
    val localPort: Int
    val isClosed: Boolean

    /** Blocks for one datagram, writes it at the start of [buffer]. Throws [IOException] when closed. */
    @Throws(IOException::class)
    fun receive(buffer: ByteArray): UdpMessage

    @Throws(IOException::class)
    fun send(data: ByteArray, host: String, port: Int)
}

/** Plain java.net sockets: the phone's own network stack. */
class SocketTransport : Transport {
    override fun listenTcp(port: Int): TcpServer {
        val server = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(port))
        }
        return object : TcpServer {
            override val localPort get() = server.localPort
            override val isClosed get() = server.isClosed
            override fun accept(): TcpStream = SocketStream(server.accept())
            override fun close() = server.close()
        }
    }

    override fun openUdp(port: Int): UdpEndpoint {
        val socket = DatagramSocket(port)
        return object : UdpEndpoint {
            override val localPort get() = socket.localPort
            override val isClosed get() = socket.isClosed
            override fun receive(buffer: ByteArray): UdpMessage {
                val packet = DatagramPacket(buffer, buffer.size)
                socket.receive(packet)
                return UdpMessage(packet.length, packet.address.hostAddress ?: "?", packet.port)
            }
            override fun send(data: ByteArray, host: String, port: Int) {
                socket.send(DatagramPacket(data, data.size, java.net.InetAddress.getByName(host), port))
            }
            override fun close() = socket.close()
        }
    }

    override fun connectTcp(host: String, port: Int, timeoutMs: Int): TcpStream {
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(host, port), timeoutMs)
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw e
        }
        return SocketStream(socket)
    }

    private class SocketStream(private val socket: Socket) : TcpStream {
        init {
            socket.tcpNoDelay = true
        }
        override val input: InputStream get() = socket.getInputStream()
        override val output: OutputStream get() = socket.getOutputStream()
        override val remoteHost: String get() = socket.inetAddress?.hostAddress ?: "?"
        override fun setReadTimeout(ms: Int) {
            socket.soTimeout = ms
        }
        override fun close() = socket.close()
    }
}
