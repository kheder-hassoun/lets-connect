package pro.devapp.walkietalkiek.netbird

import io.nbbridge.nbbridge.Conn
import io.nbbridge.nbbridge.Listener
import io.nbbridge.nbbridge.Node
import io.nbbridge.nbbridge.Packet
import pro.devapp.walkietalkiek.engine.TcpServer
import pro.devapp.walkietalkiek.engine.TcpStream
import pro.devapp.walkietalkiek.engine.Transport
import pro.devapp.walkietalkiek.engine.UdpEndpoint
import pro.devapp.walkietalkiek.engine.UdpMessage
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.SocketTimeoutException

/**
 * Carries the link protocol through the embedded NetBird tunnel. Nothing here touches the
 * phone's own network stack: listeners and connections live inside NetBird's userspace
 * network, reachable only at this phone's NetBird address.
 */
internal class NetBirdTransport(private val node: Node) : Transport {

    override fun listenTcp(port: Int): TcpServer {
        val listener = io { node.listenTCP(port.toLong()) }
        return GoServer(listener, port)
    }

    override fun openUdp(port: Int): UdpEndpoint {
        val packet = io { node.openUDP(port.toLong()) }
        return GoUdp(packet, port)
    }

    override fun connectTcp(host: String, port: Int, timeoutMs: Int): TcpStream {
        val conn = io { node.dialTCP(host, port.toLong(), timeoutMs.toLong()) }
        return GoStream(conn)
    }

    // The Go side reports every failure as a plain Exception; the engine expects IOException.
    private inline fun <T> io(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw e
    } catch (e: Exception) {
        throw translate(e)
    }

    private class GoServer(private val listener: Listener, override val localPort: Int) : TcpServer {
        @Volatile override var isClosed = false
            private set

        override fun accept(): TcpStream {
            try {
                return GoStream(listener.accept())
            } catch (e: Exception) {
                throw translate(e)
            }
        }

        override fun close() {
            isClosed = true
            runCatching { listener.close() }
        }
    }

    private class GoStream(private val conn: Conn) : TcpStream {
        override val remoteHost: String = hostOf(conn.remoteAddr())

        override val input = object : InputStream() {
            override fun read(): Int {
                val one = ByteArray(1)
                return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (len == 0) return 0
                val data = try {
                    conn.readBytes(len.toLong())
                } catch (e: Exception) {
                    if (isEof(e)) return -1
                    throw translate(e)
                }
                System.arraycopy(data, 0, b, off, data.size)
                return data.size
            }
        }

        override val output = object : OutputStream() {
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

            override fun write(b: ByteArray, off: Int, len: Int) {
                try {
                    conn.write(if (off == 0 && len == b.size) b else b.copyOfRange(off, off + len))
                } catch (e: Exception) {
                    throw translate(e)
                }
            }
        }

        override fun setReadTimeout(ms: Int) {
            try {
                conn.setReadTimeoutMs(ms.toLong())
            } catch (e: Exception) {
                throw translate(e)
            }
        }

        override fun close() {
            runCatching { conn.close() }
        }
    }

    private class GoUdp(private val packet: Packet, override val localPort: Int) : UdpEndpoint {
        @Volatile override var isClosed = false
            private set

        override fun receive(buffer: ByteArray): UdpMessage {
            val data = try {
                packet.receiveBytes(buffer.size.toLong())
            } catch (e: Exception) {
                throw translate(e)
            }
            System.arraycopy(data, 0, buffer, 0, data.size)
            val from = packet.lastSender()
            return UdpMessage(data.size, hostOf(from), from.substringAfterLast(':').toIntOrNull() ?: 0)
        }

        override fun send(data: ByteArray, host: String, port: Int) {
            try {
                packet.sendTo(data, host, port.toLong())
            } catch (e: Exception) {
                throw translate(e)
            }
        }

        override fun close() {
            isClosed = true
            runCatching { packet.close() }
        }
    }

    private companion object {
        /** "100.64.0.5:1234" -> "100.64.0.5"; "[fd00::1]:1234" -> "fd00::1". */
        fun hostOf(address: String): String = address.substringBeforeLast(':').removeSurrounding("[", "]")

        fun isEof(e: Exception): Boolean = e.message?.let { it == "EOF" || it.endsWith(": EOF") } == true

        fun translate(e: Exception): IOException {
            val message = e.message ?: e.javaClass.simpleName
            return if (message.contains("timeout", ignoreCase = true)) {
                SocketTimeoutException(message)
            } else {
                IOException(message, e)
            }
        }
    }
}
