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

package org.libreblock.protocol.protocol.buffers.codec

import de.bixilon.kutil.buffer.bytes.`in`.ByteBufferUnderflowException
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.container.creative.ComponentDataFormReader
import org.libreblock.data.container.stack.DefaultComponentReader
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.registries.effects.movement.MovementEffect
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.Registries
import org.libreblock.datafixer.DataFixer
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.protocol.versions.Versions
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.util.nbt.ItemNbt
import org.libreblock.util.nbt.Snbt

/** Wire vectors, hash vectors and SNBT vectors of protocol/item-components. */
class ItemComponentsSpecTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun assets() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
            DataFixer.load()
        }
    }

    private fun bytes(hex: String): ByteArray {
        val clean = hex.replace(" ", "")
        return ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    private fun roundTrip(id: String, hex: String) {
        val codec = ItemComponentCodecs[id]
        val out = OutByteBuffer()
        codec.write(out, codec.read(InByteBuffer(bytes(hex))))
        assertArrayEquals(bytes(hex), out.toArray(), id)
    }

    @Test
    fun `plain and styled text`() {
        roundTrip("minecraft:custom_name", "08 00 02 48 69")
        roundTrip("minecraft:item_name", "0A 08 00 04 74 65 78 74 00 02 48 69 01 00 04 62 6F 6C 64 01 00")
    }

    @Test
    fun `text style flags are booleans and keep false`() {
        assertEquals(mapOf("text" to "Hi", "bold" to true), ItemComponentCodecs["minecraft:item_name"].read(InByteBuffer(bytes("0A 08 00 04 74 65 78 74 00 02 48 69 01 00 04 62 6F 6C 64 01 00"))))
        val italic = HashNode.MapNode(listOf(HashNode.StringNode("text") to HashNode.StringNode("Hi"), HashNode.StringNode("italic") to HashNode.BooleanNode(true)))
        assertEquals(ItemComponentHash.hashNode(italic), ItemComponentHash.hash(TextDataForm.of(mapOf("text" to "Hi", "italic" to 1.toByte()))))
        val plain = "0A 08 00 04 74 65 78 74 00 05 46 61 6E 63 79 01 00 06 69 74 61 6C 69 63 00 00"
        assertEquals(mapOf("text" to "Fancy", "italic" to false), ItemComponentCodecs["minecraft:custom_name"].read(InByteBuffer(bytes(plain))))
        roundTrip("minecraft:custom_name", plain)
    }

    @Test
    fun `new animation components`() = roundTrip("minecraft:attack_animation", "02 07")

    @Test
    fun `interact animation none`() = roundTrip("minecraft:interact_animation", "00 06")

    @Test
    fun `additional trade cost`() = roundTrip("minecraft:additional_trade_cost", "05")

    @Test
    fun `block transformer`() = roundTrip("minecraft:block_transformer", "00")

    @Test
    fun `villager food`() = roundTrip("minecraft:villager_food", "03")

    @Test
    fun `dispense behavior reference`() =
        roundTrip("minecraft:dispense_behavior", "08 00 15 6D 69 6E 65 63 72 61 66 74 3A 61 72 6D 6F 72 5F 73 74 61 6E 64")

    @Test
    fun `compostable layers`() = roundTrip("minecraft:compostable", "01 00 00 00 03")

    @Test
    fun `cooking fuel`() = roundTrip("minecraft:cooking_fuel", "01 00 00 00 64 01 40 20 00 00")

    @Test
    fun `brewing fuel`() = roundTrip("minecraft:brewing_fuel", "01 00 00 00 05 01 3F C0 00 00")

    @Test
    fun `mob visibility`() = roundTrip("minecraft:mob_visibility", "02 00 40 A0 00 00")

    @Test
    fun `provides pottery pattern`() = roundTrip("minecraft:provides_pottery_pattern", "00")

    @Test
    fun `sign text front`() = roundTrip("minecraft:sign_text_front", "08 00 00 08 00 00 08 00 00 08 00 00 00 00 00")

    @Test
    fun `sign text back`() = roundTrip("minecraft:sign_text_back", "08 00 02 48 69 08 00 00 08 00 00 08 00 00 00 00 00")

    @Test
    fun `waxed has no bytes`() = roundTrip("minecraft:waxed", "")

    @Test
    fun `cushion color red`() = roundTrip("minecraft:cushion/color", "0E")

    @Test
    fun `equippable mainhand not dispensable`() =
        roundTrip("minecraft:equippable", "00 00 00 00 00 00 01 01 00 00 00")

    @Test
    fun `consumable plain`() = roundTrip("minecraft:consumable", "40 00 00 00 00 00 00 00")

    @Test
    fun `instrument inline`() =
        roundTrip("minecraft:instrument", "00 01 40 00 00 00 40 80 00 00 03 08 00 01 78")

    @Test
    fun `trim ids`() = roundTrip("minecraft:trim", "01 01")

    @Test
    fun `written book`() =
        roundTrip("minecraft:written_book_content", "01 54 00 01 41 01 01 08 00 01 70 00 01")

    @Test
    fun `painting variant inline`() = roundTrip("minecraft:painting/variant", "00 01 01 03 61 3A 62 00 00")

    @Test
    fun `banner pattern layers by id and inline`() {
        roundTrip("minecraft:banner_patterns", "01 06 0E")
        roundTrip("minecraft:banner_patterns", "01 00 03 61 3A 62 01 6B 0E")
    }

    @Test
    fun `banner pattern holder 0 needs an inline pattern`() {
        assertThrows(ByteBufferUnderflowException::class.java) {
            ItemComponentCodecs["minecraft:banner_patterns"].read(InByteBuffer(bytes("01 00 0E")))
        }
    }

    @Test
    fun `codec nbt components need a tag`() {
        for (id in listOf("minecraft:map_decorations", "minecraft:recipes", "minecraft:debug_stick_state", "minecraft:lock", "minecraft:container_loot")) {
            assertThrows(ByteBufferUnderflowException::class.java, { ItemComponentCodecs[id].read(InByteBuffer(ByteArray(0))) }, id)
            assertThrows(IllegalArgumentException::class.java, { ItemComponentCodecs[id].read(InByteBuffer(bytes("00"))) }, id)
        }
    }

    @Test
    fun `profile names longer than 16 units are not written`() {
        val codec = ItemComponentCodecs["minecraft:profile"]
        val zeros = " 00".repeat(16)
        for (hex in listOf("01$zeros 10${" 61".repeat(16)} 00 00 00 00 00", "00 01 10${" 61".repeat(16)} 00 00 00 00 00 00")) {
            roundTrip("minecraft:profile", hex)
            @Suppress("UNCHECKED_CAST")
            val profile = (codec.read(InByteBuffer(bytes(hex))) as Map<String, Any?>).toMutableMap()
            profile["name"] = "a".repeat(17)
            assertThrows(IllegalArgumentException::class.java) { codec.write(OutByteBuffer(), profile) }
        }
    }

    @Test
    fun `custom model data float list`() = roundTrip("minecraft:custom_model_data", "01 7F C0 00 00 00 00 00")

    @Test
    fun `not a number bits survive wire re-encoding`() {
        roundTrip("minecraft:custom_model_data", "01 7F 80 00 01 00 00 00")
        val out = OutByteBuffer().apply {
            writeFloat(Float.fromBits(0x7F800001))
            writeDouble(Double.fromBits(0x7FF8000000000001))
        }
        assertArrayEquals(bytes("7F 80 00 01 7F F8 00 00 00 00 00 01"), out.toArray())
    }

    @Test
    fun `block predicate present but empty fields`() {
        roundTrip("minecraft:can_break", "01 01 01 00 00 00 00")
        roundTrip("minecraft:can_break", "01 00 01 00 00 00 00")
        roundTrip("minecraft:can_break", "01 00 00 01 0A 00 00 00")
    }

    @Test
    fun `block predicate two presence entries`() =
        roundTrip("minecraft:can_break", "01 00 00 00 00 02 00 03 0A 00 00 03 0A 00")

    @Test
    fun `block predicate nbt is a compound and keeps arbitrary fields`() {
        val hex = "01 00 00 01 0A 03 00 01 61 00 00 00 07 00 00 00"
        val codec = ItemComponentCodecs["minecraft:can_break"]
        val value = codec.read(InByteBuffer(bytes(hex))) as List<*>
        @Suppress("UNCHECKED_CAST")
        val predicate = value.single() as Map<String, Any?>
        assertEquals(mapOf("a" to 7), predicate["nbt"])
        roundTrip("minecraft:can_break", hex)
    }

    @Test
    fun `custom data empty int list`() {
        val codec = ItemComponentCodecs["minecraft:custom_data"]
        val out = OutByteBuffer()
        codec.write(out, codec.read(InByteBuffer(bytes("0A 09 00 01 61 03 00 00 00 00 00"))))
        assertArrayEquals(bytes("0A 09 00 01 61 00 00 00 00 00 00"), out.toArray())
    }

    @Test
    fun `custom data mixed list`() =
        roundTrip("minecraft:custom_data", "0A 09 00 01 61 0A 00 00 00 02 03 00 00 00 00 00 01 00 08 00 00 00 01 78 00 00")

    @Test
    fun `custom data snbt string`() =
        roundTrip("minecraft:custom_data", "0A 01 00 01 61 01 00")

    @Test
    fun `potion amplifier clamped`() {
        val codec = ItemComponentCodecs["minecraft:potion_contents"]
        val out = OutByteBuffer()
        codec.write(out, codec.read(InByteBuffer(bytes("00 00 01 00 AC 02 00 00 01 01 00 00"))))
        assertArrayEquals(bytes("00 00 01 00 FF 01 00 00 01 01 00 00"), out.toArray())
    }

    @Test
    fun `hash primitive vectors`() {
        assertEquals(0xE3069283.toInt(), ItemComponentHash.crc32c("123456789".toByteArray()))
        assertEquals(0x527D5351, ItemComponentHash.crc32c(byteArrayOf(0)))
        assertEquals(0xDB68F628.toInt(), ItemComponentHash.hashNode(HashNode.FloatNode(Float.fromBits(0x7FC00000))))
        assertEquals(0xF93A9A94.toInt(), ItemComponentHash.hashNode(HashNode.FloatNode(Float.fromBits(0x7F800001))))
        assertEquals(0xEC3C13F2.toInt(), ItemComponentHash.hashNode(HashNode.DoubleNode(Double.fromBits(0x7FF8000000000000))))
    }

    @Test
    fun `hash map and list vectors`() {
        assertEquals(0xA016D052.toInt(), ItemComponentHash.hashNode(HashNode.Empty))
        assertEquals(0xC574B4C8.toInt(), ItemComponentHash.hashNode(HashNode.MapNode(emptyList())))
        assertEquals(0xC336CEC2.toInt(), ItemComponentHash.hashNode(HashNode.BooleanNode(true)))
        assertEquals(0x2672E6EF, ItemComponentHash.hashNode(HashNode.IntNode(5)))
        assertEquals(0x8A1A0212.toInt(), ItemComponentHash.hashNode(HashNode.ListNode(emptyList())))
        assertEquals(0xB148CE8D.toInt(), ItemComponentHash.hashNode(HashNode.StringNode("star")))
        assertEquals(0x74EFBAFA.toInt(), ItemComponentHash.hashNode(HashNode.StringNode("shape")))
    }


    @Test
    fun `hash node bytes`() {
        fun check(node: HashNode, hex: String) = assertEquals(ItemComponentHash.crc32c(bytes(hex)), ItemComponentHash.hashNode(node), hex)
        check(HashNode.ShortNode(1), "07 01 00")
        check(HashNode.LongNode(1), "09 01 00 00 00 00 00 00 00")
        check(HashNode.FloatNode(1.0f), "0A 00 00 80 3F")
        check(HashNode.DoubleNode(1.0), "0B 00 00 00 00 00 00 F0 3F")
        check(HashNode.ByteListNode(byteArrayOf(1)), "0E 01 0F")
        check(HashNode.IntListNode(intArrayOf(1)), "10 01 00 00 00 11")
        check(HashNode.LongListNode(longArrayOf(1)), "12 01 00 00 00 00 00 00 00 13")
        check(HashNode.ListNode(listOf(HashNode.BooleanNode(true))), "04 C2 CE 36 C3 05")
        check(HashNode.StringNode("\uD83D\uDE00"), "0C 02 00 00 00 3D D8 00 DE")
        check(
            HashNode.MapNode(listOf(HashNode.StringNode("shape") to HashNode.MapNode(emptyList()), HashNode.StringNode("shape") to HashNode.BooleanNode(true))),
            "02 FA BA EF 74 C2 CE 36 C3 FA BA EF 74 C8 B4 74 C5 03",
        )
    }

    @Test
    fun `hash firework explosion`() {
        val node = HashNode.MapNode(listOf(HashNode.StringNode("shape") to HashNode.StringNode("star")))
        assertEquals(0x44638D42, ItemComponentHash.hashNode(node))
    }

    @Test
    fun `hash custom model data`() {
        val node = HashNode.MapNode(listOf(
            HashNode.StringNode("floats") to HashNode.ListNode(listOf(HashNode.FloatNode(Float.fromBits(0x7FC00000)))),
        ))
        assertEquals(0x60AD4156, ItemComponentHash.hashNode(node))
    }

    @Test
    fun `hash canonical map ordering`() {
        val a = HashNode.MapNode(listOf(HashNode.StringNode("shape") to HashNode.Empty, HashNode.StringNode("star") to HashNode.Empty))
        val b = HashNode.MapNode(listOf(HashNode.StringNode("star") to HashNode.Empty, HashNode.StringNode("shape") to HashNode.Empty))
        assertEquals(ItemComponentHash.hashNode(a), ItemComponentHash.hashNode(b))
    }


    @Test
    fun `custom data one empty key compound is unwrapped`() {
        val codec = ItemComponentCodecs["minecraft:custom_data"]
        val out = OutByteBuffer()
        codec.write(out, codec.read(InByteBuffer(bytes("0A 09 00 01 61 0A 00 00 00 01 03 00 00 00 00 00 05 00 00"))))
        assertArrayEquals(bytes("0A 09 00 01 61 03 00 00 00 01 00 00 00 05 00"), out.toArray())
    }

    @Test
    fun `custom data snbt string tag`() {
        val codec = ItemComponentCodecs["minecraft:custom_data"]
        val out = OutByteBuffer()
        codec.write(out, codec.read(InByteBuffer(bytes("08 00 06 7B 61 3A 31 62 7D"))))
        assertArrayEquals(bytes("0A 01 00 01 61 01 00"), out.toArray())
    }

    @Test
    fun `entity data rejects snbt strings`() {
        assertThrows(IllegalArgumentException::class.java) {
            ItemComponentCodecs["minecraft:bucket_entity_data"].read(InByteBuffer(bytes("08 00 06 7B 61 3A 31 62 7D")))
        }
    }

    @Test
    fun `repeated partial predicate type is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            ItemComponentCodecs["minecraft:can_break"].read(InByteBuffer(bytes("01 00 00 00 00 02 01 00 0A 00 01 00 0A 00")))
        }
    }

    @Test
    fun `text content selectors`() {
        val codec = ItemComponentCodecs["minecraft:custom_name"]
        fun check(read: String, written: String) {
            val out = OutByteBuffer()
            codec.write(out, codec.read(InByteBuffer(bytes(read))))
            assertArrayEquals(bytes(written), out.toArray())
        }
        check(
            "0A 08 00 03 6E 62 74 00 01 78 08 00 06 65 6E 74 69 74 79 00 02 40 65 08 00 05 62 6C 6F 63 6B 00 05 30 20 30 20 30 00",
            "0A 08 00 03 6E 62 74 00 01 78 08 00 06 65 6E 74 69 74 79 00 02 40 65 00",
        )
        check(
            "0A 08 00 06 73 70 72 69 74 65 00 03 61 3A 62 08 00 06 70 6C 61 79 65 72 00 01 78 00",
            "0A 08 00 06 73 70 72 69 74 65 00 03 61 3A 62 00",
        )
        check(
            "0A 08 00 04 74 65 78 74 00 01 78 08 00 09 74 72 61 6E 73 6C 61 74 65 00 01 79 00",
            "08 00 01 78",
        )
        check(
            "0A 08 00 04 74 79 70 65 00 0C 74 72 61 6E 73 6C 61 74 61 62 6C 65 08 00 04 74 65 78 74 00 01 78 08 00 09 74 72 61 6E 73 6C 61 74 65 00 01 79 00",
            "0A 08 00 09 74 72 61 6E 73 6C 61 74 65 00 01 79 00",
        )
    }


    @Test
    fun `text color forms`() {
        fun check(read: String, written: String) {
            val out = OutByteBuffer()
            ItemComponentCodecs["minecraft:custom_name"].let { codec -> codec.write(out, codec.read(InByteBuffer(bytes(read)))) }
            assertArrayEquals(bytes(written), out.toArray())
        }
        check(
            "0A 08 00 04 74 65 78 74 00 02 48 69 08 00 05 63 6F 6C 6F 72 00 08 23 2B 46 46 30 30 30 30 00",
            "0A 08 00 04 74 65 78 74 00 02 48 69 08 00 05 63 6F 6C 6F 72 00 07 23 46 46 30 30 30 30 00",
        )
        check(
            "0A 08 00 04 74 65 78 74 00 02 48 69 08 00 05 63 6F 6C 6F 72 00 03 23 2D 30 00",
            "0A 08 00 04 74 65 78 74 00 02 48 69 08 00 05 63 6F 6C 6F 72 00 07 23 30 30 30 30 30 30 00",
        )
        assertThrows(IllegalArgumentException::class.java) {
            ItemComponentCodecs["minecraft:custom_name"].read(InByteBuffer(bytes("0A 08 00 04 74 65 78 74 00 02 48 69 08 00 05 63 6F 6C 6F 72 00 03 23 2D 31 00")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ItemComponentCodecs["minecraft:custom_name"].read(InByteBuffer(bytes("0A 08 00 04 74 65 78 74 00 02 48 69 08 00 05 63 6F 6C 6F 72 00 01 23 00")))
        }
    }

    @Test
    fun `text open_file is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            ItemComponentCodecs["minecraft:custom_name"].read(InByteBuffer(bytes(
                "0A 08 00 04 74 65 78 74 00 01 78 0A 00 0B 63 6C 69 63 6B 5F 65 76 65 6E 74 08 00 06 61 63 74 69 6F 6E 00 09 6F 70 65 6E 5F 66 69 6C 65 08 00 04 70 61 74 68 00 01 70 00 00",
            )))
        }
    }

    @Test
    fun `text lenient fallback`() {
        val codec = ItemComponentCodecs["minecraft:custom_name"]
        val out = OutByteBuffer()
        codec.write(out, codec.read(InByteBuffer(bytes(
            "0A 08 00 09 74 72 61 6E 73 6C 61 74 65 00 01 6B 03 00 08 66 61 6C 6C 62 61 63 6B 00 00 00 05 00",
        ))))
        assertArrayEquals(bytes("0A 08 00 09 74 72 61 6E 73 6C 61 74 65 00 01 6B 00"), out.toArray())
    }

    @Test
    fun `text shadow color needs four floats`() {
        assertThrows(IllegalArgumentException::class.java) {
            ItemComponentCodecs["minecraft:custom_name"].read(InByteBuffer(bytes(
                "0A 08 00 04 74 65 78 74 00 02 48 69 09 00 0C 73 68 61 64 6F 77 5F 63 6F 6C 6F 72 05 00 00 00 03 3E 80 00 00 3F 80 00 00 00 00 00 00 00",
            )))
        }
        assertThrows(IllegalArgumentException::class.java) { TextDataForm.color(listOf(1, 2)) }
        assertThrows(IllegalArgumentException::class.java) { TextDataForm.of(mapOf("text" to "x", "shadow_color" to listOf(1, 2, 3))) }
    }

    @Test
    fun `snbt text vectors`() {
        assertEquals("{a:\"x\",b:1b}", Snbt.write(linkedMapOf("b" to 1.toByte(), "a" to "x")))
        assertEquals("{\"true\":1}", Snbt.write(mapOf("true" to 1)))
        assertEquals("{\"1a\":1,a-b:2}", Snbt.write(linkedMapOf("1a" to 1, "a-b" to 2)))
        assertEquals("{\"\":5}", Snbt.write(mapOf("" to 5)))
        assertEquals("'say \"hi\"'", Snbt.write("say \"hi\""))
        assertEquals("\"it's \\\"x\\\"\"", Snbt.write("it's \"x\""))
        assertEquals("\"a\\tb\"", Snbt.write("a\tb"))
        assertEquals("\"\\x01\"", Snbt.write("\u0001"))
        assertEquals("\"a\\\\b\"", Snbt.write("a\\b"))
        assertEquals("3s", Snbt.write(3.toShort()))
        assertEquals("5L", Snbt.write(5L))
        assertEquals("1.5f", Snbt.write(1.5f))
        assertEquals("1.0E7d", Snbt.write(1.0E7))
        assertEquals("0.001f", Snbt.write(0.001f))
        assertEquals("1.0E-4f", Snbt.write(0.0001f))
        assertEquals("[B;1B,-1B]", Snbt.write(byteArrayOf(1, -1)))
        assertEquals("[I;1,2]", Snbt.write(intArrayOf(1, 2)))
        assertEquals("[L;3L]", Snbt.write(longArrayOf(3)))
        assertEquals("[I;]", Snbt.write(intArrayOf()))
        assertEquals("[1,\"a\"]", Snbt.write(listOf(1, "a")))
        assertEquals("[]", Snbt.write(emptyList<Any>()))
        assertEquals("{}", Snbt.write(emptyMap<String, Any>()))
    }

    @Test
    fun `snbt parse`() {
        assertEquals(mapOf("a" to 1.toByte()), Snbt.read("{a:1b}"))
        assertEquals(1, Snbt.read("1"))
        assertEquals(listOf(1, "a"), Snbt.read("[1,\"a\"]"))
    }

    @Test
    fun `custom data strings follow the snbt grammar`() {
        fun wire(text: String) = ItemComponentCodecs["minecraft:custom_data"].read(InByteBuffer(OutByteBuffer().also { ItemNbt.write(it, text) }.toArray()))
        fun predicate(text: String) = DataFormCodec.partialPredicate("minecraft:custom_data", text, null)
        val vectors = listOf(
            "{a:1,}" to mapOf("a" to 1),
            "{a:[1,2,],}" to mapOf("a" to listOf(1, 2)),
            "{a:0x10}" to mapOf("a" to 16),
            "{a:1_000}" to mapOf("a" to 1000),
            "{a:\"\\u0041\\s\\U00000042\\N{LATIN SMALL LETTER A}\"}" to mapOf("a" to "A Ba"),
            "{a:nan,b:Infinity}" to mapOf("a" to "nan", "b" to "Infinity"),
            "{a:-0.0}" to mapOf("a" to 0.0),
        )
        for ((text, value) in vectors) {
            assertEquals(value, wire(text), text)
            assertEquals(value, ComponentDataFormReader.nbtCompound(text), text)
            assertEquals(Snbt.write(value), predicate(text), text)
        }
        for (text in listOf("{a:3000000000}", "{a:01}", "{a:\"\\q\"}", "{a:1}x", "[1]")) {
            assertThrows(IllegalArgumentException::class.java, { wire(text) }, text)
            assertThrows(IllegalArgumentException::class.java, { ComponentDataFormReader.nbtCompound(text) }, text)
            assertThrows(IllegalArgumentException::class.java, { predicate(text) }, text)
        }
        assertThrows(IllegalArgumentException::class.java) { wire("{\"\":\"a\"}") }
    }

    @Test
    fun `predicate nbt without a readable text is encoded again unchanged`() {
        for (value in listOf(mapOf("" to 5), mapOf("a" to Double.NaN, "b" to Float.NEGATIVE_INFINITY))) {
            val text = DataFormCodec.partialPredicate("minecraft:custom_data", value, null)
            assertEquals(Snbt.write(value), text)
            assertEquals(text, DataFormCodec.partialPredicate("minecraft:custom_data", text, null))
            val blocks = mapOf("minecraft:can_break" to mapOf("nbt" to value))
            assertEquals(DataFormCodec.patch(blocks), DataFormCodec.patch(DataFormCodec.patch(blocks)))
        }
    }

    private fun rewrite(id: String, hex: String): ByteArray {
        val codec = ItemComponentCodecs[id]
        return OutByteBuffer().also { codec.write(it, codec.read(InByteBuffer(bytes(hex)))) }.toArray()
    }

    private fun rejects(id: String, hex: String) {
        assertThrows(Exception::class.java, { ItemComponentCodecs[id].read(InByteBuffer(bytes(hex))) }, hex)
    }

    @Test
    fun `out of range enums follow their rule`() {
        assertArrayEquals(bytes("01"), rewrite("minecraft:horse/variant", "08"))
        assertArrayEquals(bytes("06"), rewrite("minecraft:horse/variant", "FF FF FF FF 0F"))
        assertArrayEquals(bytes("02"), rewrite("minecraft:salmon/size", "05"))
        assertArrayEquals(bytes("00"), rewrite("minecraft:mooshroom/variant", "FF FF FF FF 0F"))
        assertArrayEquals(bytes("00"), rewrite("minecraft:rabbit/variant", "07"))
        assertArrayEquals(bytes("63"), rewrite("minecraft:rabbit/variant", "63"))
        assertArrayEquals(bytes("00"), rewrite("minecraft:tropical_fish/pattern", "02"))
        assertArrayEquals(bytes("00"), rewrite("minecraft:fox/variant", "02"))
        assertArrayEquals(bytes("00 06"), rewrite("minecraft:attack_animation", "03 06"))
    }

    @Test
    fun `codec nbt limits`() {
        fun lists(depth: Int) = bytes("09" + "09 00 00 00 01".repeat(depth - 1) + "00 00 00 00 00")
        ItemNbt.read(InByteBuffer(lists(512)))
        assertThrows(IllegalStateException::class.java) { ItemNbt.read(InByteBuffer(lists(513))) }
        assertThrows(IllegalArgumentException::class.java) { ItemNbt.read(InByteBuffer(bytes("09 03 FF FF FF FF"))) }
    }

    @Test
    fun `snbt custom data drops negative zero`() =
        assertArrayEquals(bytes("0A 05 00 01 61 00 00 00 00 00"), rewrite("minecraft:custom_data", "08 00 09 7B 61 3A 2D 30 2E 30 66 7D"))

    @Test
    fun `text list root and unknown type`() {
        val codec = ItemComponentCodecs["minecraft:custom_name"]
        assertEquals(mapOf("text" to "a", "extra" to listOf("b")), codec.read(InByteBuffer(bytes("09 08 00 00 00 02 00 01 61 00 01 62"))))
        assertEquals("a", codec.read(InByteBuffer(bytes("09 08 00 00 00 01 00 01 61"))))
        rejects("minecraft:custom_name", "0A 08 00 04 74 79 70 65 00 01 78 08 00 04 74 65 78 74 00 01 78 00")
    }

    @Test
    fun `text nbt and object content forms`() {
        assertArrayEquals(
            bytes("0A 08 00 03 6E 62 74 00 01 78 08 00 05 62 6C 6F 63 6B 00 05 30 20 30 20 30 00"),
            rewrite("minecraft:custom_name", "0A 08 00 03 6E 62 74 00 01 78 08 00 06 73 6F 75 72 63 65 00 05 62 6C 6F 63 6B 08 00 06 65 6E 74 69 74 79 00 02 40 65 08 00 05 62 6C 6F 63 6B 00 05 30 20 30 20 30 00"),
        )
        assertArrayEquals(
            bytes("0A 08 00 06 73 70 72 69 74 65 00 03 61 3A 62 00"),
            rewrite("minecraft:custom_name", "0A 08 00 06 6F 62 6A 65 63 74 00 05 61 74 6C 61 73 08 00 06 73 70 72 69 74 65 00 03 61 3A 62 08 00 06 70 6C 61 79 65 72 00 01 78 00"),
        )
        val nbt = TextDataForm.of(mapOf("nbt" to "x", "storage" to "a:b", "interpret" to 1.toByte(), "plain" to "no", "separator" to 5))
        assertEquals(mapOf("nbt" to "x", "interpret" to true, "storage" to "a:b"), nbt)
        assertThrows(IllegalArgumentException::class.java) { TextDataForm.of(mapOf("nbt" to "x", "entity" to "@s", "interpret" to true, "plain" to true)) }
        assertThrows(IllegalArgumentException::class.java) { TextDataForm.of(mapOf("nbt" to "x", "source" to "world", "entity" to "@s")) }
        assertThrows(IllegalArgumentException::class.java) { TextDataForm.of(mapOf("nbt" to "x", "source" to "block", "entity" to "@s")) }
        assertThrows(IllegalArgumentException::class.java) { TextDataForm.of(mapOf("object" to "atlas", "player" to "x")) }
    }

    @Test
    fun `text extra and style validation`() {
        assertThrows(IllegalArgumentException::class.java) { TextDataForm.of(mapOf("text" to "a", "extra" to emptyList<Any>())) }
        assertThrows(IllegalArgumentException::class.java) { TextDataForm.of(mapOf("text" to "a", "bold" to "yes")) }
        assertThrows(IllegalArgumentException::class.java) { TextDataForm.of(mapOf("text" to "a", "click_event" to mapOf("action" to "change_page", "page" to 0))) }
        assertThrows(IllegalArgumentException::class.java) { TextDataForm.of(mapOf("text" to "a", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone", "count" to 100))) }
        assertEquals(
            mapOf("text" to "a", "hover_event" to mapOf("action" to "show_text", "value" to "b")),
            TextDataForm.of(mapOf("text" to "a", "hover_event" to mapOf("action" to "show_text", "value" to mapOf("text" to "b")))),
        )
    }

    @Test
    fun `color float lists`() {
        assertEquals(0xFF7F3FFF.toInt(), TextDataForm.color(listOf(0.5f, 0.25f, 1.0f)))
        assertEquals(0xFF00FF00.toInt(), TextDataForm.color(listOf(Float.NaN, 1.0E10f, -1.0E10f)))
    }

    @Test
    fun `wire list limits`() {
        rejects("minecraft:tooltip_display", "01 00 FF FF FF FF 0F")
        rejects("minecraft:profile", "00 01 11 " + "61 ".repeat(17) + "00 00 00 00 00 00")
        roundTrip("minecraft:profile", "00 01 10 " + "61 ".repeat(16) + "00 00 00 00 00 00")
        rejects("minecraft:can_break", "01 00 00 00 00 41" + " 00 03 0A 00".repeat(65))
        roundTrip("minecraft:can_break", "01 00 00 00 00 40" + " 00 4E 0A 00".repeat(64))
    }

    private fun nbtBytes(value: Any?) = OutByteBuffer().apply { writeNBTTag(value, true) }.toArray()
    private fun componentValue(id: String, value: Any?) = ItemComponentCodecs[id].read(InByteBuffer(nbtBytes(value)))
    private class PartialPredicateReader(private val codec: NetworkCodec<Map<String, Any?>>, private val type: Int) {
        operator fun invoke(value: Any?): Any? = codec.read(InByteBuffer(OutByteBuffer().apply { writeBoolean(true); writeVarInt(type); writeNBTTag(value, true) }.toArray()))["value"]
    }

    @Test
    fun `identifiers validate and normalize`() {
        val codec = ItemComponentCodecs["minecraft:item_model"]; val out = OutByteBuffer(); codec.write(out, codec.read(InByteBuffer(bytes("05 73 74 6F 6E 65"))))
        assertArrayEquals(bytes("0F 6D 69 6E 65 63 72 61 66 74 3A 73 74 6F 6E 65"), out.toArray())
        assertThrows(IllegalArgumentException::class.java) { codec.read(InByteBuffer(bytes("05 53 74 6F 6E 65"))) }
        assertThrows(IllegalArgumentException::class.java) { ItemComponentCodecs["minecraft:tooltip_style"].read(InByteBuffer(bytes("03 61 3A 42"))) }
        assertThrows(IllegalArgumentException::class.java) { ItemComponentCodecs["minecraft:note_block_sound"].read(InByteBuffer(bytes("05 2E 2E 3A 61 62"))) }
        assertEquals("minecraft:", Codecs.IDENTIFIER.read(InByteBuffer(bytes("01 3A"))))
        assertEquals("minecraft:", Codecs.IDENTIFIER.read(InByteBuffer(bytes("0A 6D 69 6E 65 63 72 61 66 74 3A"))))
        assertArrayEquals(bytes("0A 6D 69 6E 65 63 72 61 66 74 3A"), OutByteBuffer().apply { Codecs.IDENTIFIER.write(this, ":") }.toArray())
        assertArrayEquals(bytes("0A 6D 69 6E 65 63 72 61 66 74 3A"), OutByteBuffer().apply { Codecs.IDENTIFIER.write(this, "minecraft:") }.toArray())

        fun trimMaterial(palette: String) = InByteBuffer(OutByteBuffer().apply { writeVarInt(0); writeString(palette); writeNBTTag("T", true) }.toArray())
        val trim = ItemComponentCodecs["minecraft:provides_trim_material"].read(trimMaterial("bolt")) as Codecs.IdOr<*>
        assertEquals((trim.value as Map<*, *>)["palette_id"], "minecraft:bolt")
        assertThrows(IllegalArgumentException::class.java) { ItemComponentCodecs["minecraft:provides_trim_material"].read(trimMaterial("Bolt")) }

        fun bannerPattern(asset: String) = ItemComponentCodecs["minecraft:banner_patterns"].read(InByteBuffer(OutByteBuffer().apply {
            writeVarInt(1); writeVarInt(0); writeString(asset); writeString("key"); writeVarInt(0)
        }.toArray())) as List<*>
        val layer = bannerPattern("stripe").single() as Map<*, *>
        assertEquals(((layer["pattern"] as Codecs.IdOr<*>).value as Map<*, *>)["asset_id"], "minecraft:stripe")
        assertThrows(IllegalArgumentException::class.java) { bannerPattern("Stripe") }
    }

    @Test
    fun `codec nbt components decode canonical data forms`() {
        assertEquals(componentValue("minecraft:map_decorations", mapOf("m" to mapOf("type" to "a:b", "x" to 3, "z" to 0, "rotation" to 0))), mapOf("m" to mapOf("type" to "a:b", "x" to 3.0, "z" to 0.0, "rotation" to 0.0f)))
        assertEquals(componentValue("minecraft:recipes", listOf("r")), listOf("minecraft:r")); assertThrows(IllegalArgumentException::class.java) { componentValue("minecraft:recipes", listOf("Bad")) }
        assertEquals(componentValue("minecraft:debug_stick_state", mapOf("oak_log" to "axis")), mapOf("minecraft:oak_log" to "axis")); assertThrows(IllegalArgumentException::class.java) { componentValue("minecraft:debug_stick_state", mapOf("minecraft:stone" to "axis")) }
        assertEquals(componentValue("minecraft:container_loot", mapOf("loot_table" to "a:b", "seed" to 5)), mapOf("loot_table" to "a:b", "seed" to 5L))
        assertEquals(componentValue("minecraft:container_loot", mapOf("loot_table" to "a:b", "seed" to 0)), mapOf("loot_table" to "a:b")); assertThrows(IllegalArgumentException::class.java) { componentValue("minecraft:container_loot", mapOf("seed" to 5)) }
        assertEquals(componentValue("minecraft:dispense_behavior", "armor_stand"), "minecraft:armor_stand")
        val behavior = componentValue("minecraft:dispense_behavior", listOf(mapOf("type" to "shoot_projectile", "offset" to listOf(0, 1, 0), "scale" to 1, "uncertainty" to 2, "power" to 3, "sound" to mapOf("sound" to "x", "volume" to 1, "pitch" to mapOf("type" to "uniform", "min_inclusive" to 0, "max_exclusive" to 2)))))
        assertEquals(behavior, listOf(mapOf("type" to "minecraft:shoot_projectile", "offset" to listOf(0.0, 1.0, 0.0), "scale" to 1.0, "uncertainty" to 2.0f, "power" to 3.0f, "sound" to linkedMapOf("sound" to "minecraft:x", "volume" to 1.0f, "pitch" to linkedMapOf("type" to "minecraft:uniform", "min_inclusive" to 0.0f, "max_exclusive" to 2.0f)))))
        assertThrows(IllegalArgumentException::class.java) { componentValue("minecraft:dispense_behavior", listOf(mapOf("type" to "shoot_projectile", "offset" to listOf(0, 1, 0), "scale" to 1, "uncertainty" to 2, "power" to 3, "sound" to mapOf("sound" to "x", "volume" to mapOf("type" to "uniform", "min_inclusive" to 2, "max_exclusive" to 1), "pitch" to 1)))) }
        val lock = componentValue("minecraft:lock", mapOf("items" to "stone", "count" to mapOf("min" to 1), "predicates" to mapOf("damage" to mapOf("damage" to 3), "custom_name" to emptyMap<String, Any>())))
        assertEquals(lock, mapOf("items" to "minecraft:stone", "count" to mapOf("min" to 1), "predicates" to mapOf("minecraft:damage" to mapOf("damage" to 3), "minecraft:custom_name" to emptyMap<String, Any>())))
        val partial = PartialPredicateReader(ItemComponentCodecs.PARTIAL_PREDICATE, 0)
        assertEquals(partial(mapOf("damage" to mapOf("min" to 3, "max" to 3))), mapOf("damage" to 3)); assertThrows(IllegalArgumentException::class.java) { partial(mapOf("damage" to mapOf("min" to 5, "max" to 2))) }
        assertEquals(PartialPredicateReader(ItemComponentCodecs.PARTIAL_PREDICATE, 5)(mapOf("items" to mapOf("contains" to listOf(mapOf("count" to mapOf("min" to 2)))))), mapOf("items" to mapOf("contains" to listOf(mapOf("count" to mapOf("min" to 2))))))
        assertEquals(PartialPredicateReader(ItemComponentCodecs.PARTIAL_PREDICATE, 4)(mapOf("a" to 1.toByte())), "{a:1b}")
        val itemTest = mapOf("predicates" to mapOf("minecraft:custom_name" to emptyMap<String, Any>()))
        assertEquals(PartialPredicateReader(ItemComponentCodecs.PARTIAL_PREDICATE, 5)(mapOf("items" to mapOf("contains" to listOf(itemTest)))), mapOf("items" to mapOf("contains" to listOf(itemTest))))
    }

    @Test
    fun `component ids`() {
        assertEquals(0, ItemComponentCodecs.COMPONENT_IDS["minecraft:custom_data"])
        assertEquals(122, ItemComponentCodecs.COMPONENT_IDS["minecraft:cushion/color"])
        assertEquals(119, ItemComponentCodecs.COMPONENT_IDS["minecraft:sign_text_front"])
        assertEquals(123, ItemComponentCodecs.COMPONENT_IDS.size)
        assertEquals(ItemComponentCodecs.COMPONENT_IDS.keys, ItemComponentCodecs.CODECS.keys)
    }

    private fun text(value: Any?) = ItemComponentCodecs["minecraft:custom_name"].read(InByteBuffer(OutByteBuffer().apply { writeNBTTag(value, true) }.toArray()))

    @Test
    fun `item component text follows strict text decoding`() {
        for (bad in listOf(
            mapOf("text" to "Hi", "color" to "RED"), mapOf("text" to "Hi", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:air")),
            mapOf("text" to "Hi", "hover_event" to "minecraft:stone"), mapOf("text" to "Hi", "click_event" to mapOf("action" to "bogus")),
            mapOf("text" to "Hi", "shadow_color" to listOf(1, 1, 1)),
        )) assertThrows(IllegalArgumentException::class.java) { text(bad) }
        assertEquals("Hi", text(mapOf("text" to "Hi")))
    }
    @Test
    fun `color float lists convert any numeric tag`() {
        assertEquals(0xFFFF0000.toInt(), TextDataForm.color(listOf(1, 0.toByte(), 0L)))
        assertEquals(mapOf("text" to "Hi", "shadow_color" to 0xFFFF0000.toInt()), text(mapOf("text" to "Hi", "shadow_color" to listOf(1, 0, 0, 1))))
        assertEquals(mapOf("colors" to listOf(0xFFFF0000.toInt())), hoverComponents(mapOf("minecraft:custom_model_data" to mapOf("colors" to listOf(listOf(1, 0, 0)))))["minecraft:custom_model_data"])
    }

    @Test
    fun `text profile property maps fail only on re-encode and hash`() {
        val codec = ItemComponentCodecs["minecraft:custom_name"]
        val many = mapOf("properties" to mapOf("a" to (1..17).map(Int::toString)))
        fun show(profile: Any) = mapOf("text" to "x", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone", "components" to mapOf("minecraft:profile" to profile)))
        for (value in listOf(mapOf("player" to many), mapOf("player" to mapOf("properties" to mapOf("x".repeat(65) to listOf("v")))), show(many))) {
            val read = text(value)
            assertThrows(IllegalArgumentException::class.java) { codec.write(OutByteBuffer(), read) }
            assertThrows(IllegalArgumentException::class.java) { ComponentDataForm.of(ResourceLocation.of("minecraft:custom_name"), read, null) }
        }
        val lock = componentValue("minecraft:lock", mapOf("components" to mapOf("minecraft:profile" to many)))
        assertThrows(IllegalArgumentException::class.java) { ComponentDataForm.of(ResourceLocation.of("minecraft:lock"), lock, null) }
        val list = mapOf("properties" to (1..17).map { mapOf("name" to "a", "value" to "$it") })
        assertThrows(IllegalArgumentException::class.java) { text(mapOf("player" to list)) }
        assertThrows(IllegalArgumentException::class.java) { text(show(list)) }
    }

    @Test
    fun `sign text filtered lines accept an over-long profile property map`() {
        val line = mapOf("object" to "player", "player" to mapOf("properties" to mapOf("x".repeat(65) to listOf("v"))))
        val out = OutByteBuffer().apply {
            repeat(4) { writeNBTTag("a", true) }
            writeBoolean(true)
            repeat(4) { writeNBTTag(line, true) }
            writeVarInt(0)
            writeBoolean(false)
        }
        val read = ItemComponentCodecs["minecraft:sign_text_front"].read(InByteBuffer(out.toArray())) as Map<*, *>
        assertEquals(4, (read["filtered_messages"] as List<*>).size)
        assertThrows(IllegalArgumentException::class.java) { ItemComponentCodecs["minecraft:sign_text_front"].write(OutByteBuffer(), read) }
    }

    @Test
    fun `written book page with an over-long property map fails the hash`() {
        val line = mapOf("object" to "player", "player" to mapOf("properties" to mapOf("x".repeat(65) to listOf("v"))))
        val codec = ItemComponentCodecs["minecraft:written_book_content"]
        val book = codec.read(InByteBuffer(OutByteBuffer().apply {
            writeString("T")
            writeBoolean(false)
            writeString("A")
            writeVarInt(0)
            writeVarInt(1)
            writeNBTTag(line, true)
            writeBoolean(false)
            writeBoolean(false)
        }.toArray()))
        assertThrows(IllegalArgumentException::class.java) { codec.write(OutByteBuffer(), book) }
        assertThrows(IllegalArgumentException::class.java) { ComponentDataForm.of(ResourceLocation.of("minecraft:written_book_content"), book, null) }
    }

    @Test
    fun `data form texts in signs and attribute modifiers decode like custom name`() {
        val line = mapOf("text" to "x", "click_event" to mapOf("action" to "change_page", "page" to 5, "foo" to 1))
        val expected = mapOf("text" to "x", "click_event" to mapOf("action" to "change_page", "page" to 5))
        fun added(type: String, value: Any) = ComponentDataFormReader.patch(mapOf(type to value), null).added[ResourceLocation.of(type)]
        assertEquals(expected, added("minecraft:custom_name", line))
        val sign = added("minecraft:sign_text_front", mapOf("messages" to listOf(line, "", "", ""))) as Map<*, *>
        assertEquals(expected, (sign["messages"] as List<*>)[0])
        val modifier = mapOf("type" to "armor", "id" to "minecraft:x", "amount" to 1.0, "operation" to "add_value", "slot" to "any", "display" to mapOf("type" to "override", "value" to line))
        val display = ((added("minecraft:attribute_modifiers", listOf(modifier)) as List<*>).single() as Map<*, *>)["display_value"]
        assertEquals(expected, display)
        assertThrows(IllegalArgumentException::class.java) { added("minecraft:custom_name", mapOf("bold" to true)) }
        assertThrows(IllegalArgumentException::class.java) { added("minecraft:sign_text_front", mapOf("messages" to listOf(mapOf("bold" to true), "", "", ""))) }
        assertThrows(IllegalArgumentException::class.java) { added("minecraft:attribute_modifiers", listOf(modifier + ("display" to mapOf("type" to "override", "value" to mapOf("bold" to true))))) }
    }

    @Test
    fun `the property list a read value writes back is checked on re-encode and hash`() {
        val many = mapOf("properties" to mapOf("a" to (1..17).map(Int::toString)))
        val customName = ResourceLocation.of("minecraft:custom_name")

        // A player object read from a property map stores the expanded property list; reading that list back with the check is what fails.
        val player = text(mapOf("player" to many)) as Map<*, *>
        val properties = (player["player"] as Map<*, *>)["properties"] as List<*>
        assertEquals(17, properties.size)
        assertThrows(IllegalArgumentException::class.java) { DataFormCodec.profileProperties(properties) }
        assertEquals(properties, DataFormCodec.profileProperties(properties, check = false).map { property -> property.filterValues { it != null } })
        assertThrows(IllegalArgumentException::class.java) { TextDataForm.of(player) }
        assertEquals(player, TextDataForm.of(player, check = false))
        assertThrows(IllegalArgumentException::class.java) { ComponentDataForm.of(customName, player, null) }
        ComponentDataForm.of(customName, player, null, check = false)

        // A show_item profile component read from a property map: the stored patch holds the list, and reading the patch back with the check fails.
        val shown = text(mapOf("text" to "x", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone", "components" to mapOf("minecraft:profile" to many)))) as Map<*, *>
        val components = (shown["hover_event"] as Map<*, *>)["components"]
        assertThrows(IllegalArgumentException::class.java) { DataFormCodec.patch(components) }
        assertEquals(components, DataFormCodec.patch(components, check = false))

        // The profile component: the wire writer and the hash check the property list; writing it back to its data form does not.
        val profileType = ResourceLocation.of("minecraft:profile")
        val network = ComponentDataFormReader.read(profileType, many, DefaultComponentReader(null))
        assertThrows(IllegalArgumentException::class.java) { ItemComponentCodecs["minecraft:profile"].write(OutByteBuffer(), network) }
        assertThrows(IllegalArgumentException::class.java) { ComponentDataForm.of(profileType, network, null) }
        ComponentDataForm.of(profileType, network, null, check = false)
    }

    @Test
    fun `removed patch entries hash as the empty map`() {
        val patch = ComponentDataForm.patch(ItemComponents(removed = setOf(ResourceLocation.of("minecraft:damage"))), null) as HashNode.MapNode
        assertEquals(ItemComponentHash.crc32c(bytes("02 03")), ItemComponentHash.hashNode(patch.entries.single().second))
    }

    @Test
    fun `a removal beats an add of the same type in a data form patch`() {
        val removed = mapOf("!minecraft:damage" to emptyMap<String, Any>())
        assertEquals(removed, DataFormCodec.patch(linkedMapOf("minecraft:damage" to 3, "!minecraft:damage" to emptyMap<String, Any>())))
        assertEquals(removed, DataFormCodec.patch(linkedMapOf("!damage" to emptyMap<String, Any>(), "damage" to 3)))
        assertEquals(removed, hoverComponents(linkedMapOf("minecraft:damage" to 3, "!minecraft:damage" to emptyMap<String, Any>())))
    }

    @Test
    fun `suspicious stew duration is a strict varint`() {
        roundTrip("minecraft:suspicious_stew_effects", "01 00 A0 01")
        rejects("minecraft:suspicious_stew_effects", "01 00")
        rejects("minecraft:suspicious_stew_effects", "01 00 FF FF FF FF FF 01")
    }

    @Test
    fun `writable book pages are limited to 1024 characters`() {
        val codec = ItemComponentCodecs["minecraft:writable_book_content"]
        fun page(value: String, filtered: String? = null) = InByteBuffer(OutByteBuffer().apply { writeVarInt(1); writeString(value); writeBoolean(filtered != null); filtered?.let { writeString(it) } }.toArray())
        codec.read(page("a".repeat(1024)))
        assertThrows(IllegalArgumentException::class.java) { codec.read(page("a".repeat(1025))) }
        assertThrows(IllegalArgumentException::class.java) { codec.read(page("ok", "b".repeat(1025))) }
    }
    @Test
    fun `codec nbt uses the accounted quota and counts the root for depth`() {
        fun deep(depth: Int): Map<String, Any> { var node: Any = emptyMap<String, Any>(); repeat(depth) { node = mapOf("a" to node) }; return node as Map<String, Any> }
        fun bytes(value: Any?) = OutByteBuffer().apply { writeNBTTag(value, true) }.toArray()
        ItemNbt.read(InByteBuffer(bytes(deep(511))))
        assertThrows(Exception::class.java) { ItemNbt.read(InByteBuffer(bytes(deep(512)))) }
        assertThrows(Exception::class.java) { ItemNbt.read(InByteBuffer(bytes("a")), maxBytes = 20) }
        ItemNbt.read(InByteBuffer(bytes("a")), maxBytes = 38)
    }

    @Test
    fun `nbt negative zero is normalized`() {
        assertEquals(0.0f, ItemNbt.normalize(-0.0f))
        assertEquals(0.0, ItemNbt.normalize(-0.0))
        assertEquals(listOf(0.0f), ItemNbt.normalize(listOf(mapOf("" to -0.0f))))
    }

    /** A can_break list with one predicate holding one direct partial predicate of [type] with [tag], read back to the predicate value. */
    private fun predicateValue(tag: Any?, type: Int = 0): Any? {
        val bytes = OutByteBuffer().apply {
            writeVarInt(1)
            repeat(3) { writeBoolean(false) }
            writeVarInt(0)
            writeVarInt(1)
            writeBoolean(true)
            writeVarInt(type)
            writeNBTTag(tag, true)
        }.toArray()
        val predicate = (ItemComponentCodecs["minecraft:can_break"].read(InByteBuffer(bytes)) as List<*>).single() as Map<*, *>
        return ((predicate["predicates"] as List<*>).single() as Map<*, *>)["value"]
    }

    private fun hoverComponents(components: Map<String, Any>): Map<*, *> {
        val text = TextDataForm.of(mapOf("text" to "x", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone", "components" to components))) as Map<*, *>
        return (text["hover_event"] as Map<*, *>)["components"] as Map<*, *>
    }

    @Test
    fun `nbt and predicate data forms are canonicalized`() {
        val codec = ItemComponentCodecs["minecraft:map_decorations"]
        val decorations = codec.read(InByteBuffer(nbtBytes(mapOf("k" to mapOf("type" to "minecraft:x", "x" to 3, "z" to 0, "rotation" to 0))))) as Map<*, *>
        assertEquals(mapOf("type" to "minecraft:x", "x" to 3.0, "z" to 0.0, "rotation" to 0.0f), decorations["k"])
        codec.write(OutByteBuffer(), decorations)
        val stickState = ItemComponentCodecs["minecraft:debug_stick_state"]
        assertEquals(mapOf("minecraft:oak_log" to "axis"), stickState.read(InByteBuffer(nbtBytes(mapOf("minecraft:oak_log" to "axis")))))
        assertThrows(IllegalArgumentException::class.java) { stickState.read(InByteBuffer(nbtBytes(mapOf("minecraft:oak_log" to "bogus")))) }
        assertEquals(listOf("minecraft:a", "minecraft:b"), ItemComponentCodecs["minecraft:recipes"].read(InByteBuffer(nbtBytes(listOf("minecraft:a", "minecraft:b")))))
        assertEquals(mapOf("damage" to 3), predicateValue(mapOf("damage" to mapOf("min" to 3, "max" to 3))))
        assertEquals("{a:1b}", predicateValue(mapOf("a" to 1.toByte()), 4))
        assertThrows(IllegalArgumentException::class.java) { predicateValue(mapOf("damage" to mapOf("min" to 5, "max" to 2))) }
        assertEquals(BuiltinRegistries["data_component_predicate_type"].entries.map { it.toString() }, DataFormCodec.PREDICATE_TYPES)
    }

    @Test
    fun `nested component patches use the shared schema`() {
        val components = hoverComponents(mapOf(
            "minecraft:debug_stick_state" to mapOf("oak_log" to "axis"),
            "minecraft:custom_model_data" to mapOf("colors" to listOf(listOf(0.0f, 1.0f, 0.5f))),
            "minecraft:profile" to mapOf("name" to "Tester", "texture" to "stone"),
            "minecraft:creative_slot_lock" to emptyMap<String, Any>(),
            "minecraft:consumable" to mapOf("consume_seconds" to 1.6f, "animation" to "eat"),
            "minecraft:equippable" to mapOf("slot" to "mainhand"),
        ))
        assertEquals(mapOf("minecraft:oak_log" to "axis"), components["minecraft:debug_stick_state"])
        assertEquals(mapOf("colors" to listOf(0xFF00FF7F.toInt())), components["minecraft:custom_model_data"])
        assertEquals(mapOf("name" to "Tester", "texture" to "minecraft:stone"), components["minecraft:profile"])
        assertFalse(components.containsKey("minecraft:creative_slot_lock"))
        assertEquals(emptyMap<String, Any>(), components["minecraft:consumable"])
        assertEquals(mapOf("slot" to "mainhand"), components["minecraft:equippable"])
        for (bad in listOf(
            mapOf("minecraft:debug_stick_state" to mapOf("minecraft:oak_log" to "bogus")),
            mapOf("minecraft:lock" to mapOf("components" to mapOf("minecraft:debug_stick_state" to mapOf("minecraft:oak_log" to "bogus")))),
            mapOf("minecraft:custom_model_data" to mapOf("colors" to listOf(listOf(0.0f, 1.0f, 0.5f, 1.0f)))),
        )) {
            assertThrows(IllegalArgumentException::class.java) { hoverComponents(bad) }
        }
    }

    @Test
    fun `inline dialogs and text hovers follow their data forms`() {
        val inline = mapOf("type" to "notice", "title" to mapOf("text" to "T", "bold" to 1.toByte()), "pause" to 1.toByte(), "unknown" to 1)
        val raw = mapOf("text" to "x", "click_event" to mapOf("action" to "show_dialog", "dialog" to inline))
        val dialog = ((TextDataForm.of(raw) as Map<*, *>)["click_event"] as Map<*, *>)["dialog"]
        assertEquals(mapOf("type" to "minecraft:notice", "title" to mapOf("text" to "T", "bold" to true)), dialog)
        val again = TextDataForm.of(mapOf("text" to "x", "click_event" to mapOf("action" to "show_dialog", "dialog" to dialog)))
        assertEquals(ItemComponentHash.hash(TextDataForm.of(raw)), ItemComponentHash.hash(again))
        val show = mapOf("action" to "show_item", "id" to "minecraft:stone", "count" to 1, "components" to mapOf("minecraft:dyed_color" to listOf(0.5f, 0.25f, 1.0f)))
        val expected = mapOf("action" to "show_item", "id" to "minecraft:stone", "components" to mapOf("minecraft:dyed_color" to 0xFF7F3FFF.toInt()))
        assertEquals(mapOf("text" to "x", "hover_event" to expected), TextDataForm.of(mapOf("text" to "x", "hover_event" to show)))
        rejects("minecraft:custom_name", "0A 08 00 04 74 65 78 74 00 01 78 08 00 0B 68 6F 76 65 72 5F 65 76 65 6E 74 00 0F 6D 69 6E 65 63 72 61 66 74 3A 73 74 6F 6E 65 00")
        assertThrows(IllegalArgumentException::class.java) { TextDataForm.of(mapOf("text" to "x", "click_event" to mapOf("action" to "show_dialog", "dialog" to "bad id"))) }
        val reference = TextDataForm.of(mapOf("text" to "x", "click_event" to mapOf("action" to "show_dialog", "dialog" to "x"))) as Map<*, *>
        assertEquals("minecraft:x", (reference["click_event"] as Map<*, *>)["dialog"])
    }

    @Test
    fun `dispense behaviors reuse the synced schema`() {
        val volume = mapOf("type" to "minecraft:uniform", "min_inclusive" to 2.0f, "max_exclusive" to 1.0f)
        val behavior = mapOf("type" to "minecraft:shoot_projectile", "offset" to listOf(0, 0, 0), "scale" to 1, "uncertainty" to 0.0f, "power" to 1.0f)
        assertEquals(listOf(behavior + mapOf("offset" to listOf(0.0, 0.0, 0.0), "scale" to 1.0)), DataFormCodec.dispenseBehavior(listOf(behavior)))
        val sound = mapOf("sound" to mapOf("sound" to "minecraft:a", "volume" to volume, "pitch" to 1.0f))
        assertThrows(IllegalArgumentException::class.java) { DataFormCodec.dispenseBehavior(listOf(behavior + sound)) }
    }

    @Test
    fun `dispense behavior floats are canonical with positive zero`() {
        val pitch = mapOf("type" to "minecraft:uniform", "min_inclusive" to -0.0, "max_exclusive" to 2)
        val behavior = mapOf(
            "type" to "shoot_projectile", "offset" to listOf(-0.0, 1, 0.5f), "scale" to -0.0f, "uncertainty" to -0.0, "power" to 2,
            "sound" to mapOf("sound" to "minecraft:a", "volume" to -0.0f, "pitch" to pitch),
        )
        val expected = listOf(mapOf(
            "type" to "minecraft:shoot_projectile", "offset" to listOf(0.0, 1.0, 0.5), "scale" to 0.0, "uncertainty" to 0.0f, "power" to 2.0f,
            "sound" to mapOf("sound" to "minecraft:a", "volume" to 0.0f, "pitch" to mapOf("type" to "minecraft:uniform", "min_inclusive" to 0.0f, "max_exclusive" to 2.0f)),
        ))
        val canonical = DataFormCodec.dispenseBehavior(listOf(behavior))
        assertEquals(expected, canonical)
        val fields = (canonical as List<*>).single() as Map<*, *>
        assertEquals(0, (fields["uncertainty"] as Float).toRawBits())
        assertEquals(0L, (fields["scale"] as Double).toRawBits())
        assertEquals(0, ((fields["sound"] as Map<*, *>)["volume"] as Float).toRawBits())
        assertEquals(0L, ((fields["offset"] as List<*>)[0] as Double).toRawBits())
        assertEquals(ItemComponentHash.hash(expected), ItemComponentHash.hash(canonical))
    }

    @Test
    fun `sparse variant names must be known`() {
        fun read(type: String, value: Any) = ComponentDataFormReader.patch(mapOf(type to value), null).added[ResourceLocation.of(type)]
        assertEquals(99, read("minecraft:rabbit/variant", "evil"))
        assertEquals(1281, read("minecraft:tropical_fish/pattern", "clayfish"))
        assertThrows(IllegalArgumentException::class.java) { read("minecraft:tropical_fish/pattern", "minecraft:clayfish") }
        assertEquals(1281, ComponentDataFormReader.patch(mapOf("minecraft:tropical_fish/pattern" to "minecraft:clayfish"), null, aliases = true).added[ResourceLocation.of("minecraft:tropical_fish/pattern")])
        assertThrows(IllegalArgumentException::class.java) { read("minecraft:rabbit/variant", "toast") }
        assertThrows(IllegalArgumentException::class.java) { read("minecraft:tropical_fish/pattern", "nemo") }
        assertEquals(HashNode.StringNode("evil"), ComponentDataForm.of(ResourceLocation.of("minecraft:rabbit/variant"), 99, null))
    }

    @Test
    fun `text hover uuid and player profile use canonical data forms`() {
        val uuidString = "00000001-0000-0002-0000-000300000004"
        val uuid = intArrayOf(1, 2, 3, 4)
        val hover = TextDataForm.of(mapOf("text" to "x", "hover_event" to mapOf("action" to "show_entity", "id" to "minecraft:pig", "uuid" to uuidString))) as Map<*, *>
        assertArrayEquals(uuid, ((hover["hover_event"] as Map<*, *>)["uuid"]) as IntArray)
        val hoverNbt = mapOf("text" to "x", "hover_event" to mapOf("action" to "show_entity", "id" to "minecraft:pig", "uuid" to uuid))
        val hoverDecoded = ItemComponentCodecs["minecraft:custom_name"].read(InByteBuffer(nbtBytes(hoverNbt)))
        assertArrayEquals(uuid, (((hoverDecoded as Map<*, *>)["hover_event"] as Map<*, *>)["uuid"]) as IntArray)
        assertEquals(ItemComponentHash.hash(TextDataForm.of(hoverNbt)), ItemComponentHash.hash(hoverDecoded))
        ItemNbt.write(OutByteBuffer(), hoverDecoded)

        val playerNbt = mapOf("object" to "player", "player" to mapOf("id" to uuid, "name" to "Tester", "texture" to "a:b"), "hat" to 0.toByte())
        val player = ItemComponentCodecs["minecraft:custom_name"].read(InByteBuffer(nbtBytes(playerNbt))) as Map<*, *>
        assertArrayEquals(uuid, (player["player"] as Map<*, *>)["id"] as IntArray)
        assertEquals("a:b", (player["player"] as Map<*, *>)["texture"])
        assertEquals(false, player["hat"])
        assertEquals(true, player["hat"] is Boolean)
        assertEquals(ItemComponentHash.hash(TextDataForm.of(playerNbt)), ItemComponentHash.hash(player))
        ItemNbt.write(OutByteBuffer(), player)
        assertThrows(IllegalArgumentException::class.java) {
            TextDataForm.of(mapOf("object" to "player", "player" to mapOf("id" to uuidString)))
        }
    }

    @Test
    fun `text data form colors arguments and shadow numbers`() {
        for (color in listOf("#--1", "#-+0", "#++1")) {
            assertThrows(IllegalArgumentException::class.java) { TextDataForm.of(mapOf("text" to "x", "color" to color)) }
        }
        val withTrue = TextDataForm.of(mapOf("translate" to "k", "with" to listOf(true))) as Map<*, *>
        assertEquals(listOf(true), withTrue["with"])
        assertEquals(HashNode.BooleanNode(true), HashNode.of((withTrue["with"] as List<*>)[0]))
        assertEquals(1, (TextDataForm.of(mapOf("text" to "x", "shadow_color" to 1.9f)) as Map<*, *>)["shadow_color"])
        assertEquals(0, (TextDataForm.of(mapOf("text" to "x", "shadow_color" to Float.NaN)) as Map<*, *>)["shadow_color"])
        assertEquals(-1, (TextDataForm.of(mapOf("text" to "x", "shadow_color" to -1.9)) as Map<*, *>)["shadow_color"])
    }

    @Test
    fun `snbt data forms drop negative zero`() {
        fun added(type: String, value: Any) = ComponentDataFormReader.patch(mapOf(type to value), null).added[ResourceLocation.of(type)]
        val custom = added("minecraft:custom_data", "{a:-0.0f}") as Map<*, *>
        assertEquals(0, (custom["a"] as Float).toRawBits())
        val bucket = added("minecraft:bucket_entity_data", "{a:-0.0d}") as Map<*, *>
        assertEquals(0L, (bucket["a"] as Double).toRawBits())
        val predicate = (added("minecraft:can_break", mapOf("nbt" to "{a:-0.0f}")) as List<*>).single() as Map<*, *>
        assertEquals(0, ((predicate["nbt"] as Map<*, *>)["a"] as Float).toRawBits())
    }

    @Test
    fun `firework explosion data form always has shape`() {
        val value = linkedMapOf("shape" to 0, "colors" to emptyList<Int>(), "fade_colors" to emptyList<Int>(), "has_trail" to false, "has_twinkle" to false)
        assertEquals(
            HashNode.MapNode(listOf(HashNode.StringNode("shape") to HashNode.StringNode("small_ball"))),
            ComponentDataForm.of(ResourceLocation.of("minecraft:firework_explosion"), value, null),
        )
        assertThrows(IllegalArgumentException::class.java) {
            ComponentDataFormReader.patch(mapOf("minecraft:firework_explosion" to emptyMap<String, Any>()), null)
        }
    }

    @Test
    fun `string byte limits reject oversized prefixes before reading`() {
        fun prefix(length: Int) = OutByteBuffer().apply { writeVarInt(length) }.toArray()
        fun reject(id: String, vararg parts: ByteArray) {
            val data = parts.reduce { all, part -> all + part }
            assertThrows(IllegalArgumentException::class.java) { ItemComponentCodecs[id].read(InByteBuffer(data)) }
        }
        reject("minecraft:profile", bytes("00 00 00 01"), prefix(193))
        reject("minecraft:profile", bytes("00 00 00 01 01 61"), prefix(98302))
        reject("minecraft:profile", bytes("00 00 00 01 01 61 01 62 01"), prefix(3073))
        reject("minecraft:profile", bytes("00 01"), prefix(49))
        reject("minecraft:writable_book_content", bytes("01"), prefix(3073))
        reject("minecraft:written_book_content", prefix(97))
        reject("minecraft:written_book_content", bytes("01 54 00"), prefix(98302))
    }

    @Test
    fun `data form patch removes beats adds and skips components without data forms`() {
        assertThrows(IllegalArgumentException::class.java) {
            ComponentDataFormReader.patch(mapOf("!minecraft:max_stack_size" to mapOf("a" to 1)), null)
        }
        val patch = ComponentDataFormReader.patch(linkedMapOf(
            "minecraft:damage" to 5,
            "!minecraft:max_stack_size" to emptyMap<String, Any>(),
            "!minecraft:damage" to emptyMap<String, Any>(),
            "minecraft:max_stack_size" to 64,
        ), null)
        assertEquals(emptyMap<String, Any>(), patch.added)
        assertEquals(listOf(ResourceLocation.of("minecraft:damage"), ResourceLocation.of("minecraft:max_stack_size")), patch.removed.toList())
        for (type in listOf("minecraft:creative_slot_lock", "minecraft:additional_trade_cost", "minecraft:map_post_processing")) {
            assertTrue(ComponentDataFormReader.patch(mapOf(type to emptyMap<String, Any>()), null).added.isEmpty(), type)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ComponentDataFormReader.patch(mapOf("minecraft:use_remainder" to mapOf(
                "id" to "minecraft:stone",
                "components" to mapOf("!minecraft:max_stack_size" to mapOf("a" to 1)),
            )), null)
        }
        val template = ComponentDataFormReader.patch(mapOf("minecraft:use_remainder" to mapOf(
            "id" to "minecraft:stone",
            "components" to mapOf("minecraft:creative_slot_lock" to emptyMap<String, Any>()),
        )), null).added[ResourceLocation.of("minecraft:use_remainder")] as ItemStackTemplate
        assertTrue(template.components.added.isEmpty())
    }

    @Test
    fun `data forms without registries keep registry names`() {
        val components = mapOf("minecraft:enchantments" to mapOf("minecraft:sharpness" to 2), "minecraft:block_transformer" to "minecraft:axe")
        val hover = mapOf("text" to "x", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone", "components" to components))
        assertEquals(hover, TextDataForm.of(hover))
        val dialog = mapOf("type" to "notice", "title" to "T", "body" to mapOf("type" to "item", "item" to mapOf("id" to "minecraft:stone", "components" to components)))
        val body = mapOf("type" to "minecraft:item", "item" to mapOf("id" to "minecraft:stone", "components" to components))
        assertEquals(mapOf("type" to "minecraft:notice", "title" to "T", "body" to listOf(body)), DataFormCodec.dialogDataForm(dialog))
    }

    @Test
    fun `text object identifiers and font canonicalize`() {
        assertEquals(
            mapOf("sprite" to "minecraft:block/stone"),
            TextDataForm.of(mapOf("object" to "atlas", "sprite" to "block/stone", "atlas" to "blocks")),
        )
        assertEquals(
            mapOf("sprite" to "baz:qux", "atlas" to "foo:bar"),
            TextDataForm.of(mapOf("atlas" to "foo:bar", "sprite" to "baz:qux")),
        )
        assertEquals(
            mapOf("text" to "x", "font" to "minecraft:alt"),
            TextDataForm.of(mapOf("text" to "x", "font" to "alt")),
        )
        assertEquals(
            mapOf("player" to mapOf("name" to "Tester")),
            TextDataForm.of(mapOf("object" to "player", "player" to "Tester")),
        )
        assertThrows(IllegalArgumentException::class.java) {
            TextDataForm.of(mapOf("object" to "player", "player" to mapOf("name" to "a b")))
        }
    }

    @Test
    fun `written book data form author has no length limit`() {
        val author = "A".repeat(40000)
        val book = ComponentDataFormReader.patch(mapOf("minecraft:written_book_content" to mapOf(
            "title" to mapOf("raw" to "T"), "author" to author, "pages" to emptyList<Any>(),
        )), null).added[ResourceLocation.of("minecraft:written_book_content")] as Map<*, *>
        assertEquals(author, book["author"])
    }

    @Test
    fun `written book resolved defaults to false`() {
        fun read(value: Any) = ComponentDataFormReader.patch(mapOf("minecraft:written_book_content" to value), null)
            .added[ResourceLocation.of("minecraft:written_book_content")] as Map<*, *>
        val book = mapOf("title" to "T", "author" to "A")
        assertEquals(false, read(book)["resolved"])
        assertEquals(0, read(book)["generation"])
        assertEquals(emptyList<Any>(), read(book)["pages"])
        assertEquals(true, read(book + ("resolved" to true))["resolved"])
    }

    @Test
    fun `suspicious stew duration is lenient`() {
        fun read(duration: Any?): Map<*, *> = (ComponentDataFormReader.patch(mapOf(
            "minecraft:suspicious_stew_effects" to listOf(mapOf("id" to "minecraft:speed", "duration" to duration)),
        ), null).added[ResourceLocation.of("minecraft:suspicious_stew_effects")] as List<*>).single() as Map<*, *>
        assertEquals(160, read("bad")["duration"])
        assertEquals(160, read(null)["duration"])
        assertEquals(37, read(37)["duration"])
    }

    @Test
    fun `inline sound range is lenient`() {
        fun read(range: Any?): Map<*, *> {
            val instrument = (ComponentDataFormReader.patch(mapOf("minecraft:instrument" to mapOf(
                "sound_event" to mapOf("sound_id" to "bell", "range" to range),
                "use_duration" to 1.0f, "range" to 1.0f, "description" to "x",
            )), null).added[ResourceLocation.of("minecraft:instrument")] as Codecs.IdOr<*>).value as Map<*, *>
            return (instrument["sound_event"] as Codecs.IdOr<*>).value as Map<*, *>
        }
        assertEquals("minecraft:bell", read("bad")["sound_name"])
        assertEquals(null, read("bad")["fixed_range"])
        assertEquals(2.0f, read(2.0f)["fixed_range"])
    }

    @Test
    fun `entity data forms accept snbt strings`() {
        fun added(type: String, value: Any) = ComponentDataFormReader.patch(mapOf(type to value), null).added[ResourceLocation.of(type)]
        val entity = added("minecraft:entity_data", "{id:\"minecraft:pig\",CustomName:\"x\"}") as Map<*, *>
        assertEquals(mapOf("CustomName" to "x"), entity["data"])
        assertThrows(IllegalArgumentException::class.java) { added("minecraft:entity_data", "{CustomName:\"x\"}") }
        val blockEntity = added("minecraft:block_entity_data", "{id:\"minecraft:chest\",Lock:\"x\"}") as Map<*, *>
        assertEquals(mapOf("Lock" to "x"), blockEntity["data"])
        assertThrows(IllegalArgumentException::class.java) { added("minecraft:block_entity_data", "{Lock:\"x\"}") }
        val bee = (added("minecraft:bees", listOf(mapOf(
            "entity_data" to "{id:\"minecraft:pig\",CustomName:\"x\"}", "ticks_in_hive" to 0, "min_ticks_in_hive" to 600,
        ))) as List<*>).single() as Map<*, *>
        assertEquals(mapOf("CustomName" to "x"), bee["entity_data"])
        assertThrows(IllegalArgumentException::class.java) {
            added("minecraft:bees", listOf(mapOf("entity_data" to "{CustomName:\"x\"}", "ticks_in_hive" to 0, "min_ticks_in_hive" to 600)))
        }
    }

    @Test
    fun `data form reads canonicalize identifiers`() {
        val patch = ComponentDataFormReader.patch(mapOf(
            "minecraft:item_model" to "stone",
            "minecraft:tooltip_style" to "stone",
            "minecraft:note_block_sound" to "block.note_block.harp",
            "minecraft:use_cooldown" to mapOf("seconds" to 1.0f, "cooldown_group" to "pearls"),
            "minecraft:attribute_modifiers" to listOf(mapOf("type" to "armor", "id" to "test/modifier", "amount" to 1.0, "operation" to "add_value", "slot" to "any")),
            "minecraft:equippable" to mapOf("slot" to "mainhand", "asset_id" to "test/model", "camera_overlay" to "test/overlay"),
        ), null)
        fun added(type: String) = patch.added[ResourceLocation.of(type)]
        assertEquals("minecraft:stone", added("minecraft:item_model"))
        assertEquals("minecraft:stone", added("minecraft:tooltip_style"))
        assertEquals("minecraft:block.note_block.harp", added("minecraft:note_block_sound"))
        assertEquals("minecraft:pearls", (added("minecraft:use_cooldown") as Map<*, *>)["cooldown_group"])
        assertEquals("minecraft:test/modifier", ((added("minecraft:attribute_modifiers") as List<*>).single() as Map<*, *>)["id"])
        val equippable = added("minecraft:equippable") as Map<*, *>
        assertEquals("minecraft:test/model", equippable["asset_id"])
        assertEquals("minecraft:test/overlay", equippable["camera_overlay"])

        assertEquals(mapOf("minecraft:item_model" to "minecraft:stone"), DataFormCodec.patch(mapOf("minecraft:item_model" to "stone"), null))
        fun nodes(type: String, value: Any?) = (ComponentDataForm.of(ResourceLocation.of(type), value, null) as HashNode.MapNode)
            .entries.associate { ((it.first as HashNode.StringNode).value) to it.second }
        assertEquals(
            HashNode.StringNode("minecraft:pearls"),
            nodes("minecraft:use_cooldown", mapOf("seconds" to 1.0f, "cooldown_group" to "pearls"))["cooldown_group"],
        )
        val modifier = (ComponentDataForm.of(ResourceLocation.of("minecraft:attribute_modifiers"), listOf(mapOf(
            "attribute" to 1, "id" to "test/modifier", "amount" to 1.0, "operation" to 0, "slot" to 0, "display_type" to 0, "display_value" to null,
        )), null) as HashNode.ListNode).elements.single() as HashNode.MapNode
        assertEquals(
            HashNode.StringNode("minecraft:test/modifier"),
            modifier.entries.first { (it.first as HashNode.StringNode).value == "id" }.second,
        )
        val equipment = nodes("minecraft:equippable", equippable)
        assertEquals(HashNode.StringNode("minecraft:test/model"), equipment["asset_id"])
        assertEquals(HashNode.StringNode("minecraft:test/overlay"), equipment["camera_overlay"])
    }

    @Test
    fun `block predicate range leaves out absent bounds`() {
        val value = ItemComponentCodecs["minecraft:can_break"].read(InByteBuffer(bytes("01 00 01 01 03 61 67 65 00 01 01 31 00 00 00 00")))
        fun map(vararg entries: Pair<String, HashNode>) = HashNode.MapNode(entries.map { HashNode.StringNode(it.first) to it.second })
        assertEquals(map("state" to map("age" to map("min" to HashNode.StringNode("1")))), ComponentDataForm.of(ResourceLocation.of("minecraft:can_break"), value, null))
    }

    @Test
    fun `data form numbers narrow to the field type`() {
        fun added(type: String, value: Any) = ComponentDataFormReader.patch(mapOf(type to value), null).added[ResourceLocation.of(type)] as Map<*, *>
        val effect = mapOf("id" to "minecraft:speed", "amplifier" to 300, "hidden_effect" to mapOf("amplifier" to (-1).toByte()))
        val details = ((added("minecraft:potion_contents", mapOf("custom_effects" to listOf(effect)))["custom_effects"] as List<*>).single() as Map<*, *>)["details"] as Map<*, *>
        assertEquals(44, details["amplifier"])
        assertEquals(255, (details["hidden_effect"] as Map<*, *>)["amplifier"])
        val fireworks = added("minecraft:fireworks", mapOf("flight_duration" to 300))
        assertEquals(44, fireworks["flight_duration"])
        ComponentDataForm.of(ResourceLocation.of("minecraft:fireworks"), fireworks, null)
        for (flag in listOf(0.5f, Float.NaN, 2)) {
            val display = added("minecraft:tooltip_display", mapOf("split_lines" to flag, "hide_tooltip" to flag))
            assertEquals(true, display["split_lines"], "$flag")
            assertEquals(true, display["hide_tooltip"], "$flag")
        }
    }

    @Test
    fun `item predicate leaves out empty components and predicates`() {
        assertEquals(mapOf("items" to "minecraft:stone"), componentValue("minecraft:lock", mapOf("items" to "stone", "components" to emptyMap<String, Any>(), "predicates" to emptyMap<String, Any>())))
    }

    @Test
    fun `item predicate writes empty components when only components without a data form were given`() {
        val lock = componentValue("minecraft:lock", mapOf("components" to mapOf("minecraft:creative_slot_lock" to emptyMap<String, Any>())))
        assertEquals(mapOf("components" to emptyMap<String, Any>()), lock)
        assertEquals(HashNode.MapNode(listOf(HashNode.StringNode("components") to HashNode.MapNode(emptyList()))), ComponentDataForm.of(ResourceLocation.of("minecraft:lock"), lock, null))
    }

    private fun registries() = Registries(false, Versions.AUTOMATIC).apply {
        item.add(1, object : Item(minecraft("stone")) {})
        potion.addItem(minecraft("swiftness"), 0)
        statusEffect.add(1, MovementEffect.Speed)
        attribute.addItem(minecraft("armor"), 0)
        putSynced(minecraft("enchantment"), listOf(minecraft("sharpness") to null))
    }

    @Test
    fun `data forms with registry context reject names the registries do not have`() {
        val registries = registries()
        fun patch(components: Map<String, Any>) = DataFormCodec.patch(components, registries)
        fun modifier(type: String) = mapOf("minecraft:attribute_modifiers" to listOf(mapOf("type" to type, "id" to "minecraft:x", "amount" to 1.0, "operation" to "add_value")))
        patch(mapOf("minecraft:use_remainder" to "minecraft:stone", "minecraft:potion_contents" to mapOf("potion" to "minecraft:swiftness"), "minecraft:repairable" to mapOf("items" to "minecraft:stone")) + modifier("minecraft:armor"))
        for (unknown in listOf(
            mapOf("minecraft:use_remainder" to "minecraft:missing"),
            mapOf("minecraft:bundle_contents" to listOf(mapOf("id" to "minecraft:missing"))),
            mapOf("minecraft:potion_contents" to mapOf("potion" to "minecraft:missing")),
            mapOf("minecraft:potion_contents" to mapOf("custom_effects" to listOf(mapOf("id" to "minecraft:missing")))),
            mapOf("minecraft:repairable" to mapOf("items" to listOf("minecraft:stone", "minecraft:missing"))),
            modifier("minecraft:missing"),
        )) assertThrows(IllegalArgumentException::class.java, { patch(unknown) }, unknown.toString())

        DataFormCodec.partialPredicate("enchantments", listOf(mapOf("enchantments" to "minecraft:sharpness")), registries)
        assertThrows(IllegalArgumentException::class.java) { DataFormCodec.partialPredicate("enchantments", listOf(mapOf("enchantments" to "minecraft:missing")), registries) }
        DataFormCodec.itemPredicate(mapOf("items" to "minecraft:stone"), registries)
        assertThrows(IllegalArgumentException::class.java) { DataFormCodec.itemPredicate(mapOf("items" to listOf("minecraft:stone", "minecraft:missing")), registries) }
    }

    @Test
    fun `show_item names an item the registries have`() {
        fun hover(id: String) = mapOf("text" to "x", "hover_event" to mapOf("action" to "show_item", "id" to id))
        assertEquals(hover("minecraft:stone"), TextDataForm.of(hover("minecraft:stone"), registries()))
        assertThrows(IllegalArgumentException::class.java) { TextDataForm.of(hover("minecraft:missing"), registries()) }
    }

    @Test
    fun `template components must be a map`() {
        assertThrows(IllegalArgumentException::class.java) { ComponentDataFormReader.patch(mapOf("minecraft:use_remainder" to mapOf("id" to "minecraft:stone", "components" to "x")), null) }
        assertThrows(IllegalArgumentException::class.java) { ComponentDataFormReader.patch(mapOf("minecraft:bundle_contents" to listOf(mapOf("id" to "minecraft:stone", "components" to listOf<Any>()))), null) }
    }

    @Test
    fun `data form fields without a default are required`() {
        fun read(type: String, value: Any) = ComponentDataFormReader.patch(mapOf(type to value), null)
        fun complete(type: String, fields: Map<String, Any>, wrap: (Map<String, Any>) -> Any) {
            read(type, wrap(fields))
            for (key in fields.keys) assertThrows(RuntimeException::class.java, { read(type, wrap(fields - key)) }, "$type without $key")
        }
        read("minecraft:blocks_attacks", emptyMap<String, Any>())
        complete("minecraft:blocks_attacks", mapOf("base" to 0.0f, "factor" to 1.0f)) { mapOf("damage_reductions" to listOf(it)) }
        complete("minecraft:blocks_attacks", mapOf("threshold" to 1.0f, "base" to 0.0f, "factor" to 1.0f)) { mapOf("item_damage" to it) }
        complete("minecraft:consumable", mapOf("effects" to emptyList<Any>())) { mapOf("on_consume_effects" to listOf(it + ("type" to "minecraft:apply_effects"))) }
    }

    @Test
    fun `enum data forms are bare names`() {
        fun read(type: String, value: Any) = ComponentDataFormReader.patch(mapOf(type to value), null)
        val modifier = mapOf("type" to "minecraft:armor", "id" to "minecraft:x", "amount" to 1.0, "operation" to "add_value")
        read("minecraft:attribute_modifiers", listOf(modifier + ("slot" to "mainhand")))
        read("minecraft:consumable", mapOf("on_consume_effects" to listOf(mapOf("type" to "clear_all_effects"), mapOf("type" to "minecraft:clear_all_effects"))))
        for ((type, value) in listOf(
            "minecraft:attribute_modifiers" to listOf(modifier + ("slot" to "minecraft:mainhand")),
            "minecraft:consumable" to mapOf("animation" to "minecraft:eat"),
            "minecraft:base_color" to "minecraft:red",
            "minecraft:fox/variant" to "minecraft:red",
            "minecraft:rabbit/variant" to "minecraft:white",
            "minecraft:firework_explosion" to mapOf("shape" to "minecraft:star"),
        )) assertThrows(IllegalArgumentException::class.java, { read(type, value) }, type)
        val slot = mapOf("modifiers" to mapOf("contains" to listOf(mapOf("slot" to "minecraft:mainhand"))))
        assertThrows(IllegalArgumentException::class.java) { DataFormCodec.partialPredicate("attribute_modifiers", slot, null) }
    }

    @Test
    fun `the client's own data also accepts enum names in the default namespace`() {
        fun read(type: String, value: Any) = ComponentDataFormReader.patch(mapOf(type to value), null, aliases = true).added[ResourceLocation.of(type)]
        assertEquals(2, read("minecraft:rarity", "minecraft:rare"))
        assertEquals(14, read("minecraft:base_color", "minecraft:red"))
        assertEquals(99, read("minecraft:rabbit/variant", "minecraft:evil"))
        assertEquals(mapOf("minecraft:rarity" to "rare"), DataFormCodec.patch(mapOf("minecraft:rarity" to "minecraft:rare"), aliases = true))
        assertThrows(IllegalArgumentException::class.java) { DataFormCodec.patch(mapOf("minecraft:rarity" to "minecraft:rare")) }
        assertThrows(IllegalArgumentException::class.java) { DataFormCodec.patch(mapOf("minecraft:rarity" to "other:rare"), aliases = true) }
        val slot = mapOf("modifiers" to mapOf("contains" to listOf(mapOf("slot" to "minecraft:mainhand", "operation" to "minecraft:add_value"))))
        assertEquals(mapOf("modifiers" to mapOf("contains" to listOf(mapOf("operation" to "add_value", "slot" to "mainhand")))), DataFormCodec.partialPredicate("attribute_modifiers", slot, null, aliases = true))
        val shape = mapOf("explosions" to mapOf("contains" to listOf(mapOf("shape" to "minecraft:star"))))
        DataFormCodec.partialPredicate("fireworks", shape, null, aliases = true)
        assertThrows(IllegalArgumentException::class.java) { DataFormCodec.partialPredicate("fireworks", shape, null) }
    }

    @Test
    fun `a patch names only known component types, removed or not`() {
        for (key in listOf("!minecraft:nope", "minecraft:nope")) {
            assertThrows(IllegalArgumentException::class.java, { ComponentDataFormReader.patch(mapOf(key to emptyMap<String, Any>()), null) }, key)
            assertThrows(IllegalArgumentException::class.java, { DataFormCodec.patch(mapOf(key to emptyMap<String, Any>())) }, key)
        }
        assertEquals(setOf(ResourceLocation.of("minecraft:rarity")), ComponentDataFormReader.patch(mapOf("!minecraft:rarity" to emptyMap<String, Any>()), null).removed)
    }

    @Test
    fun `potion effect predicate keys name effects the registries have`() {
        fun effects(id: String) = mapOf("effects" to mapOf("contains" to listOf(mapOf(id to emptyMap<String, Any>()))))
        DataFormCodec.partialPredicate("potion_contents", effects("minecraft:speed"), registries())
        DataFormCodec.partialPredicate("potion_contents", effects("minecraft:missing"), null)
        assertThrows(IllegalArgumentException::class.java) { DataFormCodec.partialPredicate("potion_contents", effects("minecraft:missing"), registries()) }
    }

    @Test
    fun `stored text decodes like the text codec, trying each implicit content`() {
        val implicit = mapOf("selector" to 5, "nbt" to "a", "entity" to "@s")
        val nbt = TextDataForm.read(implicit)
        assertEquals("a", (nbt as Map<*, *>)["nbt"])
        assertFalse("selector" in nbt)
        assertThrows(IllegalArgumentException::class.java) { TextDataForm.read(implicit + ("type" to "selector")) }
        fun pages(text: Any) = mapOf("pages" to mapOf("contains" to listOf(text)))
        assertEquals(pages(nbt), DataFormCodec.partialPredicate("written_book_content", pages(implicit), null))
        assertThrows(IllegalArgumentException::class.java) { DataFormCodec.partialPredicate("written_book_content", pages(implicit + ("type" to "selector")), null) }
        assertEquals(nbt, ComponentDataFormReader.patch(mapOf("minecraft:item_name" to implicit), null).added[ResourceLocation.of("minecraft:item_name")])
    }

    /** Session tags: the item tag `empty` bound to an empty list, the block tag `empty` bound to no ids; no others. */
    private fun sessionTags() = TagManager(
        mapOf(MinecraftTagTypes.ITEM to TagList(mapOf(minecraft("empty") to Tag(emptySet())))),
        mapOf(MinecraftTagTypes.BLOCK to mapOf(minecraft("empty") to IntArray(0))),
    )

    @Test
    fun `data-form tags must be session tags, also inside nested block predicates`() {
        fun canBreak(blocks: String) = mapOf("minecraft:can_break" to mapOf("blocks" to blocks))
        fun nestedCanBreak(predicate: Any) = mapOf("minecraft:use_remainder" to mapOf("id" to "minecraft:stone", "components" to mapOf("minecraft:can_break" to listOf(predicate))))
        fun enchantmentTag(tag: String) = mapOf("predicates" to mapOf("minecraft:enchantments" to listOf(mapOf("enchantments" to tag))))
        val accepted = listOf(
            mapOf("minecraft:repairable" to mapOf("items" to "#minecraft:empty")),
            mapOf("minecraft:lock" to mapOf("items" to "#minecraft:empty")),
            canBreak("#minecraft:empty"),
            nestedCanBreak(mapOf("blocks" to "#minecraft:empty")),
        )
        val unknown = listOf(
            mapOf("minecraft:repairable" to mapOf("items" to "#minecraft:missing")),
            mapOf("minecraft:lock" to mapOf("items" to "#minecraft:missing")),
            mapOf("minecraft:lock" to mapOf("components" to canBreak("#minecraft:missing"))),
            canBreak("#minecraft:missing"),
            nestedCanBreak(mapOf("blocks" to "#minecraft:missing")),
            nestedCanBreak(enchantmentTag("#minecraft:missing")),
            mapOf("minecraft:lock" to enchantmentTag("#minecraft:missing")),
        )
        DataFormCodec.withTags(sessionTags()) {
            for (patch in accepted) {
                DataFormCodec.patch(patch, registries())
                ComponentDataFormReader.patch(patch, registries())
            }
            for (patch in unknown) {
                assertThrows(IllegalArgumentException::class.java, { DataFormCodec.patch(patch, registries()) }, patch.toString())
                assertThrows(IllegalArgumentException::class.java, { ComponentDataFormReader.patch(patch, registries()) }, patch.toString())
            }
            assertThrows(IllegalArgumentException::class.java) { DataFormCodec.partialPredicate("trim", mapOf("material" to "#minecraft:missing"), registries()) }
        }
        for (patch in unknown) DataFormCodec.patch(patch, registries())
    }

    @Test
    fun `tags read for registries being replaced are reported, not checked against the session tags`() {
        val reported = ArrayList<Pair<String, String>>()
        val nested = mapOf("minecraft:can_break" to mapOf("blocks" to "#minecraft:missing", "predicates" to mapOf("minecraft:enchantments" to listOf(mapOf("enchantments" to "#minecraft:other")))))
        DataFormCodec.withTags(sessionTags()) { DataFormCodec.deferReferences({ registry, name -> reported += registry to name }) { ComponentDataFormReader.patch(nested, null) } }
        assertEquals(listOf("block" to "#minecraft:missing", "enchantment" to "#minecraft:other"), reported)
    }

    @Test
    fun `references read for registries being replaced are reported once`() {
        val reported = ArrayList<Pair<String, String>>()
        val predicate = mapOf("items" to "minecraft:stone", "predicates" to mapOf("minecraft:potion_contents" to mapOf("effects" to mapOf("contains" to listOf(mapOf("minecraft:speed" to emptyMap<String, Any>()))))))
        DataFormCodec.deferReferences({ registry, name -> reported += registry to name }) { DataFormCodec.itemPredicate(predicate, null) }
        assertEquals(listOf("item" to "minecraft:stone", "mob_effect" to "minecraft:speed"), reported)
    }

    @Test
    fun `dispense behavior names must be in the session registries`() {
        val registries = registries().apply {
            putSynced(minecraft("dispense_behavior"), listOf(minecraft("default") to null))
            putSynced(minecraft("block_transformer"), listOf(minecraft("axe") to null))
        }
        fun transform(transformer: String) = listOf(mapOf("type" to "minecraft:transform_block", "transformer" to transformer))
        fun shoot(sound: Any) = listOf(mapOf("type" to "minecraft:shoot_projectile", "offset" to listOf(0, 0, 0), "scale" to 1, "uncertainty" to 0.0f, "power" to 1.0f, "sound" to mapOf("sound" to sound, "volume" to 1.0f, "pitch" to 1.0f)))
        val known = listOf("minecraft:default", transform("minecraft:axe"), shoot("minecraft:entity.arrow.shoot"), shoot(mapOf("sound_id" to "minecraft:missing")))
        val unknown = listOf("minecraft:missing", transform("minecraft:missing"), shoot("minecraft:missing"))
        for (value in known) {
            DataFormCodec.dispenseBehavior(value, registries)
            DataFormCodec.patch(mapOf("minecraft:dispense_behavior" to value), registries)
        }
        for (value in unknown) {
            assertThrows(IllegalArgumentException::class.java, { DataFormCodec.dispenseBehavior(value, registries) }, value.toString())
            assertThrows(IllegalArgumentException::class.java, { DataFormCodec.patch(mapOf("minecraft:dispense_behavior" to value), registries) }, value.toString())
            assertThrows(IllegalArgumentException::class.java, { ComponentDataFormReader.patch(mapOf("minecraft:dispense_behavior" to value), registries) }, value.toString())
            DataFormCodec.dispenseBehavior(value, null)
        }
        val reported = ArrayList<Pair<String, String>>()
        DataFormCodec.deferReferences({ registry, name -> reported += registry to name }) { for (value in unknown) DataFormCodec.dispenseBehavior(value, null) }
        assertEquals(listOf("dispense_behavior" to "minecraft:missing", "block_transformer" to "minecraft:missing", "sound_event" to "minecraft:missing"), reported)
    }
}
