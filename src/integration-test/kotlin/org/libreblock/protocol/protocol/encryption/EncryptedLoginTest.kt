/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.protocol.encryption

import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import io.netty.channel.Channel
import org.libreblock.LibreBlockSIT
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.channel.SessionChannelHandler
import org.libreblock.protocol.network.session.play.settings.ClientSettingsManager
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.c2s.handshake.HandshakeC2SP
import org.libreblock.protocol.packets.c2s.login.StartC2SP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.versions.Versions
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.spec.X509EncodedKeySpec
import java.util.HexFormat
import java.util.Random
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * A login with key exchange on a real connection: plain up to the applied options, encrypted behind them, with a key for each direction, up to the configuration.
 *
 * The server's side is written on plain JCA without the client's classes, so both can not be wrong in the same way.
 */
@Test(groups = ["network"])
class EncryptedLoginTest {
    private val keys = KeyPairGenerator.getInstance("X25519").generateKeyPair()
    private val cookie = "example:a"

    fun `encrypted login up to the configuration`() = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
        LibreBlockSIT.setup()
        server.soTimeout = 30_000
        val version = Versions["26.4"]!!
        val session = createSession()
        PlaySession::version.field.set(session, version)
        session::util.forceSet(SessionUtil(session))
        session::channels.forceSet(SessionChannelHandler(session))
        session::error.forceSet(DataObserver(null))
        session::settingsManager.forceSet(ClientSettingsManager(session))
        val connection = NetworkConnection(ServerAddress("127.0.0.1", server.localPort), native = false)
        session::connection.forceSet(connection)
        session.cookies[ResourceLocation.of(cookie)] = byteArrayOf(7)
        val name = session.account.username
        connection.connect(session)
        server.accept().use { socket ->
            socket.soTimeout = 30_000
            val end = System.nanoTime() + 30_000_000_000L
            while (connection.state == null) { check(System.nanoTime() < end) { "Not connected" }; Thread.sleep(5) }
            val client = connection.client as NettyClient
            val channel = NettyClient::class.java.getDeclaredField("channel").apply { isAccessible = true }.get(client) as Channel
            try {
                channel.eventLoop().submit { // each packet is encoded in the state it was sent in
                    connection.send(HandshakeC2SP("127.0.0.1", server.localPort, HandshakeC2SP.Actions.PLAY, version.protocolId))
                    connection.state = ProtocolStates.LOGIN
                    connection.send(StartC2SP(name, UUID(1L, 2L), null, UUID(3L, 4L)))
                }.sync()
                val peer = Peer(socket)
                assertEquals(peer.read().readVarInt(), 0, "handshake")
                assertEquals(peer.read().readVarInt(), 0, "login start")

                peer.send { writeVarInt(1); writeLong(SALT); writeString(SERVER); writeVarInt(44); writeBareByteArray(keys.public.encoded); writeBoolean(false) }
                val answer = peer.read()
                assertEquals(answer.readVarInt(), 1, "key answer")
                val clientKey = answer.readByteArray(answer.readVarInt())
                val derived = ServerKeys(keys, clientKey, name, version.protocolId)
                assertEquals(answer.readRemaining(), derived.digest, "digest")

                peer.send { writeVarInt(6); writeByte(1) }
                val applied = peer.read()
                assertEquals(applied.readVarInt(), 5, "options applied, still plain")
                peer.encrypt(derived)
                repeat(20) {
                    peer.send { writeVarInt(5); writeString(cookie) }
                    val reply = peer.read()
                    assertEquals(reply.readVarInt(), 4, "cookie answer")
                    assertEquals(reply.readString(), cookie)
                }
                assertEquals(connection.state, ProtocolStates.LOGIN)

                val profile = UUID(5L, 6L)
                peer.send { writeVarInt(2); writeUUID(profile); writeString("Example"); writeVarInt(0); writeUUID(UUID(7L, 8L)); writeByte(0) }
                val acknowledged = peer.read()
                assertEquals(acknowledged.readVarInt(), 3, "login acknowledged")
                assertEquals(acknowledged.remaining, 0, "login acknowledged has no fields")
                for (channel in listOf("minecraft:brand", "minecraft:mod_list")) {
                    val payload = peer.read()
                    assertEquals(payload.readVarInt(), 2, channel)
                    assertEquals(payload.readString(), channel)
                }
                assertEquals(peer.read().readVarInt(), 0, "client information")
                assertEquals(connection.state, ProtocolStates.CONFIGURATION)

                // the same request with the ids of the configuration
                peer.send { writeVarInt(0); writeString(cookie) }
                val reply = peer.read()
                assertEquals(reply.readVarInt(), 1, "cookie answer in the configuration")
                assertEquals(reply.readString(), cookie)
                assertEquals(session.player.additional.name, "Example")
                assertTrue(client.encrypted)
            } catch (error: Throwable) {
                throw AssertionError("$error", session.error ?: error)
            } finally {
                connection.disconnect()
            }
        }
    }

    private class Peer(socket: Socket) {
        private val input = DataInputStream(socket.getInputStream())
        private val output = socket.getOutputStream()
        private var encrypt: Cipher? = null
        private var decrypt: Cipher? = null

        private fun cipher(mode: Int, key: ByteArray, iv: ByteArray): Cipher {
            return Cipher.getInstance("AES/CFB8/NoPadding").apply { init(mode, SecretKeySpec(key, "AES"), IvParameterSpec(iv)) }
        }

        fun encrypt(keys: ServerKeys) {
            encrypt = cipher(Cipher.ENCRYPT_MODE, keys.toClient, keys.toClientIv)
            decrypt = cipher(Cipher.DECRYPT_MODE, keys.toServer, keys.toServerIv)
        }

        fun send(body: OutByteBuffer.() -> Unit) {
            val packet = OutByteBuffer().apply(body).toArray()
            val frame = OutByteBuffer().apply { writeVarInt(packet.size); writeBareByteArray(packet) }.toArray()
            output.write(encrypt?.update(frame) ?: frame)
            output.flush()
        }

        private fun bytes(length: Int): ByteArray {
            val data = ByteArray(length)
            input.readFully(data)
            return decrypt?.update(data) ?: data
        }

        fun read(): InByteBuffer {
            var length = 0
            var shift = 0
            while (true) {
                val byte = bytes(1)[0].toInt()
                length = length or ((byte and 0x7F) shl shift)
                if (byte and 0x80 == 0) break
                shift += 7
                check(shift < 21) { "Bad frame length" }
            }
            return InByteBuffer(bytes(length))
        }
    }

    /** What the server calculates from its own key pair and the key the client sent. */
    private class ServerKeys(own: KeyPair, clientKey: ByteArray, name: String, protocol: Int) {
        private val shared = KeyAgreement.getInstance("X25519").run {
            init(own.private)
            doPhase(KeyFactory.getInstance("X25519").generatePublic(X509EncodedKeySpec(clientKey)), true)
            generateSecret()
        }

        // HKDF: one extraction, and as no key is longer than a hash, one block for each expansion
        private val extracted = hmac(bytes { writeLong(SALT); write(HexFormat.of().parseHex(SALT_SUFFIX)) }, shared)
        private fun expand(info: String, length: Int) = hmac(extracted, info.toByteArray() + 1).copyOf(length)

        private val names = "a=$SERVER;b=$name"
        val toClient = expand("a_to_b;$names;protocol=$protocol", 16)
        val toServer = expand("b_to_a;$names;protocol=$protocol", 16)

        val digest = hmac(expand("verify;$names", 32), bytes {
            writeInt(protocol)
            writeByte('+'.code)
            writeLong(SALT)
            writeByte('+'.code)
            writeByte(2) // no authentication
            for (part in listOf(SERVER.toByteArray(), own.public.encoded, name.toByteArray(), clientKey)) {
                writeByte('+'.code)
                write(part)
            }
        })

        // the generator is the one of java.util.Random, seeded with the hash of the digest
        private val ivs = ByteArray(32).also { Random(digest.contentHashCode().toLong()).nextBytes(it) }
        val toClientIv = ivs.copyOfRange(0, 16)
        val toServerIv = ivs.copyOfRange(16, 32)

        private fun hmac(key: ByteArray, data: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }
        private fun bytes(body: DataOutputStream.() -> Unit): ByteArray = ByteArrayOutputStream().also { DataOutputStream(it).body() }.toByteArray()
    }

    private companion object {
        const val SERVER = "server"
        const val SALT = 42L
        const val SALT_SUFFIX = "2c57d311d9daf28773382f892c0a48fc5e4ac355533c9a90"
    }
}
