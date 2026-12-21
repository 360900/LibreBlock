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

import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.container.creative.ComponentDataFormReader
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemDefaults
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.entities.damage.DamageType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.blocks.TestBlocks
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketEncoder
import org.libreblock.protocol.network.network.client.netty.pipeline.exception.OutExceptionHandler
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.writeHashedSlot
import org.libreblock.tags.TagManager
import io.netty.channel.embedded.EmbeddedChannel
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.Assert.assertThrows
import org.testng.annotations.AfterMethod
import org.testng.annotations.Test

/** Slot, patch, length-prefixed slot and hashed slot vectors of protocol/item-components. */
@Test(groups = ["network"])
class ItemStackSpecTest {
    /** The item-specific defaults are global: each test puts back the ones it replaced. */
    private val replaced = LinkedHashMap<ResourceLocation, Map<ResourceLocation, Any?>?>()

    private fun register(item: ResourceLocation, defaults: Map<ResourceLocation, Any?>) {
        if (item !in replaced) replaced[item] = ItemDefaults.specific(item)
        ItemDefaults.register(item, defaults)
    }

    @AfterMethod(alwaysRun = true)
    fun restoreDefaults() {
        for ((item, previous) in replaced) if (previous == null) ItemDefaults.unregister(item) else ItemDefaults.register(item, previous)
        replaced.clear()
    }

    private val session: PlaySession by lazy { newSession() }

    private fun newSession(): PlaySession {
        return createSession().also { session ->
            ItemComponentCodecs.COMPONENT_IDS.forEach { (name, id) -> session.registries.dataComponentType.addItem(ResourceLocation.of(name), id) }
            session.registries.damageType.parent = null
            listOf("explosion", "player_explosion", "fireworks", "wind_charge").forEachIndexed { id, name -> session.registries.damageType.add(id, DamageType(minecraft(name), 0.1, name, "never")) }
            session.tags = TagManager(ids = mapOf(minecraft("damage_type") to mapOf(minecraft("is_explosion") to intArrayOf(0, 1, 2, 3))))
        }
    }

    private fun bytes(hex: String): ByteArray {
        val clean = hex.replace(" ", "")
        return ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    private fun slot(bytes: String): ByteArray {
        val input = PlayInByteBuffer(bytes(bytes), session)
        val stack = SlotCodec.read(input)
        val out = PlayOutByteBuffer(session)
        SlotCodec.write(out, stack)
        return out.toArray()
    }

    private fun creative(bytes: String): ByteArray {
        val input = PlayInByteBuffer(bytes(bytes), session)
        val stack = CreativeSlotCodec.read(input)
        val out = PlayOutByteBuffer(session)
        SlotCodec.write(out, stack)
        return out.toArray()
    }

    private fun hashed(stack: ItemStack?): ByteArray {
        val out = PlayOutByteBuffer(session)
        out.writeHashedSlot(stack)
        return out.toArray()
    }

    private fun item(name: String) = session.registries.item[ResourceLocation.of(name)]!!
    private fun itemId(name: String) = session.registries.item.getId(item(name))
    private fun type(name: String) = session.registries.dataComponentType.getId(ResourceLocation.of(name))

    private fun varInt(value: Int): ByteArray {
        val out = PlayOutByteBuffer(session)
        out.writeVarInt(value)
        return out.toArray()
    }

    private fun stack(name: String, count: Int = 1, components: ItemComponents = ItemComponents.EMPTY) = ItemStack(item(name), count, components = components)

    @Test
    fun `empty slot`() {
        assertEquals(slot("00"), bytes("00"))
        assertEquals(slot("FF FF FF FF 0F"), bytes("00"))
    }

    @Test
    fun `stone slots`() {
        assertEquals(slot("01 01 00 00"), bytes("01 01 00 00"))
        assertEquals(slot("AC 02 01 00 00"), bytes("AC 02 01 00 00"))
    }

    @Test
    fun `added and removed components`() {
        val input = "01 01 02 01 03 05 15 01 01"
        assertEquals(slot(input), bytes(input))
        assertEquals(slot("01 01 01 02 13 03 01 13"), bytes("01 01 00 02 13 01"))
        assertEquals(slot("01 01 FF FF FF FF 0F 01 01"), bytes("01 01 00 01 01"))
    }

    @Test(expectedExceptions = [IllegalStateException::class])
    fun `negative patch size`() {
        slot("01 01 FF FF FF FF 0F 00")
    }


    @Test
    fun `default normalization`() {
        assertEquals(slot("01 01 00 01 03"), bytes("01 01 00 00"))
        assertEquals(slot("01 01 01 00 01 40"), bytes("01 01 00 00"))
        assertEquals(slot("01 01 02 01 01 40 03 05 01"), bytes("01 01 01 01 03 05 01"))
    }

    @Test
    fun `tooltip display deduplicates hidden components`() {
        assertEquals(slot("01 01 01 00 12 01 00 03 03 01 03"), bytes("01 01 01 00 12 01 00 02 03 01"))
    }

    @Test
    fun `potion amplifier is clamped`() {
        assertEquals(slot("01 01 01 00 36 00 00 01 00 AC 02 00 00 01 01 00 00"), bytes("01 01 01 00 36 00 00 01 00 FF 01 00 00 01 01 00 00"))
    }

    @Test(expectedExceptions = [IllegalArgumentException::class])
    fun `written book generation out of range`() {
        slot("01 01 01 00 3A 00 00 00 04 00 00")
    }

    @Test(expectedExceptions = [IllegalArgumentException::class])
    fun `enchantable zero`() {
        slot("01 01 01 00 1F 00")
    }

    @Test(expectedExceptions = [IllegalArgumentException::class])
    fun `enchantment level above 255`() {
        slot("01 01 01 00 0D 01 00 80 02")
    }

    @Test
    fun `enchantment level zero passes the wire but fails the hash`() {
        val zero = "01 01 01 00 0D 01 00 00"
        assertEquals(slot(zero), bytes(zero))
        hashed(SlotCodec.read(PlayInByteBuffer(bytes("01 01 01 00 0D 01 00 01"), session)))
        assertThrows(IllegalArgumentException::class.java) { hashed(SlotCodec.read(PlayInByteBuffer(bytes(zero), session))) }
    }

    @Test
    fun `a click carrying a level zero enchantment ends the session with a packet error`() {
        val session = newSession()
        val stack = SlotCodec.read(PlayInByteBuffer(bytes("01 01 01 00 0D 01 00 00"), session))
        val connection = NetworkConnection(ServerAddress("test"), false)
        session::connection.forceSet(connection)
        session::error.forceSet(DataObserver(null))
        val client = NettyClient(connection, session)
        connection.state = ProtocolStates.PLAY
        val channel = EmbeddedChannel(PacketEncoder(client), OutExceptionHandler(client))
        assertFalse(channel.writeAndFlush(ContainerClickC2SP(0, 0, 0, 0, 0, 0, Int2ObjectOpenHashMap(), stack)).isSuccess)
        assertTrue(session.error is IllegalArgumentException)
        assertNull(connection.state)
    }

    @Test(expectedExceptions = [IllegalArgumentException::class])
    fun `negative holder set`() {
        slot("01 01 01 00 1B FF FF FF FF 0F")
    }

    @Test
    fun `entity data removes its id`() {
        assertEquals(slot("01 01 01 00 3D 00 0A 08 00 02 69 64 00 01 78 00"), bytes("01 01 01 00 3D 00 0A 00"))
    }

    @Test
    fun `entity data forms accept snbt strings`() {
        fun added(type: String, value: Any) = ComponentDataFormReader.patch(mapOf(type to value), session.registries).added[ResourceLocation.of(type)]
        val entity = added("minecraft:entity_data", "{id:\"minecraft:pig\",CustomName:\"x\"}") as Map<*, *>
        assertEquals(session.registries.entityType.getId(session.registries.entityType[minecraft("pig")]!!), entity["entity_type"])
        assertEquals(mapOf("CustomName" to "x"), entity["data"])
        val blockEntity = added("minecraft:block_entity_data", "{id:\"minecraft:chest\"}") as Map<*, *>
        assertEquals(emptyMap<String, Any>(), blockEntity["data"])
        assertEquals(
            mapOf("minecraft:bees" to listOf(mapOf("entity_data" to mapOf("id" to "minecraft:bee"), "ticks_in_hive" to 0, "min_ticks_in_hive" to 600))),
            DataFormCodec.patch(mapOf("minecraft:bees" to listOf(mapOf(
                "entity_data" to "{id:\"minecraft:bee\"}", "ticks_in_hive" to 0, "min_ticks_in_hive" to 600,
            ))), session.registries),
        )
        assertEquals(
            mapOf("minecraft:block_entity_data" to mapOf("id" to "minecraft:chest")),
            DataFormCodec.patch(mapOf("minecraft:block_entity_data" to "{id:\"minecraft:chest\"}"), session.registries),
        )
    }

    @Test
    fun `intangible projectile becomes empty`() {
        assertEquals(slot("01 01 01 00 16 0A 03 00 01 61 00 00 00 01 00"), bytes("01 01 01 00 16 0A 00"))
    }

    @Test(expectedExceptions = [IllegalArgumentException::class])
    fun `custom data end tag`() {
        slot("01 01 01 00 00 00")
    }

    @Test
    fun `profile properties regrouped`() {
        val input = "01 01 01 00 49 00 00 00 03 01 61 01 31 00 01 62 01 32 00 01 61 01 33 00 00 00 00 00"
        assertEquals(slot(input), bytes("01 01 01 00 49 00 00 00 03 01 61 01 31 00 01 61 01 33 00 01 62 01 32 00 00 00 00 00"))
        assertEquals(slot("01 01 01 00 49 00 00 00 FF FF FF FF 0F 00 00 00 00"), bytes("01 01 01 00 49 00 00 00 00 00 00 00 00"))
    }

    @Test
    fun `use remainder template`() {
        assertEquals(slot("01 01 01 00 19 01 02 00 00"), bytes("01 01 01 00 19 01 02 00 00"))
        assertEquals(slot("01 01 01 00 19 01 01 01 02 03 05 01 03"), bytes("01 01 01 00 19 01 01 00 02 03 01"))
    }

    @Test
    fun `pot decorations template`() {
        val input = "01 01 01 00 4D 01 01 02 00 00 00 00 00"
        assertEquals(slot(input), bytes(input))
    }

    @Test
    fun `container template`() {
        val input = "01 01 01 00 4E 02 01 01 01 00 00 00"
        assertEquals(slot(input), bytes(input))
    }

    @Test
    fun `charged projectiles and bundle templates`() {
        assertEquals(slot("01 01 01 00 34 01 01 01 00 00"), bytes("01 01 01 00 34 01 01 01 00 00"))
        assertEquals(slot("01 01 01 00 35 01 01 01 00 00"), bytes("01 01 01 00 35 01 01 01 00 00"))
    }

    @Test
    fun `length prefixed slot`() {
        assertEquals(creative("01 01 02 01 03 01 05 15 01 01 01"), bytes("01 01 02 01 03 05 15 01 01"))
        assertEquals(creative("01 01 01 00 2A 01 05"), bytes("01 01 01 00 2A 05"))
        assertEquals(creative("01 01 01 00 14 00"), bytes("01 01 01 00 14"))
    }

    @Test
    fun `hashed slots`() {
        val damage = ItemComponents(mapOf(ResourceLocation.of("minecraft:damage") to 5), setOf(ResourceLocation.of("minecraft:max_stack_size")))
        assertEquals(hashed(stack("minecraft:stone", components = damage)), bytes("01 01 01 01 03 26 72 E6 EF 01 01"))

        val explosion = ItemComponents(mapOf(ResourceLocation.of("minecraft:firework_explosion") to linkedMapOf(
            "shape" to 2, "colors" to emptyList<Int>(), "fade_colors" to emptyList<Int>(), "has_trail" to false, "has_twinkle" to false,
        )))
        assertEquals(hashed(stack("minecraft:stone", components = explosion)), bytes("01 01 01 01 47 44 63 8D 42 00"))

        val model = ItemComponents(mapOf(ResourceLocation.of("minecraft:custom_model_data") to linkedMapOf(
            "floats" to listOf(Float.fromBits(0x7FC00000)), "flags" to emptyList<Boolean>(), "strings" to emptyList<String>(), "colors" to emptyList<Int>(),
        )))
        assertEquals(hashed(stack("minecraft:stone", components = model)), bytes("01 01 01 01 11 60 AD 41 56 00"))
        assertEquals(hashed(null), bytes("00"))
    }

    @Test
    fun `hashed slot rejects more than 256 added or removed components`() {
        val added = (0 until 257).associate { ResourceLocation.of("test:added$it") to 0 }
        assertThrows(IllegalArgumentException::class.java) { hashed(stack("minecraft:stone", components = ItemComponents(added = added))) }
        val removed = (0 until 257).map { ResourceLocation.of("test:removed$it") }.toSet()
        assertThrows(IllegalArgumentException::class.java) { hashed(stack("minecraft:stone", components = ItemComponents(removed = removed))) }
    }

    @Test
    fun `sign text equal filtered lines are canonicalized on the wire`() {
        val codec = ItemComponentCodecs["minecraft:sign_text_front"]
        val lines = listOf("A", "", "", "")
        val base = linkedMapOf<String, Any?>("messages" to lines, "filtered_messages" to null, "color" to 0, "has_glowing_text" to false)
        val equal = linkedMapOf<String, Any?>("messages" to lines, "filtered_messages" to lines, "color" to 0, "has_glowing_text" to false)
        fun write(value: Map<String, Any?>) = PlayOutByteBuffer(session).also { codec.write(it, value) }.toArray()
        assertEquals(write(equal).toList(), write(base).toList())
        val raw = bytes("08 00 01 41 08 00 00 08 00 00 08 00 00 01 08 00 01 41 08 00 00 08 00 00 08 00 00 00 00")
        val read = codec.read(PlayInByteBuffer(raw, session)) as Map<*, *>
        assertEquals(read["messages"], lines)
        assertNull(read["filtered_messages"])
        assertEquals(read["color"], 0)
        assertEquals(read["has_glowing_text"], false)
    }

    @Test
    fun `apple defaults`() {
        val apple = item("minecraft:apple")
        register(apple.identifier, mapOf(
            ResourceLocation.of("minecraft:food") to linkedMapOf("nutrition" to 4, "saturation" to 2.4f, "can_always_eat" to false),
        ) + ItemDefaults.common(session.registries))
        val id = itemId("minecraft:apple")
        assertEquals(
            slot("01" + hex(varInt(id)) + "01 01 17 04 40 19 99 9A 00 01"),
            bytes("01" + hex(varInt(id)) + "00 01 01"),
        )
        assertEquals(
            slot("01" + hex(varInt(id)) + "01 01 17 04 40 19 99 9A 00 17"),
            bytes("01" + hex(varInt(id)) + "00 01 17"),
        )
    }

    @Test
    fun `iron sword defaults`() {
        val sword = item("minecraft:iron_sword")
        register(sword.identifier, mapOf(
            ResourceLocation.of("minecraft:weapon") to linkedMapOf("item_damage_per_attack" to 1, "disable_blocking_for_seconds" to 0.0f),
        ))
        val id = hex(varInt(itemId("minecraft:iron_sword")))
        assertEquals(slot("01 $id 01 00 1D 01 00 00 00 00"), bytes("01 $id 00 00"))
        assertEquals(slot("01 $id 01 00 1D 01 80 00 00 00"), bytes("01 $id 01 00 1D 01 80 00 00 00"))
    }

    @Test
    fun `nether star defaults`() {
        val star = item("minecraft:nether_star")
        register(star.identifier, mapOf(
            ResourceLocation.of("minecraft:damage_resistant") to mapOf("types" to Codecs.IdSet("minecraft:is_explosion", null)),
        ) + ItemDefaults.common(session.registries))
        val id = hex(varInt(itemId("minecraft:nether_star")))
        assertEquals(
            slot("01 $id 01 00 1B 00 16 6D 69 6E 65 63 72 61 66 74 3A 69 73 5F 65 78 70 6C 6F 73 69 6F 6E"),
            bytes("01 $id 00 00"),
        )
        assertEquals(slot("01 $id 01 00 1B 05 00 01 02 03"), bytes("01 $id 01 00 1B 05 00 01 02 03"))
    }

    @Test
    fun `totem defaults ignore hidden effects`() {
        val totem = item("minecraft:totem_of_undying")
        register(totem.identifier, mapOf(
            ResourceLocation.of("minecraft:death_protection") to mapOf("death_effects" to listOf(
                mapOf("type" to 2),
                mapOf(
                    "type" to 0,
                    "effects" to listOf(
                        effect(0, 1, 900), effect(1, 1, 100), effect(2, 0, 800),
                    ),
                    "probability" to 1.0f,
                ),
            )),
        ) + ItemDefaults.common(session.registries))
        val id = hex(varInt(itemId("minecraft:totem_of_undying")))
        assertEquals(
            slot("01 $id 01 00 24 02 02 00 03 00 01 84 07 00 01 01 01 00 01 00 01 01 00 01 01 64 00 01 01 00 02 00 A0 06 00 01 01 00 3F 80 00 00"),
            bytes("01 $id 00 00"),
        )
    }


    @Test
    fun `block predicate exact components`() {
        val input = "01 01 01 00 0F 01 00 00 00 02 14 14 00"
        assertEquals(slot(input), bytes(input))
    }

    @Test
    fun `custom data snbt on the wire`() {
        assertEquals(slot("01 01 01 00 00 08 00 06 7B 61 3A 31 62 7D"), bytes("01 01 01 00 00 0A 01 00 01 61 01 00"))
    }

    @Test(expectedExceptions = [IllegalArgumentException::class])
    fun `bucket entity data rejects a string tag`() {
        slot("01 01 01 00 3E 08 00 06 7B 61 3A 31 62 7D")
    }

    @Test
    fun `custom data one empty key compound`() {
        assertEquals(
            slot("01 01 01 00 00 0A 09 00 01 61 0A 00 00 00 01 03 00 00 00 00 00 05 00 00"),
            bytes("01 01 01 00 00 0A 09 00 01 61 03 00 00 00 01 00 00 00 05 00"),
        )
    }


    @Test
    fun `hash range checks`() {
        fun fail(name: String, value: Any?) {
            val stack = stack("minecraft:stone", components = ItemComponents(mapOf(ResourceLocation.of(name) to value)))
            assertFails { hashed(stack) }
        }
        fail("minecraft:can_place_on", emptyList<Any>())
        fail("minecraft:weapon", linkedMapOf("item_damage_per_attack" to 1, "disable_blocking_for_seconds" to -0.0f))
        fail("minecraft:use_effects", linkedMapOf("can_sprint" to false, "interact_vibrations" to true, "speed_multiplier" to -0.0f))
        fail("minecraft:minimum_attack_charge", -0.0f)
        fail("minecraft:fireworks", linkedMapOf("flight_duration" to 256, "explosions" to emptyList<Any>()))
        fail("minecraft:consumable", linkedMapOf(
            "consume_seconds" to 1.6f, "animation" to 1, "sound" to null, "has_consume_particles" to true,
            "effects" to listOf(linkedMapOf("type" to 0, "effects" to emptyList<Any>(), "probability" to -0.0f)),
        ))
    }

    @Test
    fun `fireworks duration low byte`() {
        fun hash(duration: Int) = hashed(stack("minecraft:stone", components = ItemComponents(mapOf(
            ResourceLocation.of("minecraft:fireworks") to linkedMapOf("flight_duration" to duration, "explosions" to emptyList<Any>()),
        ))))
        assertEquals(hash(-1), hash(255))
        assertNotEquals(hash(-256), hash(0))
    }

    @Test
    fun `weapon zero is the empty map`() {
        val stack = stack("minecraft:stone", components = ItemComponents(mapOf(
            ResourceLocation.of("minecraft:weapon") to linkedMapOf("item_damage_per_attack" to 1, "disable_blocking_for_seconds" to 0.0f),
        )))
        assertEquals(hex(hashed(stack).copyOfRange(5, 5)), hex(hashed(stack("minecraft:stone")).copyOfRange(5, 5)))
    }


    @Test
    fun `potion effect data form always writes show_icon`() {
        val type = ResourceLocation.of("minecraft:potion_contents")
        fun form(vararg effects: Map<String, Any?>) = ComponentDataForm.of(type, linkedMapOf("potion_id" to null, "custom_color" to null, "custom_effects" to effects.toList(), "custom_name" to null), session.registries)
        fun node(vararg entries: Pair<String, Any>) = HashNode.MapNode(entries.map { (key, value) -> HashNode.StringNode(key) to (value as? HashNode ?: HashNode.of(value)) })
        val name = HashNode.of(session.registries.statusEffect.getOrNull(1)!!.identifier.toString())

        assertEquals(form(effect(1, 0, 0)), node("custom_effects" to HashNode.ListNode(listOf(node("id" to name, "show_icon" to true)))))
        val hidden = linkedMapOf("amplifier" to 2, "duration" to 5, "ambient" to true, "show_particles" to false, "show_icon" to false, "hidden_effect" to null)
        val effect = linkedMapOf("type_id" to 1, "details" to linkedMapOf("amplifier" to 0, "duration" to 0, "ambient" to false, "show_particles" to false, "show_icon" to false, "hidden_effect" to hidden))
        assertEquals(form(effect), node("custom_effects" to HashNode.ListNode(listOf(node(
            "id" to name, "show_particles" to false, "show_icon" to false,
            "hidden_effect" to node("amplifier" to HashNode.ByteNode(2), "duration" to 5, "ambient" to true, "show_particles" to false, "show_icon" to false),
        )))))
    }

    @Test
    fun `enchantments validate registry ids`() {
        val codec = ItemComponentCodecs["minecraft:enchantments"]
        assertThrows(IllegalArgumentException::class.java) { codec.read(PlayInByteBuffer(bytes("01 8F 4E 01"), session)) }
    }

    @Test
    fun `air with a count reads its patch and is empty`() {
        val input = PlayInByteBuffer(bytes("01 00 01 00 03 05 07"), session)
        assertNull(SlotCodec.read(input))
        assertEquals(input.readByte().toInt(), 7)
    }

    private fun form(name: String, value: Any?, session: PlaySession = this.session) = ComponentDataForm.of(ResourceLocation.of(name), value, session.registries)
    private fun node(vararg entries: Pair<String, Any>) = HashNode.MapNode(entries.map { (key, value) -> HashNode.StringNode(key) to (value as? HashNode ?: HashNode.of(value)) })

    @Test
    fun `registry variants hash as their synchronized entry`() {
        val session = newSession()
        session.registries.putSynced(minecraft("wolf_sound_variant"), listOf(minecraft("classic") to null, minecraft("big") to null))
        session.registries.putSynced(minecraft("decorated_pot_pattern"), listOf(minecraft("angler") to null))
        assertEquals(form("minecraft:wolf/sound_variant", 1, session), HashNode.StringNode("minecraft:big"))
        assertEquals(form("minecraft:provides_pottery_pattern", 0, session), HashNode.StringNode("minecraft:angler"))
        assertThrows(IllegalArgumentException::class.java) { ItemComponentCodecs["minecraft:wolf/sound_variant"].read(PlayInByteBuffer(bytes("02"), session)) }
    }

    @Test
    fun `filterable values are maps`() {
        val book = linkedMapOf("title" to linkedMapOf("raw" to "T", "filtered" to null), "author" to "A", "generation" to 0, "pages" to listOf(linkedMapOf("raw" to "p", "filtered" to null)), "resolved" to false)
        assertEquals(form("minecraft:written_book_content", book), node("title" to node("raw" to "T"), "author" to "A", "pages" to HashNode.ListNode(listOf(node("raw" to "p")))))
        assertEquals(form("minecraft:writable_book_content", mapOf("pages" to listOf(linkedMapOf("raw" to "x", "filtered" to null)))), node("pages" to HashNode.ListNode(listOf(node("raw" to "x")))))
        assertThrows(IllegalArgumentException::class.java) { form("minecraft:writable_book_content", mapOf("pages" to listOf(linkedMapOf("raw" to "x".repeat(1025), "filtered" to null)))) }
    }

    @Test
    fun `lodestone position is signed`() {
        val position = ((-2L and 0x3FFFFFF) shl 38) or ((-3L and 0x3FFFFFF) shl 12) or (-4L and 0xFFF)
        val value = linkedMapOf("has_global_position" to true, "dimension" to "minecraft:overworld", "position" to position, "tracked" to true)
        assertEquals(ItemComponentHash.hashNode(form("minecraft:lodestone_tracker", value)!!), ItemComponentHash.hashNode(node("target" to node("dimension" to "minecraft:overworld", "pos" to HashNode.IntListNode(intArrayOf(-2, -4, -3))))))
    }

    @Test
    fun `canonical data forms`() {
        assertEquals(form("minecraft:container_loot", mapOf("loot_table" to "a:b")), node("loot_table" to "a:b"))
        assertEquals(form("minecraft:attack_animation", linkedMapOf("type" to 2, "duration" to 6)), node("type" to "stab"))
        assertEquals(form("minecraft:interact_animation", linkedMapOf("type" to 1, "duration" to 6)), node())
        assertEquals(form("minecraft:villager_food", 3), node("nutrition" to 3))
        val equippable = linkedMapOf("slot" to 0, "equip_sound" to null, "asset_id" to null, "camera_overlay" to null, "allowed_entities" to null, "dispensable" to true, "swappable" to true, "damage_on_hurt" to true, "equip_on_interact" to false, "can_be_sheared" to false, "shearing_sound" to null)
        assertEquals(form("minecraft:equippable", equippable), node("slot" to "mainhand"))
        val apply = linkedMapOf("type" to 0, "effects" to emptyList<Any>(), "probability" to 1.0f)
        assertEquals(form("minecraft:death_protection", mapOf("death_effects" to listOf(apply))), node("death_effects" to HashNode.ListNode(listOf(node("type" to "minecraft:apply_effects", "effects" to HashNode.ListNode(emptyList()))))))
        assertEquals(form("minecraft:death_protection", mapOf("death_effects" to listOf(mapOf("type" to 2)))), node("death_effects" to HashNode.ListNode(listOf(node("type" to "minecraft:clear_all_effects")))))
        val blocks = linkedMapOf(
            "block_delay_seconds" to 0.0f, "disable_cooldown_scale" to 1.0f,
            "damage_reductions" to listOf(linkedMapOf("horizontal_blocking_angle" to 90.0f, "type" to null, "base" to 0.0f, "factor" to 1.0f)),
            "item_damage_threshold" to 1.0f, "item_damage_base" to 0.0f, "item_damage_factor" to 1.0f, "bypassed_by" to null, "block_sound" to null, "disabled_sound" to null,
        )
        assertEquals(form("minecraft:blocks_attacks", blocks), node())
        assertEquals(form("minecraft:blocks_attacks", blocks + ("damage_reductions" to emptyList<Any>())), node("damage_reductions" to HashNode.ListNode(emptyList())))
        val kinetic = linkedMapOf("contact_cooldown_ticks" to 10, "delay_ticks" to 0, "dismount_conditions" to null, "knockback_conditions" to null, "damage_conditions" to null, "forward_movement" to -0.0f, "damage_multiplier" to 1.0f, "sound" to null, "hit_sound" to null)
        assertEquals(form("minecraft:kinetic_weapon", kinetic), node("forward_movement" to -0.0f))
        val predicate = linkedMapOf("blocks" to null, "state" to null, "nbt" to mapOf("a" to 1.toByte()), "components" to emptyList<Any>(), "predicates" to emptyList<Any>())
        assertEquals(form("minecraft:can_break", listOf(predicate)), node("nbt" to "{a:1b}"))
    }

    @Test
    fun `data form ranges`() {
        assertFails { form("minecraft:food", linkedMapOf("nutrition" to -1, "saturation" to 0.0f, "can_always_eat" to false)) }
        assertFails { form("minecraft:use_cooldown", linkedMapOf("seconds" to 0.0f, "cooldown_group" to null)) }
        assertFails { form("minecraft:villager_food", 0) }
        assertFails { form("minecraft:mob_visibility", linkedMapOf("targeting_entity_types" to Codecs.IdSet("minecraft:a", null), "visibility" to 10.5f)) }
        assertFails { form("minecraft:attack_range", linkedMapOf("min_reach" to 0.0f, "max_reach" to 65.0f, "min_creative_reach" to 0.0f, "max_creative_reach" to 5.0f, "hitbox_margin" to 0.3f, "mob_factor" to 1.0f)) }
        assertFails { form("minecraft:attack_animation", linkedMapOf("type" to 1, "duration" to -1)) }
        assertFails { form("minecraft:weapon", linkedMapOf("item_damage_per_attack" to -1, "disable_blocking_for_seconds" to 0.0f)) }
        val profile = linkedMapOf("complete" to false, "name" to null, "uuid" to null, "properties" to listOf(mapOf("name" to "x".repeat(65), "value" to "v", "signature" to null)))
        assertFails { form("minecraft:profile", profile) }
        val book = linkedMapOf<String, Any?>("title" to linkedMapOf("raw" to "T", "filtered" to null), "author" to "A", "generation" to 0, "pages" to emptyList<Any>(), "resolved" to false)
        assertFails { form("minecraft:written_book_content", book + ("generation" to 4)) }
        assertFails { form("minecraft:written_book_content", book + ("title" to linkedMapOf("raw" to "T".repeat(33), "filtered" to null))) }
        assertEquals(
            HashNode.StringNode("A".repeat(32768)),
            entry(form("minecraft:written_book_content", book + ("author" to "A".repeat(32768))), "author"),
        )
        val explosion = linkedMapOf<String, Any?>("shape" to 0, "colors" to emptyList<Int>(), "fade_colors" to emptyList<Int>(), "has_trail" to false, "has_twinkle" to false)
        assertFails { form("minecraft:fireworks", linkedMapOf("flight_duration" to 0, "explosions" to List(257) { explosion })) }
        val sign = linkedMapOf<String, Any?>("messages" to listOf("a", "b", "c", "d"), "filtered_messages" to null, "color" to 0, "has_glowing_text" to false)
        assertFails { form("minecraft:sign_text_front", sign + ("messages" to listOf("a"))) }
        assertFails { form("minecraft:sign_text_front", sign + ("filtered_messages" to listOf("a"))) }
    }

    @Test
    fun `attribute modifiers omit the default display`() {
        val base = linkedMapOf<String, Any?>("attribute" to 0, "id" to "a:b", "amount" to 1.0, "operation" to 0, "slot" to 0, "display_type" to 0, "display_value" to null)
        val node = (form("minecraft:attribute_modifiers", listOf(base)) as HashNode.ListNode).elements.single()
        assertNull(entry(node, "slot"))
        assertNull(entry(node, "display"))
        val hidden = (form("minecraft:attribute_modifiers", listOf(base + ("display_type" to 1))) as HashNode.ListNode).elements.single()
        assertEquals(HashNode.StringNode("hidden"), entry(entry(hidden, "display"), "type"))
    }

    @Test
    fun `painting variant title and author are trusted without the nbt quota`() {
        val large = List(53) { "a".repeat(20000) }
        val out = OutByteBuffer().apply {
            writeVarInt(0)
            writeVarInt(1)
            writeVarInt(1)
            writeString("a:b")
            writeBoolean(true)
            writeNBTTag(large, true)
            writeBoolean(true)
            writeNBTTag(large, true)
        }
        val variant = ItemComponentCodecs["minecraft:painting/variant"].read(InByteBuffer(out.toArray())) as Codecs.IdOr<*>
        val form = variant.value as Map<*, *>
        assertTrue(form["title"] is Map<*, *>)
        assertTrue(form["author"] is Map<*, *>)
    }

    private fun added(type: String, value: Any, registries: Registries? = session.registries) =
        ComponentDataFormReader.patch(mapOf(type to value), registries).added[ResourceLocation.of(type)]

    private fun entry(node: HashNode?, key: String) = (node as HashNode.MapNode).entries.firstOrNull { (it.first as HashNode.StringNode).value == key }?.second

    private fun strings(node: HashNode?) = (node as HashNode.MapNode).entries.associate { (key, value) -> (key as HashNode.StringNode).value to (value as HashNode.StringNode).value }

    private fun hashedProperties(profile: Any?) = (entry(form("minecraft:profile", profile), "properties") as HashNode.ListNode).elements.map { strings(it).let { property -> property["name"] to property["value"] } }

    private val registrySession by lazy {
        newSession().also {
            it.registries.putSynced(minecraft("enchantment"), listOf(minecraft("unbreaking") to null, minecraft("sharpness") to null))
            it.registries.putSynced(minecraft("block_transformer"), listOf(minecraft("shovel") to null, minecraft("axe") to null))
        }
    }

    @Test
    fun `data form colors and enchantable`() {
        assertEquals(added("minecraft:dyed_color", listOf(0.5f, 0.25f, 1.0f)), 0xFF7F3FFF.toInt())
        val custom = added("minecraft:custom_model_data", mapOf("colors" to listOf(listOf(0.0f, 1.0f, 0.5f))))
        assertEquals(form("minecraft:custom_model_data", custom), node("colors" to HashNode.ListNode(listOf(HashNode.IntNode(0xFF00FF7F.toInt())))))
        assertThrows(IllegalArgumentException::class.java) { added("minecraft:custom_model_data", mapOf("colors" to listOf(listOf(0.0f, 1.0f, 0.5f, 1.0f)))) }
        assertEquals(added("minecraft:enchantable", mapOf("value" to 4)), 4)
        assertEquals(form("minecraft:enchantable", 4), node("value" to 4))
        assertThrows(IllegalArgumentException::class.java) { added("minecraft:enchantable", 4) }
    }

    @Test
    fun `data form profile properties are regrouped`() {
        val byMap = added("minecraft:profile", mapOf("name" to "Steve", "properties" to linkedMapOf("b" to listOf("1"), "a" to listOf("2"))))
        assertEquals(hashedProperties(byMap), listOf("a" to "2", "b" to "1"))
        val list = listOf(mapOf("name" to "a", "value" to "1"), mapOf("name" to "b", "value" to "2"), mapOf("name" to "a", "value" to "3"))
        assertEquals(hashedProperties(added("minecraft:profile", mapOf("properties" to list))), listOf("a" to "1", "a" to "3", "b" to "2"))
        val mapForm = linkedMapOf("complete" to false, "name" to null, "uuid" to null, "properties" to linkedMapOf("b" to listOf("1"), "a" to listOf("2")))
        assertEquals(hashedProperties(mapForm), listOf("a" to "2", "b" to "1"))
    }

    @Test
    fun `data form profile property limits`() {
        // The property-map form checks only its name count on read; the produced properties fail on re-encode and hash.
        for (properties in listOf(mapOf("x".repeat(65) to listOf("v")), mapOf("a" to listOf("v".repeat(32768))), mapOf("a" to (1..17).map(Int::toString)))) {
            val profile = added("minecraft:profile", mapOf("properties" to properties))
            assertFails { form("minecraft:profile", profile) }
            assertFails { ItemComponentCodecs.RESOLVABLE_PROFILE.write(OutByteBuffer(), profile as Map<String, Any?>) }
        }
        val empty = added("minecraft:profile", mapOf("properties" to mapOf("x".repeat(65) to emptyList<String>())))
        assertEquals(form("minecraft:profile", empty), HashNode.MapNode(emptyList()))
        assertThrows(IllegalArgumentException::class.java) { added("minecraft:profile", mapOf("properties" to (1..17).associate { "n$it" to listOf("v") })) }
        assertThrows(IllegalArgumentException::class.java) { added("minecraft:profile", mapOf("properties" to listOf(mapOf("name" to "x".repeat(65), "value" to "v")))) }
        assertThrows(IllegalArgumentException::class.java) { added("minecraft:profile", mapOf("name" to "a b")) }
    }

    @Test
    fun `data form profile skin identifiers`() {
        val skin = added("minecraft:profile", mapOf("name" to "Steve", "texture" to "a:b", "cape" to "stone", "elytra" to "minecraft:e_wing")) as Map<*, *>
        assertEquals(listOf(skin["body"], skin["cape"], skin["elytra"]), listOf("a:b", "minecraft:stone", "minecraft:e_wing"))
        val hashed = strings(form("minecraft:profile", skin))
        assertEquals(listOf(hashed["texture"], hashed["cape"], hashed["elytra"]), listOf("a:b", "minecraft:stone", "minecraft:e_wing"))
        assertThrows(IllegalArgumentException::class.java) { added("minecraft:profile", mapOf("texture" to "bad id")) }
        assertFails { form("minecraft:profile", skin + ("body" to "bad id")) }
    }

    @Test
    fun `data form nbt components and item predicates`() {
        val lock = added("minecraft:lock", mapOf("components" to mapOf("minecraft:debug_stick_state" to mapOf("oak_log" to "axis"))))
        assertEquals((entry(form("minecraft:lock", lock), "components") as HashNode.MapNode).entries.first().second, node("minecraft:oak_log" to "axis"))
        val badLock = mapOf("components" to mapOf("minecraft:debug_stick_state" to mapOf("minecraft:oak_log" to "bogus")))
        assertThrows(IllegalArgumentException::class.java) { added("minecraft:lock", badLock) }
        assertFails { form("minecraft:lock", badLock) }
        val decoration = mapOf("type" to "minecraft:x", "x" to 3.0, "z" to 0.0, "rotation" to 0.0f)
        assertEquals(form("minecraft:map_decorations", mapOf("k" to decoration)), node("k" to HashNode.of(decoration)))
        assertEquals(form("minecraft:recipes", listOf("minecraft:a")), HashNode.of(listOf("minecraft:a")))
        assertEquals(form("minecraft:dispense_behavior", "minecraft:armor_stand"), HashNode.StringNode("minecraft:armor_stand"))
        val predicate = mapOf("items" to "minecraft:stone", "count" to mapOf("min" to 2, "max" to 5), "components" to emptyMap<String, Any>(), "predicates" to emptyMap<String, Any>())
        assertEquals(form("minecraft:lock", predicate), node("items" to "minecraft:stone", "count" to node("min" to 2, "max" to 5)))

        fun damage(min: Int, max: Int) = listOf(linkedMapOf<String, Any?>(
            "blocks" to null, "state" to null, "nbt" to null, "components" to emptyList<Any>(),
            "predicates" to listOf(linkedMapOf("direct" to true, "type" to 0, "value" to mapOf("damage" to mapOf("min" to min, "max" to max)))),
        ))
        assertEquals(form("minecraft:can_break", damage(3, 3)), node("predicates" to node("minecraft:damage" to node("damage" to 3))))
        assertFails { form("minecraft:can_break", damage(5, 2)) }
    }

    @Test
    fun `repeated presence predicates are kept`() {
        val empty = emptyMap<String, Any>()
        val lock = added("minecraft:lock", mapOf("components" to mapOf("minecraft:creative_slot_lock" to empty), "predicates" to linkedMapOf("minecraft:custom_name" to empty, "custom_name" to empty)))
        assertEquals(entry(form("minecraft:lock", lock), "components"), HashNode.MapNode(emptyList()))
        val predicates = entry(form("minecraft:lock", lock), "predicates") as HashNode.MapNode
        assertEquals(predicates.entries.map { (it.first as HashNode.StringNode).value }, listOf("minecraft:custom_name", "minecraft:custom_name"))
        assertEquals(DataFormCodec.patch(mapOf("minecraft:lock" to lock)), mapOf("minecraft:lock" to lock))
        assertEquals(DataFormCodec.patch(mapOf("minecraft:creative_slot_lock" to empty)), empty)
    }

    @Test
    fun `repeated presence predicates re-encode as one compound key`() {
        val empty = emptyMap<String, Any>()
        fun lock(vararg keys: String) = added("minecraft:lock", mapOf("components" to mapOf("minecraft:can_break" to mapOf("predicates" to keys.associateWith { empty }))))
        val repeated = lock("minecraft:custom_name", "custom_name")
        val single = lock("minecraft:custom_name")
        val canBreak = ((repeated as Map<*, *>)["components"] as Map<*, *>)["minecraft:can_break"] as Map<*, *>
        assertEquals((canBreak["predicates"] as Map<*, *>).entries.map { it.key }, listOf("minecraft:custom_name", "minecraft:custom_name"))
        assertNotEquals(ItemComponentHash.hash(repeated), ItemComponentHash.hash(single))

        val codec = ItemComponentCodecs["minecraft:lock"]
        val out = OutByteBuffer()
        codec.write(out, repeated)
        val read = codec.read(org.libreblock.protocol.protocol.buffers.InByteBuffer(out.toArray()))
        assertEquals(read, single)
        val again = OutByteBuffer()
        codec.write(again, read)
        assertEquals(again.toArray(), out.toArray())
    }

    @Test
    fun `debug stick state follows session block properties`() {
        val session = newSession()
        session.registries.block.add(null, TestBlocks.TestBlock(minecraft("oak_log")))
        assertThrows(IllegalArgumentException::class.java) { added("minecraft:debug_stick_state", mapOf("minecraft:oak_log" to "axis"), session.registries) }
        assertTrue(ItemComponentCodecs.blockHasProperty(null, "minecraft:oak_log", "axis"))
    }

    @Test
    fun `reader without registries keeps unresolved names`() {
        assertEquals(added("minecraft:enchantments", mapOf("sharpness" to 2), null), mapOf("minecraft:sharpness" to 2))
        assertEquals(added("minecraft:block_transformer", "minecraft:axe", null), "minecraft:axe")
        assertEquals(DataFormCodec.patch(mapOf("minecraft:enchantments" to mapOf("sharpness" to 2))), mapOf("minecraft:enchantments" to mapOf("minecraft:sharpness" to 2)))
        assertEquals(added("minecraft:enchantments", mapOf("minecraft:sharpness" to 2), registrySession.registries), mapOf(1 to 2))
    }

    @Test
    fun `text and dialog data forms keep names through session registries`() {
        val components = mapOf("minecraft:enchantments" to mapOf("minecraft:sharpness" to 2), "minecraft:block_transformer" to "minecraft:axe")
        val hover = mapOf("text" to "x", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone", "components" to components))
        assertEquals(TextDataForm.of(hover, registrySession.registries), hover)
        val dialog = mapOf("type" to "notice", "title" to "T", "body" to mapOf("type" to "item", "item" to mapOf("id" to "minecraft:stone", "components" to components)))
        val body = mapOf("type" to "minecraft:item", "item" to mapOf("id" to "minecraft:stone", "components" to components))
        val expected = mapOf("type" to "minecraft:notice", "title" to "T", "body" to listOf(body))
        assertEquals(DataFormCodec.dialogDataForm(dialog, registrySession.registries), expected)
        val click = mapOf("text" to "x", "click_event" to mapOf("action" to "show_dialog", "dialog" to dialog))
        assertEquals(TextDataForm.of(click, registrySession.registries), mapOf("text" to "x", "click_event" to mapOf("action" to "show_dialog", "dialog" to expected)))
    }

    private fun effect(type: Int, amplifier: Int, duration: Int) = linkedMapOf(
        "type_id" to type,
        "details" to linkedMapOf(
            "amplifier" to amplifier,
            "duration" to duration,
            "ambient" to false,
            "show_particles" to true,
            "show_icon" to true,
            "hidden_effect" to null,
        ),
    )

    private fun assertFails(block: () -> Unit) {
        try {
            block()
            throw AssertionError("Expected hash failure")
        } catch (_: IllegalArgumentException) {
        }
    }

    private fun hex(value: ByteArray) = value.joinToString(" ") { "%02X".format(it) }
}
