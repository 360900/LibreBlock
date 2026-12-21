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

package org.libreblock.data.builtin

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.entities.damage.DamageType
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.packets.s2c.common.TagsS2CP
import org.libreblock.protocol.packets.s2c.play.block.BlockActionS2CP
import org.libreblock.protocol.packets.s2c.play.block.BlockDataS2CP
import org.libreblock.protocol.packets.s2c.play.block.chunk.BlockEntityReader
import org.libreblock.protocol.packets.s2c.play.entity.spawn.EntityObjectSpawnS2CP
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readHolder
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readValue
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.codec.ItemComponentCodecs
import org.libreblock.protocol.protocol.buffers.play.DebugSubscriptionData
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.readDebugSubscriptionEvent
import org.libreblock.protocol.protocol.buffers.play.readDebugSubscriptionUpdate
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.TagManager
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** Spec `data/builtin-registries`: the loaded 26.4 registries and the lookup forms of their ids in packets. */
@Test(groups = ["registries"])
class BuiltinRegistryLookupsTest {
    private val registries get() = CreativeTestUtil.vanilla
    private val session: PlaySession by lazy { SessionTestUtil.createSession().also { it.registries.parent = registries } }

    private fun buffer(session: PlaySession = this.session, write: OutByteBuffer.() -> Unit) = PlayInByteBuffer(OutByteBuffer().apply(write).toArray(), session)

    private fun fails(block: () -> Unit) = assertThrows(Throwable::class.java) { block() }

    private fun identifier(entry: Any?) = when (entry) {
        is ResourceLocation -> entry
        is Identified -> entry.identifier
        else -> null
    }

    fun `registries follow the tables`() {
        val loaded: Map<String, AbstractRegistry<*>> = mapOf(
            "particle_type" to registries.particleType, "mob_effect" to registries.statusEffect, "fluid" to registries.fluid,
            "villager_profession" to registries.villagerProfession, "villager_type" to registries.villagerType, "position_source_type" to registries.vibrationSource,
            "attribute" to registries.attribute, "recipe_display" to registries.recipeDisplay, "slot_display" to registries.slotDisplay, "menu" to registries.containerType,
            "command_argument_type" to registries.argumentType, "data_component_type" to registries.dataComponentType, "potion" to registries.potion,
            "game_event" to registries.vibrationEvent, "point_of_interest_type" to registries.pointOfInterestType, "block_entity_type" to registries.blockEntityType,
        )
        for ((name, registry) in loaded) {
            val table = BuiltinRegistries[name]
            for ((id, entry) in table.entries.withIndex()) assertEquals(identifier(registry.getOrNull(id)), entry, "$name $id")
            assertFalse(registry.contains(table.size), name)
            assertFalse(registry.contains(-1), name)
        }
    }

    fun `cited registries have every id`() {
        assertTrue((0 until 1311).all(registries.block::contains))
        assertFalse(registries.block.contains(1311))
        assertTrue((0 until 163).all(registries.entityType::contains))
        assertFalse(registries.entityType.contains(163))
        val items = (0..Int.MAX_VALUE).first { !registries.item.contains(it) }
        assertTrue(items > 1000 && items >= registries.item.size, "$items items")
        assertTrue((items..items + 4096).none(registries.item::contains))
        assertTrue(registries.item.contains(0)) // air is an entry that reads as no item
        assertNull(registries.item.getOrNull(0))
    }

    fun `direct value lookup in block`() {
        val blocks = registries.block
        val air = blocks[BuiltinRegistries["block"].default!!]!!
        assertEquals(air.identifier, minecraft("air"))
        assertEquals(blocks.getId(air), 0)
        fun read(id: Int) = buffer { writeVarInt(id) }.readRegistryItem(blocks, air).identifier
        assertEquals(read(0), minecraft("air"))
        assertEquals(read(1310), minecraft("firefly_bush"))
        assertEquals(read(1311), minecraft("air"))
        assertEquals(read(-1), minecraft("air"))

        fun event(id: Int) = BlockActionS2CP(buffer { writeLong(0L); writeByte(1); writeByte(0); writeVarInt(id) }).block.identifier
        assertEquals(event(1310), minecraft("firefly_bush"))
        assertEquals(event(1311), minecraft("air"))
        assertEquals(event(-1), minecraft("air"))
        fails { buffer { writeVarInt(1311) }.readRegistryItem(blocks) } // holders have no default
    }

    fun `block registry default participates in direct value lookup only`() {
        val blocks = registries.block
        val air = blocks.default!!
        fun value(id: Int) = buffer { writeVarInt(id) }.readValue(blocks)
        assertEquals(value(0), air)
        assertEquals(value(1310).identifier, minecraft("firefly_bush"))
        assertEquals(value(1311), air)
        assertEquals(value(-1), air)
        fails { buffer { writeVarInt(1311) }.readHolder(blocks) }
        fails { buffer { writeVarInt(-1) }.readHolder(blocks) }
        assertEquals(buffer { writeVarInt(1311) }.readValue(blocks, blocks[minecraft("stone")]!!).identifier, minecraft("stone"))
    }

    fun `add entity falls back to the default type`() {
        val types = registries.entityType
        val pig = types[BuiltinRegistries["entity_type"].default!!]!!
        assertEquals(pig.identifier, minecraft("pig"))
        assertFalse(types.contains(163))
        fun spawn(type: Int): EntityType {
            EntityObjectSpawnS2CP(buffer {
                writeVarInt(7); writeUUID(UUID(1L, 2L)); writeVarInt(type)
                repeat(3) { writeDouble(0.0) }
                writeByte(0)
                repeat(3) { writeByte(0) }
                writeVarInt(0)
            }).handle(session)
            return session.world.entities[7]!!.type
        }
        assertEquals(spawn(types.getId(pig)), pig)
        assertTrue(types.contains(162))
        assertEquals(spawn(163), pig)
        assertEquals(spawn(-1), pig)
    }

    fun `block entity types out of range fail`() {
        fun data(type: Int) = BlockDataS2CP(buffer { writeLong(0L); writeVarInt(type); writeByte(0) }).type.identifier
        assertEquals(data(0), minecraft("furnace"))
        assertEquals(data(48), minecraft("potent_sulfur"))
        fails { data(49) }
        fails { data(-1) }

        fun chunk(type: Int) = BlockEntityReader.read(buffer { writeVarInt(1); writeByte(0); writeShort(64); writeVarInt(type); writeByte(0) }).single().type.identifier
        assertEquals(chunk(1), minecraft("chest"))
        fails { chunk(49) }
    }

    fun `tag id lists`() {
        val tags = TagsS2CP(buffer {
            fun registry(name: String, tag: String, vararg ids: Int) {
                writeString("minecraft:$name"); writeVarInt(1); writeString("minecraft:$tag"); writeVarInt(ids.size); ids.forEach { writeVarInt(it) }
            }
            writeVarInt(5)
            registry("fluid", "water", -1, 1, 3, 2, 1)
            registry("potion", "douses_fire", 0, 48, 47)
            registry("game_event", "vibrations", 60, 61, 42)
            registry("point_of_interest_type", "bee_home", 15, 21, 16)
            registry("painting_variant", "placeable", 5, 99)
        }).tags
        fun ids(registry: String, tag: String) = tags.ids[minecraft(registry)]!![minecraft(tag)]!!.toList()

        assertEquals(ids("fluid", "water"), listOf(1, 2, 1))
        assertEquals(ids("fluid", "water").map { registries.fluid[it].identifier }, listOf(minecraft("water"), minecraft("lava"), minecraft("water")))
        assertEquals(tags[MinecraftTagTypes.FLUID]!![minecraft("water")]!!.map { it.identifier }.toSet(), setOf(minecraft("water"), minecraft("lava")))
        assertEquals(ids("potion", "douses_fire").map { registries.potion[it] }, listOf(minecraft("water"), minecraft("long_freezing")))
        assertEquals(ids("game_event", "vibrations").map { registries.vibrationEvent[it] }, listOf(minecraft("resonate_15"), minecraft("step")))
        assertEquals(ids("point_of_interest_type", "bee_home").map { registries.pointOfInterestType[it] }, listOf(minecraft("beehive"), minecraft("bee_nest")))
        assertEquals(ids("painting_variant", "placeable"), emptyList<Int>()) // synchronized registry is empty here, so both ids are dropped
        assertTrue(tags.bound(minecraft("painting_variant"), minecraft("placeable")))
        assertTrue(tags.bound(minecraft("potion"), minecraft("douses_fire")))
        assertFalse(tags.bound(minecraft("potion"), minecraft("vibrations")))
    }

    fun `holder sets in item components`() {
        val effects = minecraft("mob_effect")
        val session = SessionTestUtil.createSession().also { it.registries.parent = registries }
        session.tags = TagManager(ids = mapOf(effects to mapOf(minecraft("bound") to intArrayOf(0))))
        fun remove(write: OutByteBuffer.() -> Unit) = ItemComponentCodecs.CONSUME_EFFECT.read(buffer(session) { writeVarInt(1); write() })["effects"] as Codecs.IdSet

        assertEquals(remove { writeVarInt(3); writeVarInt(0); writeVarInt(40) }.ids!!.toList(), listOf(0, 40))
        assertEquals(remove { writeVarInt(1) }.ids!!.size, 0)
        fails { remove { writeVarInt(2); writeVarInt(41) } }
        fails { remove { writeVarInt(-1) } }
        fails { remove { writeVarInt(Int.MIN_VALUE) } }
        assertEquals(remove { writeVarInt(0); writeString("minecraft:bound") }.tag, "minecraft:bound")
        fails { remove { writeVarInt(0); writeString("minecraft:unbound") } }

        fun visibility(vararg ids: Int) = ItemComponentCodecs["minecraft:mob_visibility"].read(buffer(session) { writeVarInt(ids.size + 1); ids.forEach { writeVarInt(it) }; writeFloat(1.0f) })
        visibility(0, 162)
        fails { visibility(163) }

        fun repairable(id: Int) = ItemComponentCodecs["minecraft:repairable"].read(buffer(session) { writeVarInt(2); writeVarInt(id) })
        repairable(1)
        fails { repairable(registries.item.size) }
    }

    fun `holder sets of synchronized registries in item components`() {
        val session = SessionTestUtil.createSession()
        session.registries.damageType.parent = null
        session.registries.bannerPattern.parent = null
        session.registries.damageType.add(0, DamageType(minecraft("in_fire"), 0.1, "inFire", "never"))
        session.registries.damageType.add(1, DamageType(minecraft("lava"), 0.1, "lava", "never"))
        session.registries.bannerPattern.addItem(minecraft("base"), 0)
        session.tags = TagManager(ids = mapOf(minecraft("damage_type") to mapOf(minecraft("is_fire") to intArrayOf(0))))
        fun read(component: String, write: OutByteBuffer.() -> Unit) = ItemComponentCodecs[component].read(buffer(session, write))
        fun resistant(write: OutByteBuffer.() -> Unit) = read("minecraft:damage_resistant", write)

        resistant { writeVarInt(3); writeVarInt(0); writeVarInt(1) }
        fails { resistant { writeVarInt(2); writeVarInt(2) } }
        fails { resistant { writeVarInt(2); writeVarInt(-1) } }
        resistant { writeVarInt(0); writeString("minecraft:is_fire") }
        fails { resistant { writeVarInt(0); writeString("minecraft:is_drowning") } }

        assertEquals(read("minecraft:damage_type") { writeVarInt(1) }, 1)
        fails { read("minecraft:damage_type") { writeVarInt(2) } }
        fails { read("minecraft:damage_type") { writeVarInt(-1) } }

        read("minecraft:provides_banner_patterns") { writeVarInt(2); writeVarInt(0) }
        fails { read("minecraft:provides_banner_patterns") { writeVarInt(2); writeVarInt(1) } }

        fun blocksAttacks(reduction: Int, bypass: Int) = read("minecraft:blocks_attacks") {
            writeFloat(0.0f); writeFloat(1.0f)
            writeVarInt(1); writeFloat(90.0f); writeBoolean(true); writeVarInt(2); writeVarInt(reduction); writeFloat(0.0f); writeFloat(1.0f)
            writeFloat(1.0f); writeFloat(0.0f); writeFloat(1.0f)
            writeBoolean(true); writeVarInt(2); writeVarInt(bypass)
            writeBoolean(false); writeBoolean(false)
        }
        blocksAttacks(1, 0)
        fails { blocksAttacks(2, 0) }
        fails { blocksAttacks(0, 2) }
    }

    @Suppress("UNCHECKED_CAST")
    fun `entity data falls back to the default type`() {
        val pig = registries.entityType.getId(registries.entityType[minecraft("pig")]!!)
        fun type(id: Int) = (ItemComponentCodecs["minecraft:entity_data"].read(buffer { writeVarInt(id); writeByte(10); writeByte(0) }) as Map<String, Any?>)["entity_type"]
        assertEquals(type(5), 5)
        assertEquals(type(163), pig)
        assertEquals(type(-1), pig)
    }

    fun `debug subscription ids`() {
        fun hive(type: Int) = (buffer { writeVarInt(7); writeBoolean(true); writeVarInt(type); writeVarInt(1); writeVarInt(2); writeBoolean(false) }.readDebugSubscriptionUpdate().data as DebugSubscriptionData.BeeHive).type
        assertEquals(hive(1310), 1310)
        assertEquals(hive(1311), 0)
        assertEquals(hive(-1), 0)

        fun poi(type: Int) = (buffer { writeVarInt(8); writeBoolean(true); writeLong(0L); writeVarInt(type); writeVarInt(0) }.readDebugSubscriptionUpdate().data as DebugSubscriptionData.Poi).type
        assertEquals(poi(20), 20)
        fails { poi(21) }

        fun event(id: Int) = (buffer { writeVarInt(15); writeVarInt(id); repeat(3) { writeDouble(0.0) } }.readDebugSubscriptionEvent().data as DebugSubscriptionData.GameEvent).event
        assertEquals(event(60), 60)
        fails { event(61) } // holder lookup: no fallback to minecraft:step
        assertNull(BuiltinRegistries["game_event"][61])
    }
}
