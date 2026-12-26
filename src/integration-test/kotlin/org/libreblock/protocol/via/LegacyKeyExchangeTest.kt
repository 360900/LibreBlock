/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.via

import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import io.netty.channel.Channel
import org.libreblock.LibreBlockSIT
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.network.client.netty.pipeline.encryption.PacketDecryptor
import org.libreblock.protocol.network.network.client.netty.pipeline.encryption.PacketEncryptor
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.channel.SessionChannelHandler
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.c2s.handshake.HandshakeC2SP
import org.libreblock.protocol.packets.c2s.login.StartC2SP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.encryption.CryptManager
import org.libreblock.protocol.versions.Versions
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.DataInputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyPairGenerator
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/** The key exchange of a server older than 26.4 on a real connection: the answer leaves in the clear, everything behind it encrypted, both ways. */
@Test(groups = ["network"])
class LegacyKeyExchangeTest {
    private val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(1024) }.generateKeyPair()
    private val nonce = byteArrayOf(1, 2, 3, 4)
    private val cookie = "example:a"

    fun `the answer is in the clear and what follows is encrypted`() {
        LibreBlockSIT.setup()
        for (protocol in listOf(774, 774, 774, 765, 340, 47)) exchange(protocol)
    }

    private fun exchange(protocol: Int) = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
        server.soTimeout = 30_000
        val session = createSession()
        PlaySession::version.field.set(session, Versions["26.4"]!!)
        session::util.forceSet(SessionUtil(session))
        session::channels.forceSet(SessionChannelHandler(session))
        session::error.forceSet(DataObserver(null))
        val connection = NetworkConnection(ServerAddress("127.0.0.1", server.localPort), native = false, serverProtocol = protocol)
        session::connection.forceSet(connection)
        session.cookies[ResourceLocation.of(cookie)] = byteArrayOf(7)
        connection.connect(session)
        server.accept().use { socket ->
            socket.soTimeout = 30_000
            val end = System.nanoTime() + 30_000_000_000L
            while (connection.state == null) { check(System.nanoTime() < end) { "Not connected" }; Thread.sleep(5) }
            val client = connection.client as NettyClient
            val channel = NettyClient::class.java.getDeclaredField("channel").apply { isAccessible = true }.get(client) as Channel
            val threads = CopyOnWriteArrayList<Boolean>()
            session::connectStatus.observe(this) { if (it == "connect.encrypting") threads += channel.eventLoop().inEventLoop() }
            try {
                channel.eventLoop().submit { // each packet is encoded in the state it was sent in
                    connection.send(HandshakeC2SP("127.0.0.1", server.localPort, HandshakeC2SP.Actions.PLAY, 778))
                    connection.state = ProtocolStates.LOGIN
                    connection.send(StartC2SP("Ab", UUID(1L, 2L), null, UUID(3L, 4L)))
                }.sync()
                val peer = Peer(socket)
                assertEquals(peer.read().readVarInt(), 0, "handshake")
                assertEquals(peer.read().readVarInt(), 0, "login start")

                peer.send {
                    writeVarInt(1)
                    writeString("")
                    writeVarInt(keys.public.encoded.size); writeBareByteArray(keys.public.encoded)
                    writeVarInt(nonce.size); writeBareByteArray(nonce)
                    if (protocol >= 766) writeBoolean(false)
                }
                val answer = peer.read()
                assertEquals(answer.readVarInt(), 1, "key answer of $protocol")
                val secret = decrypt(answer.readByteArray(answer.readVarInt()))
                if (protocol != 759 && protocol != 760) assertEquals(decrypt(answer.readByteArray(answer.readVarInt())), nonce)

                peer.encrypt(secret)
                if (protocol >= 766) {
                    repeat(20) {
                        peer.send { writeVarInt(5); writeString(cookie) }
                        val reply = peer.read()
                        assertEquals(reply.readVarInt(), 4, "cookie answer")
                        assertEquals(reply.readString(), cookie)
                    }
                } else {
                    if (protocol >= 393) {
                        peer.send { writeVarInt(4); writeVarInt(9); writeString("example:query") }
                        val reply = peer.read()
                        assertEquals(reply.readVarInt(), 2, "query answer")
                        assertEquals(reply.readVarInt(), 9)
                    }
                }
                channel.eventLoop().submit {}.sync() // the answer can arrive before the task that sent it ends
                assertEquals(threads.toList(), listOf(true), "encryption is set up on the event loop")
                val pipeline = channel.pipeline()
                assertNotNull(pipeline[PacketEncryptor.NAME])
                assertNotNull(pipeline[PacketDecryptor.NAME])
                assertTrue(client.encrypted)
            } catch (error: Throwable) {
                throw AssertionError("Protocol $protocol: $error", session.error ?: error)
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun decrypt(data: ByteArray): ByteArray = Cipher.getInstance("RSA").apply { init(Cipher.DECRYPT_MODE, keys.private) }.doFinal(data)

    private class Peer(socket: Socket) {
        private var input: InputStream = socket.getInputStream()
        private val output = socket.getOutputStream()
        private var cipher: Cipher? = null
        private var decipher: Cipher? = null

        fun encrypt(secret: ByteArray) {
            assertEquals(secret.size, 16)
            val key = SecretKeySpec(secret, "AES")
            cipher = CryptManager.createNetCipherInstance(Cipher.ENCRYPT_MODE, key)
            decipher = CryptManager.createNetCipherInstance(Cipher.DECRYPT_MODE, key)
        }

        fun send(body: OutByteBuffer.() -> Unit) {
            val packet = OutByteBuffer().apply(body).toArray()
            val frame = OutByteBuffer().apply { writeVarInt(packet.size); writeBareByteArray(packet) }.toArray()
            output.write(cipher?.update(frame) ?: frame)
            output.flush()
        }

        private fun byte(): Int {
            val byte = input.read()
            check(byte >= 0) { "The client closed the connection" }
            return decipher?.update(byteArrayOf(byte.toByte()))?.get(0)?.toInt()?.and(0xFF) ?: byte
        }

        fun read(): InByteBuffer {
            var length = 0
            var shift = 0
            while (true) {
                val byte = byte()
                length = length or ((byte and 0x7F) shl shift)
                if (byte and 0x80 == 0) break
                shift += 7
                check(shift < 21) { "Bad frame length" }
            }
            val data = ByteArray(length)
            DataInputStream(input).readFully(data)
            return InByteBuffer(decipher?.update(data) ?: data)
        }
    }
}
