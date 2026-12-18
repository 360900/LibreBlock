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

package org.libreblock.protocol.packets.configuration

import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import de.bixilon.kutil.reflection.ReflectionUtil.field
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.client.server.ServerData
import org.libreblock.protocol.address.AddressBuilder
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.c2s.common.ChannelC2SP
import org.libreblock.protocol.packets.c2s.common.ResourcepackC2SP
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP
import org.libreblock.protocol.packets.c2s.configuration.AcceptCodeOfConductC2SP
import org.libreblock.protocol.packets.c2s.configuration.KnownPacksC2SP
import org.libreblock.protocol.packets.c2s.configuration.ReadyC2SP
import org.libreblock.protocol.packets.c2s.play.ModListC2SP
import org.libreblock.protocol.packets.c2s.play.chat.CustomClickActionC2SP
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.s2c.S2CPacket
import org.libreblock.protocol.packets.s2c.common.CustomReportDetailsS2CP
import org.libreblock.protocol.packets.s2c.common.FeaturesS2CP
import org.libreblock.protocol.packets.s2c.common.KickS2CP
import org.libreblock.protocol.packets.s2c.common.ServerLinksS2CP
import org.libreblock.protocol.packets.s2c.common.TagsS2CP
import org.libreblock.protocol.packets.s2c.common.TransferS2CP
import org.libreblock.protocol.packets.s2c.configuration.CodeOfConductS2CP
import org.libreblock.protocol.packets.s2c.configuration.KnownPacksS2CP
import org.libreblock.protocol.packets.s2c.configuration.RegistriesS2CP
import org.libreblock.protocol.packets.s2c.configuration.ShowDialogS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.versions.Versions
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.ByteArrayOutputStream

@Test(groups = ["network"])
class ConfigurationPacketTest {
    private val setup = org.libreblock.test.IT.VERSION
    private val version = Versions["26.4"]!!
    private val session = createSession()
    private val connection = PlaySession::connection.field

    private fun configSession(): PlaySession {
        return createSession().also {
            connection.set(it, NetworkConnection(ServerAddress("test"), false).apply { state = ProtocolStates.CONFIGURATION })
        }
    }

    private fun hex(text: String): ByteArray {
        val clean = text.replace(Regex("\\s+"), "")
        return ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    private fun ByteArray.concat(other: ByteArray): ByteArray {
        val out = ByteArray(size + other.size)
        copyInto(out)
        other.copyInto(out, size)
        return out
    }

    private fun zeros(count: Int) = ByteArray(count)

    private fun repeatBytes(pattern: ByteArray, count: Int): ByteArray {
        val out = ByteArray(pattern.size * count)
        for (index in 0 until count) pattern.copyInto(out, index * pattern.size)
        return out
    }

    private fun decodeS2C(body: ByteArray, target: PlaySession = session): S2CPacket {
        val buffer = InByteBuffer(body)
        val id = buffer.readVarInt()
        val type = version.s2c[ProtocolStates.CONFIGURATION, id] ?: throw IllegalArgumentException("Unknown clientbound packet id $id")
        return type.factory!!.create(PlayInByteBuffer(ArbitraryByteArray(buffer.offset, body.size - buffer.offset, body), target)) as S2CPacket
    }

    private fun decodeC2S(body: ByteArray, target: PlaySession = session): C2SPacket {
        val buffer = InByteBuffer(body)
        val id = buffer.readVarInt()
        version.c2s[ProtocolStates.CONFIGURATION, id] ?: throw IllegalArgumentException("Unknown serverbound packet id $id")
        val packet = PlayInByteBuffer(ArbitraryByteArray(buffer.offset, body.size - buffer.offset, body), target)
        val decoded: C2SPacket = when (id) {
            0 -> SettingsC2SP(packet)
            2 -> ChannelC2SP(packet)
            3 -> ReadyC2SP()
            6 -> ResourcepackC2SP(packet)
            7 -> KnownPacksC2SP(packet)
            8 -> CustomClickActionC2SP(packet)
            9 -> AcceptCodeOfConductC2SP()
            else -> throw IllegalArgumentException("No decoder for serverbound packet id $id")
        }
        require(packet.offset - packet.data.offset == packet.data.size) { "extra packet data" }
        return decoded
    }

    private fun encodeC2S(name: String, packet: C2SPacket): ByteArray {
        val type = DefaultPackets.C2S[ProtocolStates.CONFIGURATION]!![name]!!
        val id = version.c2s[ProtocolStates.CONFIGURATION, type]
        val buffer = PlayOutByteBuffer(session)
        buffer.writeVarInt(id)
        (packet as PlayC2SPacket).write(buffer)
        return buffer.toArray()
    }

    private fun encodeS2C(name: String, packet: (PlayOutByteBuffer) -> Unit): ByteArray {
        val type = DefaultPackets.S2C[ProtocolStates.CONFIGURATION]!![name]!!
        val id = version.s2c[ProtocolStates.CONFIGURATION, type]
        val buffer = PlayOutByteBuffer(session)
        buffer.writeVarInt(id)
        packet(buffer)
        return buffer.toArray()
    }

    private fun assertBody(expected: ByteArray, actual: ByteArray, message: String? = null) {
        assertEquals(actual.toList(), expected.toList(), message)
    }

    private fun clientboundCustomPayload(serverbound: Boolean, channel: String, data: ByteArray): ByteArray {
        val out = OutByteBuffer()
        out.writeVarInt(if (serverbound) 2 else 1)
        out.writeResourceLocation(ResourceLocation.of(channel))
        out.writeBareByteArray(data)
        return out.toArray()
    }

    private fun serverboundCustomPayload(channel: String, data: ByteArray) = clientboundCustomPayload(true, channel, data)

    private fun dialogVectors(): List<Triple<String, String, ByteArray>> {
        val stream = javaClass.getResourceAsStream("/protocol/login-configuration-dialog-vectors.tsv")!!
        return stream.bufferedReader().readLines().filter { it.isNotBlank() }.map {
            val parts = it.split('\t')
            Triple(parts[0], parts[1], hex(parts[2]))
        }
    }

    fun `framing rejects unknown ids and extra data`() {
        assertThrows { decodeS2C(hex("16")) }
        assertThrows { decodeC2S(hex("0A")) }
        assertThrows { decodeC2S(hex("02 0F 6D 69 6E 65 63 72 61 66 74 3A 62 72 61 6E 64 01 78 00")) }
        assertThrows { decodeC2S(hex("03 00")) }
    }

    fun `transfer encoding and decoding`() {
        val withProperties = decodeS2C(hex("0C 01 68 DD C7 01 01 01 6B 01 76")) as TransferS2CP
        assertBody(hex("0C 01 68 DD C7 01 01 01 6B 01 76"), encodeS2C("transfer") { withProperties.write(it) })
        assertEquals(withProperties.host, "h")
        assertEquals(withProperties.port, 25565)
        assertEquals(withProperties.properties, mapOf("k" to "v"))

        val empty = decodeS2C(hex("0C 01 68 DD C7 01 00")) as TransferS2CP
        assertBody(hex("0C 01 68 DD C7 01 00"), encodeS2C("transfer") { empty.write(it) })
        assertEquals(empty.properties, emptyMap<String, String>())

        assertThrows { decodeS2C(hex("0C 01 68 DD C7 01 FF FF FF FF 0F")) }

        val repeated = decodeS2C(hex("0C 01 68 DD C7 01 02 01 6B 01 61 01 6B 01 62")) as TransferS2CP
        assertEquals(repeated.properties, mapOf("k" to "b"))
        assertBody(hex("0C 01 68 DD C7 01 01 01 6B 01 62"), encodeS2C("transfer") { repeated.write(it) })
    }

    fun `transfer maps to a new connection`() {
        fun transfer(hex: String, resolvedHost: String, resolvedPort: Int) =
            (decodeS2C(hex(hex)) as TransferS2CP).let { AddressBuilder.transfer(it.host, it.port, it.properties, resolvedHost, resolvedPort) }

        assertEquals(transfer("0C 01 68 DD C7 01 01 01 6B 01 76", "r", 25565), org.libreblock.protocol.address.HandshakeAddress("r?k=v&_o=h%3A25565", 25565, 3))
        assertEquals(transfer("0C 01 68 DD C7 01 01 01 6B 03 61 20 62", "h", 25565), org.libreblock.protocol.address.HandshakeAddress("h?k=a+b", 25565, 3))
        assertEquals(transfer("0C 01 68 DD C7 01 01 01 6B 00", "h", 25565), org.libreblock.protocol.address.HandshakeAddress("h?k", 25565, 3))
        assertEquals(transfer("0C 01 68 DD C7 01 01 02 5F 6F 05 6F 6C 64 3A 31", "h", 25565), org.libreblock.protocol.address.HandshakeAddress("h", 25565, 3))
        assertEquals(transfer("0C 01 68 DD C7 01 00", "h", 25566), org.libreblock.protocol.address.HandshakeAddress("h?_o=h%3A25565", 25566, 3))
        assertThrows { AddressBuilder.transfer("h", 70000, emptyMap(), "h", 70000) }
        assertThrows { AddressBuilder.transfer("h:25565", 25565, emptyMap(), "h", 25565) }
    }

    fun `transfer fails without a multiplayer server entry`() {
        val local = createSession()
        local.connection.connect(local)
        var invoked = false
        local.transferHandler = { _, _, _ -> invoked = true }
        assertThrows(IllegalStateException::class.java) {
            (decodeS2C(hex("0C 01 68 DD C7 01 00"), local) as TransferS2CP).handle(local)
        }
        assertEquals(invoked, false)
        assertEquals(local.connection.active, true)

        val singleplayer = createSession()
        val conn = NetworkConnection(ServerAddress("127.0.0.1"), native = true).apply { state = ProtocolStates.CONFIGURATION }
        connection.set(singleplayer, conn)
        singleplayer.transferHandler = { _, _, _ -> invoked = true }
        assertThrows(IllegalStateException::class.java) {
            (decodeS2C(hex("0C 01 68 DD C7 01 00"), singleplayer) as TransferS2CP).handle(singleplayer)
        }
        assertEquals(invoked, false)
        assertFalse(singleplayer.transferring)
        assertEquals(conn.state, ProtocolStates.CONFIGURATION)
        assertTrue(conn.active)

        val multiplayer = createSession()
        connection.set(multiplayer, NetworkConnection(ServerAddress("127.0.0.1"), native = true))
        multiplayer.server = ServerData("h", "127.0.0.1")
        multiplayer.transferHandler = null
        assertThrows(IllegalStateException::class.java) {
            (decodeS2C(hex("0C 01 68 DD C7 01 00"), multiplayer) as TransferS2CP).handle(multiplayer)
        }
        assertFalse(multiplayer.transferring)
    }

    fun `custom payload bounds`() {
        val unknown = "minecraft:x"
        assertBody(
            clientboundCustomPayload(false, unknown, zeros(1048576)),
            clientboundCustomPayload(false, unknown, zeros(1048576)),
        )
        decodeS2C(clientboundCustomPayload(false, unknown, zeros(1048576)))
        assertThrows { decodeS2C(clientboundCustomPayload(false, unknown, zeros(1048577))) }
        decodeC2S(serverboundCustomPayload(unknown, zeros(32767)))
        assertThrows { decodeC2S(serverboundCustomPayload(unknown, zeros(32768))) }

        val brand = ResourceLocation.of("minecraft:brand")
        val x = OutByteBuffer().apply { writeString("x") }.toArray()
        assertBody(hex("02 0F 6D 69 6E 65 63 72 61 66 74 3A 62 72 61 6E 64 01 78"), encodeC2S("custom_payload", ChannelC2SP(brand, x)))
        val emptyMods = OutByteBuffer().apply { writeVarInt(0) }.toArray()
        assertBody(hex("02 12 6D 69 6E 65 63 72 61 66 74 3A 6D 6F 64 5F 6C 69 73 74 00"), encodeC2S("custom_payload", ChannelC2SP(ResourceLocation.of("minecraft:mod_list"), emptyMods)))
    }

    fun `known custom payload channels reject extra data and preserve the mod list`() {
        fun channel(channel: String, payload: ByteArray): PlayInByteBuffer {
            val out = OutByteBuffer()
            out.writeResourceLocation(ResourceLocation.of(channel))
            out.writeBareByteArray(payload)
            return PlayInByteBuffer(out.toArray(), session)
        }
        assertThrows {
            ChannelC2SP(channel("minecraft:brand", OutByteBuffer().apply { writeString("x") }.toArray() + byteArrayOf(0)))
        }
        assertThrows { ChannelC2SP(channel("minecraft:mod_list", byteArrayOf(0, 0))) }

        val raw = OutByteBuffer().apply {
            writeVarInt(2)
            writeResourceLocation(ResourceLocation.of("a:a"))
            writeVarInt(1)
            writeResourceLocation(ResourceLocation.of("a:b"))
            writeString("1")
            writeResourceLocation(ResourceLocation.of("a:a"))
            writeVarInt(2)
            writeResourceLocation(ResourceLocation.of("a:b"))
            writeString("2")
            writeResourceLocation(ResourceLocation.of("a:c"))
            writeString("3")
        }.toArray()
        val decoded = decodeC2S(serverboundCustomPayload("minecraft:mod_list", raw)) as ChannelC2SP
        assertEquals(decoded.data.toList(), raw.toList())

        assertThrows {
            encodeC2S("custom_payload", ModListC2SP(mapOf(ResourceLocation.of("a:a") to mapOf(ResourceLocation.of("a:b") to "a".repeat(129)))))
        }
        encodeC2S("custom_payload", ModListC2SP(mapOf(ResourceLocation.of("a:a") to mapOf(ResourceLocation.of("a:b") to "a".repeat(128)))))
    }

    fun `brand and mod list bounds`() {
        val brand = ResourceLocation.of("minecraft:brand")
        val big = "a".repeat(32767)
        val bigData = OutByteBuffer().apply { writeString(big) }.toArray()
        val bigBody = encodeC2S("custom_payload", ChannelC2SP(brand, bigData))
        decodeC2S(bigBody)
        assertThrows { encodeC2S("custom_payload", ChannelC2SP(brand, OutByteBuffer().apply { writeString("a".repeat(32768)) }.toArray())) }
        assertThrows { decodeC2S(serverboundCustomPayload("minecraft:brand", OutByteBuffer().apply { writeString("a".repeat(32768)) }.toArray())) }

        fun modList(mods: Int, properties: Int = 0, valueLength: Int = 0, outerOverride: Int? = null, innerOverride: Int? = null): ByteArray {
            val out = OutByteBuffer()
            if (outerOverride != null) out.writeVarInt(outerOverride) else out.writeVarInt(mods)
            if (outerOverride == null) for (mod in 0 until mods) {
                out.writeResourceLocation(ResourceLocation.of("a:a"))
                if (innerOverride != null) out.writeVarInt(innerOverride) else out.writeVarInt(properties)
                if (innerOverride == null) for (property in 0 until properties) {
                    out.writeResourceLocation(ResourceLocation.of("a:a"))
                    out.writeString("a".repeat(valueLength))
                }
            }
            return out.toArray()
        }

        decodeC2S(serverboundCustomPayload("minecraft:mod_list", modList(8192)))
        assertThrows { decodeC2S(serverboundCustomPayload("minecraft:mod_list", modList(8193))) }
        assertThrows { decodeC2S(serverboundCustomPayload("minecraft:mod_list", modList(0, outerOverride = -1))) }
        decodeC2S(serverboundCustomPayload("minecraft:mod_list", modList(1, properties = 32)))
        assertThrows { decodeC2S(serverboundCustomPayload("minecraft:mod_list", modList(1, properties = 33))) }
        assertThrows { decodeC2S(serverboundCustomPayload("minecraft:mod_list", modList(1, innerOverride = -1))) }
        decodeC2S(serverboundCustomPayload("minecraft:mod_list", modList(1, properties = 1, valueLength = 128)))
        assertThrows { decodeC2S(serverboundCustomPayload("minecraft:mod_list", modList(1, properties = 1, valueLength = 129))) }
    }

    private fun clickAction(nbt: ByteArray, declared: Int = nbt.size, trailing: ByteArray = ByteArray(0)): ByteArray {
        val out = OutByteBuffer()
        out.writeVarInt(8)
        out.writeResourceLocation(ResourceLocation.of("minecraft:x"))
        out.writeVarInt(declared)
        out.writeBareByteArray(nbt)
        out.writeBareByteArray(trailing)
        return out.toArray()
    }

    private fun nbtInt(value: Int) = byteArrayOf((value ushr 24).toByte(), (value ushr 16).toByte(), (value ushr 8).toByte(), value.toByte())

    fun `custom click action lengths`() {
        val id = ResourceLocation.of("minecraft:x")
        assertBody(hex("08 0B 6D 69 6E 65 63 72 61 66 74 3A 78 01 00"), encodeC2S("custom_click_action", CustomClickActionC2SP(id, null)))
        assertBody(hex("08 0B 6D 69 6E 65 63 72 61 66 74 3A 78 02 0A 00"), encodeC2S("custom_click_action", CustomClickActionC2SP(id, emptyMap<String, Any>())))
        val empty = decodeC2S(hex("08 0B 6D 69 6E 65 63 72 61 66 74 3A 78 02 0A 00")) as CustomClickActionC2SP
        assertBody(hex("08 0B 6D 69 6E 65 63 72 61 66 74 3A 78 02 0A 00"), encodeC2S("custom_click_action", empty))

        val ignored = decodeC2S(hex("08 0B 6D 69 6E 65 63 72 61 66 74 3A 78 02 00 00")) as CustomClickActionC2SP
        assertBody(hex("08 0B 6D 69 6E 65 63 72 61 66 74 3A 78 01 00"), encodeC2S("custom_click_action", ignored))
        assertThrows { decodeC2S(hex("08 0B 6D 69 6E 65 63 72 61 66 74 3A 78 01 00 00")) }
        val trailing = clickAction(byteArrayOf(0), declared = 1, trailing = byteArrayOf(0))
        assertThrows { CustomClickActionC2SP(PlayInByteBuffer(ArbitraryByteArray(1, trailing.size - 1, trailing), session)) }
        assertThrows { decodeC2S(hex("08 0B 6D 69 6E 65 63 72 61 66 74 3A 78 00")) }
        assertThrows { decodeC2S(clickAction(byteArrayOf(0), declared = -1)) }

        val max = byteArrayOf(0) + zeros(65535)
        decodeC2S(clickAction(max, declared = 65536))
        assertThrows { decodeC2S(clickAction(byteArrayOf(0), declared = 65537)) }
        assertThrows { decodeC2S(clickAction(byteArrayOf(0x0A), declared = 1)) }
        assertThrows { decodeC2S(clickAction(byteArrayOf(0x0A, 0, 0), declared = 4)) }
        encodeC2S("custom_click_action", CustomClickActionC2SP(id, ByteArray(65531)))
        assertThrows { encodeC2S("custom_click_action", CustomClickActionC2SP(id, ByteArray(65532))) }
    }

    fun `custom click action quota vectors`() {
        fun byteArrayTag(length: Int) = byteArrayOf(0x07) + nbtInt(length) + zeros(length)
        decodeC2S(clickAction(byteArrayTag(32744), declared = 32749))
        assertThrows { decodeC2S(clickAction(byteArrayTag(32745), declared = 32750)) }
        decodeC2S(clickAction(byteArrayOf(0x08) + byteArrayOf(0x3F, 0xEE.toByte()) + "a".repeat(16366).toByteArray(), declared = 16369))
        assertThrows { decodeC2S(clickAction(byteArrayOf(0x08) + byteArrayOf(0x3F, 0xEF.toByte()) + "a".repeat(16367).toByteArray(), declared = 16370)) }

        fun compoundChain(levels: Int): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(0x0A)
            repeat(levels - 1) {
                out.write(0x0A)
                out.write(0)
                out.write(0)
            }
            repeat(levels) { out.write(0) }
            return out.toByteArray()
        }

        decodeC2S(clickAction(compoundChain(16)))
        assertThrows { decodeC2S(clickAction(compoundChain(17))) }

        fun compoundChainWithPrimitive(levels: Int): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(0x0A)
            repeat(levels - 1) {
                out.write(0x0A)
                out.write(0)
                out.write(0)
            }
            out.write(byteArrayOf(0x01, 0, 0, 0))
            repeat(levels) { out.write(0) }
            return out.toByteArray()
        }
        decodeC2S(clickAction(compoundChainWithPrimitive(16)))
        assertThrows { decodeC2S(clickAction(compoundChainWithPrimitive(17))) }

        val wide = ByteArrayOutputStream()
        wide.write(0x0A)
        for (c in 'a'..'p') {
            wide.write(0x0A)
            wide.write(0)
            wide.write(1)
            wide.write(c.code)
            wide.write(0)
        }
        wide.write(0)
        decodeC2S(clickAction(wide.toByteArray()))

        val lists = ByteArrayOutputStream()
        lists.write(0x09)
        repeat(15) {
            lists.write(0x09)
            lists.write(0)
            lists.write(0)
            lists.write(0)
            lists.write(1)
        }
        lists.write(byteArrayOf(0, 0, 0, 0, 0))
        decodeC2S(clickAction(lists.toByteArray()))

        fun listChainWithPrimitive(levels: Int): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(0x09)
            repeat(levels - 1) {
                out.write(0x09)
                out.write(0)
                out.write(0)
                out.write(0)
                out.write(1)
            }
            out.write(byteArrayOf(0x01, 0, 0, 0, 1, 0))
            return out.toByteArray()
        }
        decodeC2S(clickAction(listChainWithPrimitive(16)))
        assertThrows { decodeC2S(clickAction(listChainWithPrimitive(17))) }

        fun nbtString(value: String): ByteArray = byteArrayOf((value.length ushr 8).toByte(), value.length.toByte()) + value.toByteArray()
        fun compoundWithArrays(third: Int): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(0x0A)
            fun entry(key: String, arrayLength: Int) {
                out.write(0x07)
                out.write(nbtString(key))
                out.write(nbtInt(arrayLength))
                out.write(zeros(arrayLength))
            }
            entry("a".repeat(500), 10000)
            entry("a".repeat(500), 10000)
            entry("b".repeat(500), third)
            out.write(0)
            return out.toByteArray()
        }
        decodeC2S(clickAction(compoundWithArrays(9492)))
        assertThrows { decodeC2S(clickAction(compoundWithArrays(9493))) }

        fun listOfByteArrays(length: Int): ByteArray = byteArrayOf(0x09, 0x07, 0, 0, 0, 1) + nbtInt(length) + zeros(length)
        decodeC2S(clickAction(listOfByteArrays(32704)))
        assertThrows { decodeC2S(clickAction(listOfByteArrays(32705))) }
    }

    fun `custom click action primitive accounting`() {
        assertThrows { decodeC2S(clickAction(byteArrayOf(0x07) + nbtInt(-1))) }
        assertThrows { decodeC2S(clickAction(byteArrayOf(0x09, 0, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()))) }
        assertThrows { decodeC2S(clickAction(byteArrayOf(0x09, 0, 0, 0, 0, 1))) }

        val intArray = byteArrayOf(0x0B) + nbtInt(8186) + zeros(32744)
        decodeC2S(clickAction(intArray))
        assertThrows { decodeC2S(clickAction(byteArrayOf(0x0B) + nbtInt(8187) + zeros(32748))) }

        val longArray = byteArrayOf(0x0C) + nbtInt(4093) + zeros(32744)
        decodeC2S(clickAction(longArray))
        assertThrows { decodeC2S(clickAction(byteArrayOf(0x0C) + nbtInt(4094) + zeros(32752))) }

        fun mixed(arrayLength: Int): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(0x0A)
            fun primitive(type: Int, key: String, value: ByteArray) {
                out.write(type)
                out.write(0)
                out.write(1)
                out.write(key[0].code)
                out.write(value)
            }
            primitive(0x01, "a", byteArrayOf(0))
            primitive(0x02, "b", byteArrayOf(0, 0))
            primitive(0x03, "c", nbtInt(0))
            primitive(0x04, "d", zeros(8))
            primitive(0x05, "e", nbtInt(0))
            primitive(0x06, "f", zeros(8))
            out.write(0x07)
            out.write(0)
            out.write(1)
            out.write('g'.code)
            out.write(nbtInt(arrayLength))
            out.write(zeros(arrayLength))
            out.write(0)
            return out.toByteArray()
        }
        decodeC2S(clickAction(mixed(32159)))
        assertThrows { decodeC2S(clickAction(mixed(32160))) }

        decodeC2S(clickAction(byteArrayOf(0x08) + byteArrayOf(0x7F, 0xDC.toByte()) + "\u00e9".repeat(16366).toByteArray(Charsets.UTF_8)))
        assertThrows { decodeC2S(clickAction(byteArrayOf(0x08) + byteArrayOf(0x7F, 0xDE.toByte()) + "\u00e9".repeat(16367).toByteArray(Charsets.UTF_8))) }
    }

    fun `known packs`() {
        decodeS2C(hex("0F 00"))
        decodeS2C(hex("0F 41") + ByteArray(65 * 3))
        decodeC2S(hex("07 40") + ByteArray(64 * 3))
        assertThrows { decodeC2S(hex("07 41") + ByteArray(65 * 3)) }
        assertThrows { decodeC2S(hex("07 FF FF FF FF 0F")) }
    }

    fun `custom report details`() {
        decodeS2C(hex("10 20") + (1..32).fold(ByteArray(0)) { acc, _ -> acc.concat(hex("01 61 00")) })
        assertThrows { decodeS2C(hex("10 21") + ByteArray(33 * 3)) }
        decodeS2C(hex("10 01 80 01") + "a".repeat(128).toByteArray() + byteArrayOf(0))
        assertThrows { decodeS2C(hex("10 01 81 01") + "a".repeat(129).toByteArray() + byteArrayOf(0)) }
        decodeS2C(hex("10 01 01 61 80 20") + "b".repeat(4096).toByteArray())
        assertThrows { decodeS2C(hex("10 01 01 61 81 20") + "b".repeat(4097).toByteArray()) }
    }

    fun `code of conduct`() {
        val packet = decodeS2C(hex("14 03 61 62 63")) as CodeOfConductS2CP
        assertEquals(packet.codeOfConduct, "abc")
        assertBody(hex("14 03 61 62 63"), encodeS2C("code_of_conduct") { packet.write(it) })
        assertBody(hex("09"), encodeC2S("accept_code_of_conduct", AcceptCodeOfConductC2SP()))
        assertThrows { decodeC2S(hex("09 00")) }
    }

    fun `enabled features collapse duplicates`() {
        val packet = decodeS2C(hex("0D 02 03 61 3A 62 03 61 3A 62")) as FeaturesS2CP
        assertEquals(packet.features.map { it.toString() }, listOf("a:b"))
        assertBody(hex("0D 01 03 61 3A 62"), encodeS2C("update_enabled_features") { packet.write(it) })
    }

    fun `update tags keep the last value`() {
        val tag = decodeS2C(hex("0E 01 03 61 3A 62 02 03 63 3A 64 01 01 03 63 3A 64 01 02")) as TagsS2CP
        assertBody(hex("0E 01 03 61 3A 62 01 03 63 3A 64 01 02"), encodeS2C("update_tags") { tag.write(it) })

        val registry = decodeS2C(hex("0E 02 03 61 3A 62 01 03 63 3A 64 01 01 03 61 3A 62 01 03 65 3A 66 01 02")) as TagsS2CP
        assertBody(hex("0E 01 03 61 3A 62 01 03 65 3A 66 01 02"), encodeS2C("update_tags") { registry.write(it) })
    }

    fun `client information normalizes ids`() {
        fun roundtrip(body: String): ByteArray {
            val packet = decodeC2S(hex(body)) as SettingsC2SP
            return encodeC2S("client_information", packet)
        }
        assertBody(hex("00 01 61 02 00 01 00 00 00 00 00"), roundtrip("00 01 61 02 03 01 00 00 00 00 00"))
        assertBody(hex("00 01 61 02 02 01 00 00 00 00 00"), roundtrip("00 01 61 02 FF FF FF FF 0F 01 00 00 00 00 03"))
        assertBody(hex("00 01 61 02 00 01 00 00 00 00 02"), roundtrip("00 01 61 02 00 01 00 00 00 00 FF FF FF FF 0F"))
        assertBody(hex("00 01 61 02 00 01 00 00 00 00 00"), roundtrip("00 01 61 02 00 01 00 02 00 00 00"))
        assertEquals(encodeC2S("client_information", SettingsC2SP("a".repeat(17), true, 2, SettingsC2SP.ChatModes.EVERYTHING, emptyArray(), org.libreblock.data.entities.entities.player.Arms.LEFT, false, false)), hex("00 11") + "a".repeat(17).toByteArray() + hex("02 00 01 00 00 00 00 00"))
        assertThrows { decodeC2S(hex("00 11") + "a".repeat(17).toByteArray() + hex("02 00 01 00 00 00 00 00")) }
    }

    fun `server links normalize built-in labels`() {
        val packet = decodeS2C(hex("11 01 01 0A 01 78")) as ServerLinksS2CP
        assertEquals((packet.links[0].label as ServerLinksS2CP.Label.BuiltIn).id, 0)
    }

    fun `resource pack results`() {
        assertThrows { decodeC2S(hex("06 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 08")) }
        assertThrows { decodeC2S(hex("06 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 FF FF FF FF 0F")) }
    }

    fun `registry data quota`() {
        assertThrows { decodeS2C(hex("07 01 61 01 01 62 01 00")) }
        decodeS2C(hex("07 01 61 01 01 62 01 07 00 1F FF E8") + zeros(2097128))
        assertThrows { decodeS2C(hex("07 01 61 01 01 62 01 07 00 1F FF E9") + zeros(2097129)) }

        fun nested(levels: Int): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(hex("07 01 61 01 01 62 01 0A"))
            repeat(levels - 1) {
                out.write(0x0A)
                out.write(0)
                out.write(0)
            }
            out.write(zeros(levels))
            return out.toByteArray()
        }
        decodeS2C(nested(512))
        assertThrows { decodeS2C(nested(513)) }
        decodeS2C(hex("07 01 61 01 01 62 01 0A") + repeatBytes(hex("0A 00 00"), 511) + hex("01 00 00 00") + zeros(512))
        assertThrows { decodeS2C(hex("07 01 61 01 01 62 01 0A") + repeatBytes(hex("0A 00 00"), 512) + hex("01 00 00 00") + zeros(513)) }
    }

    fun `show dialog rejects registry bound item components`() {
        val dialog = mapOf(
            "type" to "minecraft:notice",
            "title" to "t",
            "body" to mapOf(
                "type" to "minecraft:item",
                "item" to mapOf(
                    "id" to "minecraft:stone",
                    "components" to mapOf("minecraft:enchantments" to mapOf("minecraft:sharpness" to 1)),
                ),
            ),
        )
        val out = PlayOutByteBuffer(session)
        out.writeVarInt(19)
        out.writeNBT(dialog)
        assertThrows { decodeS2C(out.toArray(), configSession()) }
    }

    fun `show dialog vectors`() {
        for ((index, vector) in dialogVectors().withIndex()) {
            val (_, expected, body) = vector
            try {
                if (expected == "ok") {
                    decodeS2C(body, configSession())
                } else {
                    assertThrows { decodeS2C(body, configSession()) }
                }
            } catch (error: Throwable) {
                throw AssertionError("vector $index (${vector.first}) failed", error)
            }
        }
    }

    fun `show dialog depth and quota`() {
        val title = hex("13 0A 08 00 04 74 79 70 65 00 06 6E 6F 74 69 63 65 08 00 05 74 69 74 6C 65 00 00")
        decodeS2C(title + repeatBytes(hex("0A 00 01 78"), 511) + zeros(512))
        decodeS2C(title + repeatBytes(hex("0A 00 01 78"), 511) + hex("01 00 01 78 01") + zeros(512))
        assertThrows { decodeS2C(title + repeatBytes(hex("0A 00 01 78"), 512) + zeros(513)) }

        decodeS2C(title + hex("07 00 01 78 00 1F FF E9") + zeros(2097129) + byteArrayOf(0))
    }

    fun `text components depth and quota`() {
        decodeS2C(hex("02 0A 08 00 04 74 65 78 74 00 00 07 00 01 78 00 1F FF E9") + zeros(2097129) + byteArrayOf(0), configSession())
        decodeS2C(hex("11 01 00 0A 08 00 04 74 65 78 74 00 00") + repeatBytes(hex("0A 00 01 78"), 511) + hex("01 00 01 78 01") + zeros(512) + byteArrayOf(0), configSession())
        assertThrows {
            decodeS2C(hex("11 01 00 0A 08 00 04 74 65 78 74 00 00") + repeatBytes(hex("0A 00 01 78"), 512) + zeros(513) + byteArrayOf(0), configSession())
        }
        assertThrows {
            decodeS2C(hex("11 01 00 0A 08 00 04 74 65 78 74 00 00 0A 00 0B 68 6F 76 65 72 5F 65 76 65 6E 74 08 00 06 61 63 74 69 6F 6E 00 09 73 68 6F 77 5F 69 74 65 6D 08 00 02 69 64 00 0F 6D 69 6E 65 63 72 61 66 74 3A 73 74 6F 6E 65 0A 00 0A 63 6F 6D 70 6F 6E 65 6E 74 73 0A 00 16 6D 69 6E 65 63 72 61 66 74 3A 65 6E 63 68 61 6E 74 6D 65 6E 74 73 03 00 13 6D 69 6E 65 63 72 61 66 74 3A 73 68 61 72 70 6E 65 73 73 00 00 00 01 00 00 00 00 01 75"), configSession())
        }
    }
}
