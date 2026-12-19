/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.packets.s2c.login

import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.reflection.ReflectionUtil.field
import io.netty.bootstrap.Bootstrap
import io.netty.bootstrap.ServerBootstrap
import io.netty.channel.Channel
import io.netty.channel.ChannelInboundHandlerAdapter
import io.netty.channel.EventLoopGroup
import io.netty.channel.MultiThreadIoEventLoopGroup
import io.netty.channel.local.LocalAddress
import io.netty.channel.local.LocalChannel
import io.netty.channel.local.LocalIoHandler
import io.netty.channel.local.LocalServerChannel
import org.libreblock.client.server.ServerData
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.AccountCapabilities
import org.libreblock.data.accounts.AccountStates
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.modding.event.events.KickEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.network.client.netty.packet.sender.S2CPacketListener
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.settings.ClientSettingsManager
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import io.netty.channel.embedded.EmbeddedChannel
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.login.ChannelC2SP
import org.libreblock.protocol.packets.c2s.login.EncryptionC2SP
import org.libreblock.protocol.packets.c2s.login.OptionsAppliedC2SP
import org.libreblock.protocol.packets.c2s.login.StartC2SP
import org.libreblock.protocol.packets.registry.PacketMapping
import org.libreblock.protocol.packets.s2c.common.CompressionS2CP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.bytes
import org.libreblock.protocol.protocol.PacketDirections
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.protocol.encryption.CryptManager
import org.libreblock.protocol.protocol.encryption.LoginKeyExchange
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.VersionTypes
import org.libreblock.util.account.microsoft.minecraft.MinecraftAPIError
import org.libreblock.util.account.microsoft.minecraft.MinecraftAPIException
import org.libreblock.util.http.exceptions.AuthenticationException
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.Test
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

@Test(groups = ["network"])
class LoginPacketTest {
    private val VERSION = PlaySession::version.field
    private val CONNECTION = PlaySession::connection.field
    private val ACCOUNT = PlaySession::account.field
    private val ENCODED_TEXTURES = "ewogICJ0aW1lc3RhbXAiIDogMTY5OTcxMDcwMzI3MiwKICAicHJvZmlsZUlkIiA6ICIyNGYwZDRhMjE3ODc0NzYxYWVlZjM5YzkwODI0ZTc0NiIsCiAgInByb2ZpbGVOYW1lIiA6ICJ0aGV3YXRpbmciLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZDcxYzNhZGVmMmVjMGNiNTBlYmVhODg0MDMxOTQ1ZmU2MDRhMDdkNzI5ZjI4ZjE0MWU5MWUzZDZmZGI3NzE1ZiIKICAgIH0KICB9Cn0="

    private fun session(protocol: Int = 778): PlaySession {
        val session = createSession()
        val version = Version("test-$protocol", protocol, protocol, VersionTypes.RELEASE, PacketMapping(PacketDirections.SERVER_TO_CLIENT), PacketMapping(PacketDirections.CLIENT_TO_SERVER))
        VERSION.set(session, version)
        return session
    }

    private fun raw(data: ByteArray): PlayInByteBuffer = PlayInByteBuffer(data, session())

    private fun buffer(protocol: Int = 778, write: OutByteBuffer.() -> Unit): PlayInByteBuffer {
        val data = OutByteBuffer().apply(write).toArray()
        return PlayInByteBuffer(data, session(protocol))
    }

    private fun PlaySession.bytes(packet: org.libreblock.protocol.packets.c2s.PlayC2SPacket): ByteArray {
        val buffer = PlayOutByteBuffer(this)
        packet.write(buffer)
        return buffer.toArray()
    }

    fun `negative property count reads no properties`() {
        val properties = buffer { writeVarInt(-1) }.readPlayerProperties()
        assertEquals(properties, org.libreblock.data.entities.entities.player.properties.PlayerProperties())
        val minimum = PlayInByteBuffer(bytes("80 80 80 80 08"), session()).readPlayerProperties()
        assertEquals(minimum, org.libreblock.data.entities.entities.player.properties.PlayerProperties())
    }

    fun `more than sixteen properties is a decode error`() {
        assertThrows(IllegalArgumentException::class.java) {
            buffer { writeVarInt(17) }.readPlayerProperties()
        }
    }

    fun `login key longer than 384 bytes is a decode error`() {
        assertThrows(IllegalArgumentException::class.java) {
            EncryptionS2CP(buffer {
                writeLong(0)
                writeString("server")
                writeVarInt(385)
                writeBareByteArray(ByteArray(385))
                writeBoolean(true)
            })
        }
    }

    fun `transfer properties`() {
        val transfer = org.libreblock.protocol.packets.s2c.common.TransferS2CP(buffer {
            writeString("h")
            writeVarInt(25565)
            writeVarInt(1)
            writeString("k")
            writeString("v")
        })
        assertEquals(transfer.host, "h")
        assertEquals(transfer.port, 25565)
        assertEquals(transfer.properties, mapOf("k" to "v"))
    }

    fun `transfer with no properties`() {
        val transfer = org.libreblock.protocol.packets.s2c.common.TransferS2CP(buffer {
            writeString("h")
            writeVarInt(25565)
            writeVarInt(0)
        })
        assertEquals(transfer.properties, emptyMap<String, String>())
    }

    fun `transfer with negative property count`() {
        assertThrows(IllegalArgumentException::class.java) {
            org.libreblock.protocol.packets.s2c.common.TransferS2CP(buffer {
                writeString("h")
                writeVarInt(25565)
                writeVarInt(-1)
            })
        }
    }

    fun `apply options`() {
        assertEquals(ApplyOptionsS2CP(raw(bytes("01"))).options, 1.toByte())
        assertEquals(ApplyOptionsS2CP(raw(bytes("03"))).options, 3.toByte())
    }

    fun `options applied`() {
        assertEquals(session().bytes(OptionsAppliedC2SP()), ByteArray(0))
    }

    fun `setup compression`() {
        assertEquals(CompressionS2CP(raw(bytes("80 02"))).threshold, 256)
        assertEquals(CompressionS2CP(raw(bytes("FF FF FF FF 0F"))).threshold, -1)
    }

    fun `login key`() {
        val key = bytes("30 2A 30 05 06 03 2B 65 6E 03 21 00 09") + ByteArray(31)
        val packet = EncryptionS2CP(raw(bytes("00 00 00 00 00 00 00 2A 06") + "server".toByteArray() + bytes("2C") + key + bytes("01")))

        assertEquals(packet.salt, 42L)
        assertEquals(packet.serverId, "server")
        assertEquals(packet.publicKey, key)
        assertEquals(packet.authenticate, true)
    }

    fun `serverbound login key`() {
        val key = bytes("30 2A 30 05 06 03 2B 65 6E 03 21 00 DE 9E DB 7D 7B 7D C1 B4 D3 5B 61 C2 EC E4 35 37 3F 83 43 C8 5B 78 67 4D AD FC 7E 14 6F 88 2B 4F")
        val digest = bytes("FC 4E 45 77 60 6B 98 04 ED 83 5B 68 10 06 4F EA 8F 9D 23 5B FD 35 7B 70 84 F6 29 5A 64 1A 1A E7")

        assertEquals(session().bytes(EncryptionC2SP(key, signature = digest)), bytes("2C") + key + digest)
    }

    fun `login key that is not an XDH key is a decode error`() {
        for (key in listOf(bytes("30 2A 30 05 06 03 2B 65 6E 03 21"), bytes("30 2A 30 05 06 03 2A 86 48 03 21 00 09") + ByteArray(31))) {
            assertThrows(Exception::class.java) {
                EncryptionS2CP(raw(bytes("00 00 00 00 00 00 00 2A 06") + "server".toByteArray() + byteArrayOf(key.size.toByte()) + key + bytes("01")))
            }
        }
    }

    fun `login key on another curve decodes then fails`() {
        val key = bytes("30 42 30 05 06 03 2B 65 6F 03 39 00") + ByteArray(56)
        val packet = EncryptionS2CP(raw(bytes("00 00 00 00 00 00 00 2A 06") + "server".toByteArray() + bytes("44") + key + bytes("01")))

        assertEquals(packet.publicKey, key)
        val publicKey = CryptManager.decodeX25519PublicKey(key)
        assertThrows(Throwable::class.java) {
            LoginKeyExchange.create("Ab", 778, 42, "server", publicKey, true)
        }
    }

    fun `login finished`() {
        val packet = SuccessS2CP(raw(ByteArray(16) + bytes("02 41 62 00") + ByteArray(16) + bytes("02")))

        assertEquals(packet.uuid, UUID(0, 0))
        assertEquals(packet.name, "Ab")
        assertEquals(packet.sessionId, UUID(0, 0))
        assertEquals(packet.options, 2.toByte())
        assertNull(packet.properties!!.textures)
    }

    fun `login finished name is at most sixteen characters`() {
        val body = ByteArray(16) + bytes("10") + "a".repeat(16).toByteArray() + bytes("00") + ByteArray(16) + bytes("00")
        assertEquals(SuccessS2CP(raw(body)).name, "a".repeat(16))
        assertThrows(Throwable::class.java) {
            SuccessS2CP(raw(ByteArray(16) + bytes("11") + "a".repeat(17).toByteArray() + bytes("00") + ByteArray(16) + bytes("00")))
        }
    }

    fun `login finished with a negative property count`() {
        for (count in listOf("FF FF FF FF 0F", "80 80 80 80 08")) {
            val packet = SuccessS2CP(raw(ByteArray(16) + bytes("02 41 62") + bytes(count) + ByteArray(16) + bytes("00")))

            assertEquals(packet.name, "Ab")
            assertEquals(packet.options, 0.toByte())
            assertNull(packet.properties!!.textures)
        }
    }

    fun `hello refuses names longer than sixteen characters`() {
        val accepted = StartC2SP("a".repeat(16), UUID(0, 0), null, UUID(0, 0))
        assertEquals(session().bytes(accepted).size, 33)
        val refused = StartC2SP("a".repeat(17), UUID(0, 0), null, UUID(0, 0))
        assertThrows(IllegalArgumentException::class.java) { session().bytes(refused) }
    }

    private fun loginClient(): Triple<PlaySession, NetworkConnection, NettyClient> {
        val session = session()
        val connection = NetworkConnection(ServerAddress("test"), false)
        CONNECTION.set(session, connection)
        val client = NettyClient(connection, session)
        NetworkConnection::class.java.getDeclaredField("client").apply { isAccessible = true }.set(connection, client)
        connection.state = ProtocolStates.LOGIN
        return Triple(session, connection, client)
    }

    private fun keyPacket(authenticate: Boolean = false): EncryptionS2CP {
        val key = bytes("30 2A 30 05 06 03 2B 65 6E 03 21 00 DE 9E DB 7D 7B 7D C1 B4 D3 5B 61 C2 EC E4 35 37 3F 83 43 C8 5B 78 67 4D AD FC 7E 14 6F 88 2B 4F")
        return EncryptionS2CP(buffer {
            writeLong(42)
            writeString("server")
            writeVarInt(key.size)
            writeBareByteArray(key)
            writeBoolean(authenticate)
        })
    }

    fun `login packets arriving before the key was sent fail`() {
        val (session, _, client) = loginClient()
        keyPacket().handle(session)
        assertFalse(client.loginKeySent)

        val success = SuccessS2CP(buffer {
            writeUUID(UUID(0, 0))
            writeString("Ab")
            writeVarInt(0)
            writeUUID(UUID(0, 0))
            writeByte(0)
        })
        val loginError = expectThrows(IllegalStateException::class.java) { success.handle(session) }
        assertTrue(loginError.message!!.contains("key exchange"))

        val options = ApplyOptionsS2CP(buffer { writeByte(1) })
        val optionsError = expectThrows(IllegalStateException::class.java) { options.handle(session) }
        assertTrue(optionsError.message!!.contains("key exchange"))
    }

    fun `the login key counts as sent at the end of its read`() {
        val (session, connection, client) = loginClient()
        keyPacket().handle(session)
        assertFalse(client.loginKeySent)

        val channel = EmbeddedChannel(client)
        connection.state = ProtocolStates.LOGIN
        channel.pipeline().fireChannelReadComplete()
        assertTrue(client.loginKeySent)
        channel.finishAndReleaseAll()
    }

    private open class JoinAccount(override val capabilities: Set<AccountCapabilities>, val gate: CountDownLatch = CountDownLatch(0)) : Account("Ab", null) {
        override val id = "join"
        override val type = libreblock("join_account")
        override val properties: PlayerProperties? = null
        override val uuid = UUID(0, 1)
        override fun join(serverId: String) = check(gate.await(30, TimeUnit.SECONDS))
        override fun logout() = Unit
        override fun check(latch: AbstractLatch?) = Unit
    }

    private class LiveLogin(val session: PlaySession, val connection: NetworkConnection, val client: NettyClient, val channel: Channel, private val group: EventLoopGroup) : AutoCloseable {
        val sent = CopyOnWriteArrayList<C2SPacket>()

        fun <T> onLoop(action: () -> T): T {
            try {
                return channel.eventLoop().submit<T> { action() }.get(10, TimeUnit.SECONDS)
            } catch (error: ExecutionException) {
                throw error.cause!!
            }
        }

        fun waitFor(condition: () -> Boolean) {
            val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (!onLoop(condition)) {
                check(System.nanoTime() < end) { "Timed out" }
                Thread.sleep(5)
            }
        }

        override fun close() {
            group.shutdownGracefully(0, 1, TimeUnit.SECONDS).sync()
        }
    }

    /** A login client on a real event loop, the thread inbound login packets are handled on. */
    private fun liveLoginClient(account: Account): LiveLogin {
        val session = session()
        ACCOUNT.set(session, account)
        val connection = NetworkConnection(ServerAddress("test"), false)
        CONNECTION.set(session, connection)
        val client = NettyClient(connection, session)
        NetworkConnection::class.java.getDeclaredField("client").apply { isAccessible = true }.set(connection, client)
        val group = MultiThreadIoEventLoopGroup(1, LocalIoHandler.newFactory())
        val address = LocalAddress("login-" + System.nanoTime())
        ServerBootstrap().group(group).channel(LocalServerChannel::class.java).childHandler(ChannelInboundHandlerAdapter()).bind(address).sync()
        val channel = Bootstrap().group(group).channel(LocalChannel::class.java).handler(client).connect(address).sync().channel()
        val login = LiveLogin(session, connection, client, channel, group)
        client.sender += S2CPacketListener { login.sent += it; true }
        login.onLoop { connection.state = ProtocolStates.LOGIN }
        return login
    }

    private fun LiveLogin.kicks(): List<Pair<KickEvent, Boolean>> {
        val kicks = CopyOnWriteArrayList<Pair<KickEvent, Boolean>>()
        session.events.listen<KickEvent> { kicks += it to channel.eventLoop().inEventLoop() }
        return kicks
    }

    fun `an account without encryption fails the session join with a disconnect on the network thread`() {
        IntegratedLanguage.load("en_us")
        liveLoginClient(JoinAccount(emptySet())).use { login ->
            val kicks = login.kicks()
            login.onLoop { keyPacket(authenticate = true).handle(login.session) }

            login.waitFor { kicks.isNotEmpty() }
            val (kick, onNetworkThread) = kicks.single()
            assertEquals(kick.reason.message, "Could not sign in to the server: Your session is invalid, try restarting the game")
            assertFalse(kick.sessionExpired)
            assertTrue(onNetworkThread)
            login.waitFor { login.session.closed && login.connection.state == null }
            assertFalse(login.onLoop { login.client.loginKeySent })
            assertTrue(login.sent.none { it is EncryptionC2SP })
        }
    }

    fun `a session service outage names the outage in the disconnect`() {
        IntegratedLanguage.load("en_us")
        val account = object : JoinAccount(AccountCapabilities.setOfAll()) {
            override fun join(serverId: String) {
                throw AuthenticationException(503, "unreachable")
            }
        }
        liveLoginClient(account).use { login ->
            val kicks = login.kicks()
            login.onLoop { keyPacket(authenticate = true).handle(login.session) }

            login.waitFor { kicks.isNotEmpty() }
            assertEquals(kicks.single().first.reason.message, "Could not sign in to the server: Login servers are unavailable right now. Try again later.")
            assertTrue(kicks.single().second)
            assertFalse(kicks.single().first.sessionExpired)
        }
    }

    fun `a LAN entry goes on after a failed session join`() {
        liveLoginClient(JoinAccount(emptySet())).use { login ->
            login.session.server = ServerData("lan", "127.0.0.1", ServerData.Kinds.LAN)
            val kicks = login.kicks()
            login.onLoop { keyPacket(authenticate = true).handle(login.session) }

            login.waitFor { login.client.loginKeySent }
            assertTrue(kicks.isEmpty())
            assertEquals(login.sent.filterIsInstance<EncryptionC2SP>().size, 1)
        }
    }

    private class RefusedAccount : JoinAccount(AccountCapabilities.setOfAll()) {
        override fun join(serverId: String) {
            throw MinecraftAPIException(403, MinecraftAPIError("/session/minecraft/join", errorType = "ForbiddenOperationException", error = "ForbiddenOperationException", errorMessage = "Invalid token"))
        }
    }

    fun `a refused session token disconnects asking to sign in again`() {
        IntegratedLanguage.load("en_us")
        val account = RefusedAccount()
        liveLoginClient(account).use { login ->
            val kicks = login.kicks()
            login.onLoop { keyPacket(authenticate = true).handle(login.session) }

            login.waitFor { kicks.isNotEmpty() }
            val (kick, onNetworkThread) = kicks.single()
            assertEquals(kick.reason.message, "Could not sign in to the server: Your session is invalid, try restarting the game\nYour sign-in for this account has expired. Choose Sign in again to renew it.")
            assertTrue(kick.sessionExpired)
            assertTrue(onNetworkThread)
            assertEquals(account.state, AccountStates.EXPIRED)
            login.waitFor { login.session.closed && login.connection.state == null }
            assertTrue(login.sent.none { it is EncryptionC2SP })
        }
    }

    fun `a LAN entry goes on after a refused session token`() {
        val account = RefusedAccount()
        liveLoginClient(account).use { login ->
            login.session.server = ServerData("lan", "127.0.0.1", ServerData.Kinds.LAN)
            val kicks = login.kicks()
            login.onLoop { keyPacket(authenticate = true).handle(login.session) }

            login.waitFor { login.client.loginKeySent }
            assertTrue(kicks.isEmpty())
            assertEquals(account.state, AccountStates.EXPIRED)
        }
    }

    /** The session join uses the cached token: it neither checks nor refreshes the account, nor waits for a check or refresh that holds the account. */
    fun `the session join does not wait on the account service`() {
        val calls = CopyOnWriteArrayList<String>()
        val account = object : JoinAccount(AccountCapabilities.setOfAll()) {
            override fun join(serverId: String) {
                calls += "join"
            }

            override fun check(latch: AbstractLatch?) {
                calls += "check"
            }

            override fun tryCheck(latch: AbstractLatch?) {
                calls += "tryCheck"
            }

            override fun refreshSession(): Boolean {
                calls += "refresh"
                return true
            }
        }
        val holding = CountDownLatch(1)
        val release = CountDownLatch(1)
        val refresh = Thread {
            synchronized(account) {
                holding.countDown()
                release.await()
            }
        }.apply { start() }
        try {
            assertTrue(holding.await(10, TimeUnit.SECONDS))
            liveLoginClient(account).use { login ->
                login.onLoop { keyPacket(authenticate = true).handle(login.session) }

                login.waitFor { login.client.loginKeySent }
                assertEquals(calls, listOf("join"))
                assertEquals(login.sent.filterIsInstance<EncryptionC2SP>().size, 1)
            }
        } finally {
            release.countDown()
            refresh.join()
        }
    }

    fun `login finished during the session join fails without waiting for it`() {
        val account = JoinAccount(AccountCapabilities.setOfAll(), CountDownLatch(1))
        liveLoginClient(account).use { login ->
            login.onLoop { keyPacket(authenticate = true).handle(login.session) }
            assertFalse(login.onLoop { login.client.loginKeySent })

            val success = SuccessS2CP(buffer {
                writeUUID(UUID(0, 0))
                writeString("Ab")
                writeVarInt(0)
                writeUUID(UUID(0, 0))
                writeByte(0)
            })
            val error = expectThrows(IllegalStateException::class.java) { login.onLoop { success.handle(login.session) } }
            assertTrue(error.message!!.contains("key exchange"))

            account.gate.countDown()
            login.waitFor { login.client.loginKeySent }
            assertEquals(login.sent.filterIsInstance<EncryptionC2SP>().size, 1)
        }
    }

    fun `custom query answer`() {
        assertEquals(session().bytes(ChannelC2SP(1, null)), bytes("01 00"))
        assertEquals(session().bytes(ChannelC2SP(1, byteArrayOf(0))), bytes("01 01 00"))
    }

    fun `custom query channel identifier and payload bound`() {
        val channel = "0B 6D 69 6E 65 63 72 61 66 74 3A 78"
        assertEquals(ChannelS2CP(PlayInByteBuffer(bytes("00 $channel"), session())).channel.toString(), "minecraft:x")
        assertThrows(Throwable::class.java) { ChannelS2CP(PlayInByteBuffer(bytes("00 0B 6D 69 6E 65 63 72 61 66 74 3A 41"), session())) }
        assertThrows(Throwable::class.java) { ChannelS2CP(PlayInByteBuffer(bytes("00 04 2E 2E 3A 61"), session())) }
        assertEquals(ChannelS2CP(PlayInByteBuffer(bytes("00 $channel") + ByteArray(1048576), session())).data.size, 1048576)
        assertThrows(Throwable::class.java) { ChannelS2CP(PlayInByteBuffer(bytes("00 $channel") + ByteArray(1048577), session())) }
    }

    fun `login finished applies profile properties`() {
        val session = createSession()
        val connection = NetworkConnection(ServerAddress("test"), false)
        CONNECTION.set(session, connection)
        val client = NettyClient(connection, session)
        NetworkConnection::class.java.getDeclaredField("client").apply { isAccessible = true }.set(connection, client)
        PlaySession::class.java.getDeclaredField("settingsManager").apply { isAccessible = true }.set(session, ClientSettingsManager(session))
        connection.state = ProtocolStates.LOGIN
        val uuid = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff")
        val body = OutByteBuffer().apply {
            writeUUID(uuid)
            writeString("ServerName")
            writeVarInt(1)
            writeString("textures")
            writeString(ENCODED_TEXTURES)
            writeBoolean(false)
            writeUUID(UUID(0, 0))
            writeByte(0)
        }.toArray()
        val packet = SuccessS2CP(PlayInByteBuffer(body, session))
        packet.handle(session)
        assertEquals(session.player.additional.name, "ServerName")
        assertEquals(session.player.uuid, uuid)
        assertEquals(session.player.additional.properties?.textures?.name, "thewating")
    }

    fun `login finished allows duplicate textures property`() {
        val encoded = ENCODED_TEXTURES
        val body = OutByteBuffer().apply {
            writeUUID(UUID(0, 0))
            writeString("Ab")
            writeVarInt(2)
            writeString("textures")
            writeString(encoded)
            writeBoolean(false)
            writeString("textures")
            writeString(encoded)
            writeBoolean(false)
            writeUUID(UUID(0, 0))
            writeByte(0)
        }.toArray()
        val packet = SuccessS2CP(PlayInByteBuffer(body, session()))
        assertEquals(packet.properties?.textures?.name, "thewating")
    }

    fun `intention`() {
        val buffer = OutByteBuffer()
        org.libreblock.protocol.packets.c2s.handshake.HandshakeC2SP("a", 25565, org.libreblock.protocol.packets.c2s.handshake.HandshakeC2SP.Actions.PLAY, 778).write(buffer)

        assertEquals(buffer.toArray(), bytes("8A 06 01 61 63 DD 02"))
    }

    fun `intention host is at most 1024 characters`() {
        val buffer = OutByteBuffer()
        org.libreblock.protocol.packets.c2s.handshake.HandshakeC2SP("a".repeat(1024), 25565).write(buffer)
        assertThrows(Throwable::class.java) {
            org.libreblock.protocol.packets.c2s.handshake.HandshakeC2SP("a".repeat(1025), 25565).write(OutByteBuffer())
        }
    }
}
