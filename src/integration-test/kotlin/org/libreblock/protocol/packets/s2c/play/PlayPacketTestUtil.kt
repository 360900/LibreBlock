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

package org.libreblock.protocol.packets.s2c.play

import org.libreblock.data.chat.ChatTextPositions
import org.libreblock.data.registries.chat.ChatMessageType
import org.libreblock.data.registries.chat.TypeProperties
import org.libreblock.data.registries.dimension.Dimension
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.testng.Assert.assertEquals
import org.testng.Assert.assertThrows

object PlayPacketTestUtil {
    private val ARGUMENT_TYPES = listOf(
        "angle", "block_pos", "block_predicate", "block_state", "bool", "column_pos", "component", "context_float_provider",
        "context_int_provider", "dialog", "dimension", "double", "entity", "entity_anchor", "feature", "float", "float_range",
        "function", "game_profile", "gamemode", "greedy_string", "heightmap", "hex_color", "int_range", "integer",
        "item_predicate", "item_slot", "item_slots", "item_stack", "long", "loot_modifier", "loot_predicate", "loot_table",
        "message", "nbt_compound_tag", "nbt_path", "nbt_tag", "objective", "objective_criteria", "operation", "particle",
        "pattern", "quoted_string", "resource", "resource_location", "resource_or_tag", "resource_selector", "rotation",
        "score_holder", "scoreboard_slot", "slot_source", "style", "swing_animation", "swizzle", "team", "team_color",
        "template_mirror", "template_rotation", "time", "uuid", "vec2", "vec3", "word",
    )

    /** A session with the 26.4 protocol ids of the recipe, slot, argument and test particle registries. */
    fun session(): PlaySession {
        val session = SessionTestUtil.createSession()
        val registries = session.registries
        listOf("crafting_shapeless", "crafting_shaped", "furnace", "stonecutter", "smithing")
            .forEachIndexed { id, name -> registries.recipeDisplay.addItem(minecraft(name), id) }
        listOf("empty", "any_fuel", "with_any_potion", "only_with_component", "item", "item_stack", "tag", "dyed", "smithing_trim", "with_remainder", "composite")
            .forEachIndexed { id, name -> registries.slotDisplay.addItem(minecraft(name), id) }
        ARGUMENT_TYPES.forEachIndexed { id, name -> registries.argumentType.addItem(minecraft(name), id) }
        registries.particleType.add(30, ParticleType(minecraft("explosion")))
        registries.messageType.add(0, ChatMessageType(minecraft("chat"), TypeProperties("[%s] %s", emptyList(), emptyMap()), null, ChatTextPositions.CHAT))
        registries.dimension.add(0, Dimension(minecraft("overworld"), DimensionProperties(minY = -64, height = 384)))
        registries.attribute.addItem(minecraft("generic.max_health"), 0)
        registries.attribute.addItem(minecraft("generic.follow_range"), 1)
        registries.attribute.addItem(minecraft("generic.attack_damage"), 2)
        registries.putSynced(minecraft("trim_pattern"), listOf(minecraft("a") to null))
        session.tags = TagManager(mapOf(MinecraftTagTypes.ITEM to TagList<RegistryItem>(mapOf(minecraft("a") to Tag(), minecraft("b") to Tag(), minecraft("planks") to Tag()))))
        return session
    }

    fun bytes(hex: String): ByteArray {
        val clean = hex.filterNot { it.isWhitespace() }
        return ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    fun buffer(session: PlaySession, vararg hex: String) = PlayInByteBuffer(bytes(hex.joinToString("")), session)

    /** Decodes one packet body and requires it to consume every byte. */
    fun <T> read(session: PlaySession, hex: String, constructor: (PlayInByteBuffer) -> T): T {
        return readBytes(session, bytes(hex), constructor)
    }

    fun <T> readBytes(session: PlaySession, body: ByteArray, constructor: (PlayInByteBuffer) -> T): T {
        val buffer = PlayInByteBuffer(body, session)
        val packet = constructor(buffer)
        assertEquals(buffer.offset, buffer.size, "unread bytes in ${body.size}-byte body")
        return packet
    }

    fun <T> readError(session: PlaySession, hex: String, constructor: (PlayInByteBuffer) -> T) {
        assertThrows(Throwable::class.java) { read(session, hex, constructor) }
    }

    /** Removes the leading packet id varint, which the decoder consumes before a packet constructor sees the body. */
    fun body(hex: String): String {
        val bytes = bytes(hex)
        var index = 0
        while (bytes[index].toInt() and 0x80 != 0) index++
        index++
        return bytes.drop(index).joinToString(" ") { "%02x".format(it) }
    }

    fun <T> readVector(session: PlaySession, hex: String, constructor: (PlayInByteBuffer) -> T): T = read(session, body(hex), constructor)

    fun <T> readVectorError(session: PlaySession, hex: String, constructor: (PlayInByteBuffer) -> T) = readError(session, body(hex), constructor)

    fun text(text: String): String {
        val bytes = text.toByteArray()
        val length = if (bytes.size < 0x80) "%02x".format(bytes.size) else throw IllegalArgumentException("long test text")
        return "08 00 " + length + " " + bytes.joinToString(" ") { "%02x".format(it) }
    }

    fun varInt(value: Int): String {
        var value = value
        val out = StringBuilder()
        do {
            var byte = value and 0x7F
            value = value ushr 7
            if (value != 0) byte = byte or 0x80
            if (out.isNotEmpty()) out.append(' ')
            out.append("%02x".format(byte))
        } while (value != 0)
        return out.toString()
    }

    fun repeat(hex: String, count: Int): String = List(count) { hex }.joinToString(" ")

    /** The spec's quota component: a compound with an empty text and a byte array of [arrayLength] zeros under x. */
    fun quotaComponent(arrayLength: Int): ByteArray {
        val length = byteArrayOf((arrayLength ushr 24).toByte(), (arrayLength ushr 16).toByte(), (arrayLength ushr 8).toByte(), arrayLength.toByte())
        return bytes("0A 08 00 04 74 65 78 74 00 00 07 00 01 78") + length + ByteArray(arrayLength) + byteArrayOf(0)
    }
}
