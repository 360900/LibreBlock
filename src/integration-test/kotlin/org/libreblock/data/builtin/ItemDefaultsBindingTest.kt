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

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.Rarities
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemDefaults
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.entities.damage.DamageType
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.registries.synced.SyncedRegistries
import org.libreblock.input.interaction.InteractionComponents
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.packets.s2c.common.TagsS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.codec.ItemComponentCodecs
import org.libreblock.protocol.protocol.buffers.codec.SlotCodec
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Spec `data/item-defaults`: the loaded 26.4 item registry and its defaults bound against the registries, as patch normalization uses them. */
@Test(groups = ["registries"])
class ItemDefaultsBindingTest {
    private val session: PlaySession by lazy {
        SessionTestUtil.createSession().also { session ->
            session.registries.parent = CreativeTestUtil.vanilla
            for ((registry, entries) in SyncedRegistries.REQUIRED_ENTRIES) session.registries.putSynced(registry, entries.map { it to null })
            session.registries.damageType.parent = null
            SyncedRegistries.REQUIRED_ENTRIES[SyncedRegistries.DAMAGE_TYPE]!!.forEachIndexed { id, name -> session.registries.damageType.add(id, DamageType(name, 0.0, name.path, "never")) }
            for ((name, id) in ItemComponentCodecs.COMPONENT_IDS) session.registries.dataComponentType.addItem(ResourceLocation.of(name), id)
        }
    }
    private val registries get() = session.registries

    private fun item(name: String) = registries.item[minecraft(name)]!!

    private fun type(name: String) = registries.dataComponentType.getId(ResourceLocation.of(name))

    /** A slot of one [name] whose patch adds [added] and removes [removed], read back. */
    private fun slot(name: String, added: Map<String, Any?> = emptyMap(), removed: List<String> = emptyList()): ItemComponents {
        val out = PlayOutByteBuffer(session)
        out.writeVarInt(1)
        out.writeVarInt(registries.item.getId(item(name)))
        out.writeVarInt(added.size)
        out.writeVarInt(removed.size)
        for ((component, value) in added) {
            out.writeVarInt(type(component))
            ItemComponentCodecs[component].write(out, value)
        }
        for (component in removed) out.writeVarInt(type(component))
        return SlotCodec.read(PlayInByteBuffer(out.toArray(), session))!!.components
    }

    private fun fuel(time: String) = linkedMapOf("burn_time" to "minecraft:cooking/$time", "speed_multiplier" to "minecraft:cooking/speed_default")

    fun `a join binds the defaults of an item once`() {
        val previous = registries.itemDefaults
        try {
            ItemDefaults.bind(registries, session.tags)
            for (name in listOf("stone", "iron_sword", "ender_pearl")) {
                assertSame(ItemDefaults.table(minecraft(name), registries), ItemDefaults.of(item(name), registries), name)
            }
        } finally {
            registries.itemDefaults = previous
        }
    }

    fun `registry follows the table`() {
        assertEquals(registries.item.size, ItemDefaultsTable.ITEMS)
        for (entry in ItemDefaultsTable.items) {
            val item = registries.item[entry.identifier]!!
            assertEquals(registries.item.getId(item), entry.id, entry.identifier.toString())
            assertEquals(item.defaults, entry.components)
        }
        assertEquals(ItemData.maxStackSize(ItemStack(item("iron_sword"))), 1)
        assertEquals(ItemData.maxStackSize(ItemStack(item("ender_pearl"))), 16)
    }

    fun `every default binds`() {
        for (entry in ItemDefaultsTable.items) {
            val bound = ItemDefaults.build(registries.item[entry.identifier]!!, registries)
            assertEquals(bound.keys.map { it.toString() }, entry.components.keys.toList(), entry.identifier.toString())
        }
        val axe = ItemDefaults.build(item("iron_axe"), registries)
        assertEquals(axe[minecraft("block_transformer")], registries.synced[minecraft("block_transformer")]!!.indexOfFirst { it.first == minecraft("axe") })
        assertEquals(ItemDefaults.build(item("wooden_spear"), registries)[minecraft("damage_type")], registries.synced[minecraft("damage_type")]!!.indexOfFirst { it.first == minecraft("spear") })
        val wolf = ItemDefaults.build(item("wolf_armor"), registries)[minecraft("equippable")] as Map<*, *>
        assertEquals(wolf["allowed_entities"], Codecs.IdSet(null, intArrayOf(registries.entityType.getId(registries.entityType[minecraft("wolf")]!!))))
        assertEquals(wolf["slot"], 6)
    }

    fun `fuel references are kept by key`() {
        assertEquals(slot("oak_planks", mapOf("minecraft:cooking_fuel" to fuel("time_roots"))).added[minecraft("cooking_fuel")], fuel("time_roots"))
        assertEquals(slot("oak_planks", mapOf("minecraft:cooking_fuel" to fuel("time_wood_blocks"))), ItemComponents.EMPTY)
        assertEquals(registries.misc.getFuelTime(item("oak_planks")), 300)
        assertEquals(registries.misc.getFuelTime(item("lava_bucket")), 20000)
        assertEquals(registries.misc.getFuelTime(item("crimson_planks")), -1)
        assertTrue("minecraft:cooking_fuel" in registries.misc.getComponents(item("oak_planks")))
    }

    fun `defaults normalize patches`() {
        val weapon = linkedMapOf("item_damage_per_attack" to 2, "disable_blocking_for_seconds" to 5.0f)
        assertEquals(slot("iron_axe", mapOf("minecraft:weapon" to weapon)), ItemComponents.EMPTY)
        assertEquals(slot("iron_axe", mapOf("minecraft:weapon" to linkedMapOf("item_damage_per_attack" to 2, "disable_blocking_for_seconds" to -0.0f))).added.keys, setOf(minecraft("weapon")))
        assertEquals(slot("iron_pickaxe", mapOf("minecraft:weapon" to weapon)).added.keys, setOf(minecraft("weapon")))
        assertEquals(slot("iron_hoe", removed = listOf("minecraft:max_damage", "minecraft:food")).removed, setOf(minecraft("max_damage")))
        val rarity = mapOf("minecraft:rarity" to 3)
        assertEquals(slot("dragon_egg", rarity), ItemComponents.EMPTY)
        assertEquals(slot("stone", rarity).added.keys, setOf(minecraft("rarity")))
        val horse = ItemDefaults.of(item("netherite_horse_armor"), registries)
        assertEquals(slot("netherite_horse_armor", mapOf("minecraft:attribute_modifiers" to horse[minecraft("attribute_modifiers")], "minecraft:max_stack_size" to 1)), ItemComponents.EMPTY)
        val direct = mapOf("types" to Codecs.IdSet(null, intArrayOf(0)))
        assertEquals(slot("netherite_horse_armor", mapOf("minecraft:damage_resistant" to direct)).added.keys, setOf(minecraft("damage_resistant")))
    }

    fun `bound defaults hold the frozen tag set instances`() {
        val previous = registries.itemDefaults
        val first = Tag<RegistryItem>()
        val second = Tag<RegistryItem>()
        val firstTags = TagManager(mapOf(minecraft("damage_type") to TagList(mapOf(minecraft("is_explosion") to first))))
        val secondTags = TagManager(mapOf(minecraft("damage_type") to TagList(mapOf(minecraft("is_explosion") to second))))
        try {
            ItemDefaults.bind(registries, firstTags)
            val firstSet = ((ItemDefaults.of(item("nether_star"), registries)[minecraft("damage_resistant")] as Map<*, *>)["types"] as Codecs.IdSet)
            assertSame(firstSet.tagSet, first)
            assertEquals(Codecs.IdSet("minecraft:is_explosion", null, first), firstSet)
            assertNotEquals(Codecs.IdSet("minecraft:is_explosion", null, second), firstSet)
            assertNotEquals(Codecs.IdSet(null, intArrayOf(0)), firstSet)

            ItemDefaults.bind(registries, secondTags)
            val secondSet = ((ItemDefaults.of(item("nether_star"), registries)[minecraft("damage_resistant")] as Map<*, *>)["types"] as Codecs.IdSet)
            assertSame(secondSet.tagSet, second)
            assertNotEquals(firstSet, secondSet)
        } finally {
            registries.itemDefaults = previous
        }
    }

    fun `a play tag update rebinds the defaults`() {
        val previous = registries.itemDefaults
        val previousTags = session.tags
        val explosion = mapOf("minecraft:damage_resistant" to mapOf("types" to Codecs.IdSet("minecraft:is_explosion", null)))
        try {
            session.tags = TagManager(mapOf(minecraft("damage_type") to TagList(mapOf(minecraft("is_explosion") to Tag<RegistryItem>()))))
            ItemDefaults.bind(registries, session.tags)
            val stone = ItemDefaults.of(item("stone"), registries)
            val star = ItemDefaults.of(item("nether_star"), registries)
            assertEquals(slot("nether_star", explosion), ItemComponents.EMPTY)
            explosionTags().handle(session)
            assertSame(ItemDefaults.of(item("stone"), registries), stone)
            assertNotSame(ItemDefaults.of(item("nether_star"), registries), star)
            assertEquals(slot("nether_star", explosion), ItemComponents.EMPTY)
        } finally {
            session.tags = previousTags
            registries.itemDefaults = previous
        }
    }

    /** A play tag update that puts damage type 0 in `minecraft:is_explosion`. */
    private fun explosionTags(): TagsS2CP {
        val out = PlayOutByteBuffer(session).apply {
            writeVarInt(1)
            writeResourceLocation(minecraft("damage_type"))
            writeVarInt(1)
            writeResourceLocation(minecraft("is_explosion"))
            writeVarInt(1)
            writeVarInt(0)
        }
        return TagsS2CP(PlayInByteBuffer(out.toArray(), session))
    }

    fun `a slot read right after consecutive play tag updates uses the defaults of the last one`() {
        val previous = registries.itemDefaults
        val previousTags = session.tags
        val previousConnection = session.connection
        val explosion = mapOf("minecraft:damage_resistant" to mapOf("types" to Codecs.IdSet("minecraft:is_explosion", null)))
        val connection = NetworkConnection(ServerAddress("test"), false)
        try {
            session.tags = TagManager(mapOf(minecraft("damage_type") to TagList(mapOf(minecraft("is_explosion") to Tag<RegistryItem>()))))
            ItemDefaults.bind(registries, session.tags)
            session::connection.forceSet(connection)
            connection.state = ProtocolStates.PLAY
            val receiver = NettyClient(connection, session).receiver
            val types = DefaultPackets.S2C[ProtocolStates.PLAY]!!
            val release = CountDownLatch(1)
            val events = Collections.synchronizedList(ArrayList<String>())
            receiver.onReceive(types["level_chunk_with_light"]!!, object : PlayS2CPacket {
                override fun handle(session: PlaySession) {
                    release.await(10, TimeUnit.SECONDS)
                    events += "chunk"
                }

                override fun log(reducedLog: Boolean) = Unit
            })
            val updates = listOf(explosionTags(), explosionTags())
            val bound = mutableListOf<Pair<TagManager?, TagManager>>()
            var read: ItemComponents? = null
            var resistant: Codecs.IdSet? = null
            val network = thread {
                for (update in updates) {
                    receiver.onReceive(types["update_tags"]!!, update)
                    bound += registries.itemDefaults?.tags to session.tags
                }
                read = slot("nether_star", explosion)
                resistant = (ItemDefaults.of(item("nether_star"), registries)[minecraft("damage_resistant")] as Map<*, *>)["types"] as Codecs.IdSet
            }
            try {
                network.join(200)
                assertTrue(network.isAlive, "the tag update did not wait for the earlier chunk")
            } finally {
                release.countDown()
                network.join(10_000)
            }
            assertFalse(network.isAlive)
            assertEquals(events, listOf("chunk"))
            assertEquals(bound.size, 2)
            for ((defaults, tags) in bound) assertSame(defaults, tags)
            assertNotSame(bound[0].second, bound[1].second)
            assertSame(resistant!!.tagSet, session.tags[minecraft("damage_type")]!![minecraft("is_explosion")])
            assertEquals(read, ItemComponents.EMPTY)
        } finally {
            session::connection.forceSet(previousConnection)
            session.tags = previousTags
            registries.itemDefaults = previous
        }
    }

    fun `sign text canonicalizes equal filtered lines`() {
        val lines = listOf("a", "", "", "")
        val custom = object : Item(libreblock("sign_default_test")) {
            init {
                defaults = mapOf("minecraft:sign_text_front" to mapOf(
                    "messages" to lines,
                    "filtered_messages" to lines,
                    "color" to "white",
                    "has_glowing_text" to false,
                ))
            }
        }
        val sign = ItemDefaults.build(custom, null)[minecraft("sign_text_front")] as Map<*, *>
        assertNull(sign["filtered_messages"])
        val base = mapOf("messages" to lines, "filtered_messages" to null, "color" to 0, "has_glowing_text" to false)
        val equal = mapOf("messages" to lines, "filtered_messages" to lines, "color" to 0, "has_glowing_text" to false)
        val different = mapOf("messages" to lines, "filtered_messages" to listOf("b", "", "", ""), "color" to 0, "has_glowing_text" to false)
        assertTrue(ItemDefaults.equals(equal, base))
        assertTrue(ItemDefaults.equals(equal, base - "filtered_messages"))
        assertFalse(ItemDefaults.equals(different, base))
    }

    fun `map equality compares entries with non-string keys`() {
        assertTrue(ItemDefaults.equals(mapOf(1 to 2), mapOf(1 to 2)))
        assertFalse(ItemDefaults.equals(mapOf(1 to 2), mapOf(1 to 3)))
        assertFalse(ItemDefaults.equals(mapOf(1 to 2, 3 to 4), mapOf(1 to 2)))
    }

    fun `damage requires max stack size one`() {
        val invalid = object : Item(libreblock("invalid_damage_item")) {
            init {
                defaults = mapOf("minecraft:damage" to 1, "minecraft:max_stack_size" to 2)
            }
        }
        assertThrows(IllegalArgumentException::class.java) { ItemDefaults.build(invalid, null) }
        assertEquals(ItemDefaults.of(invalid, null)[minecraft("damage")], 1)
        assertThrows(IllegalArgumentException::class.java) {
            ItemDefaults.register(libreblock("invalid_damage_item"), mapOf(minecraft("damage") to 1, minecraft("max_stack_size") to 2))
        }
        assertNull(ItemDefaults.specific(libreblock("invalid_damage_item")))
        val valid = object : Item(libreblock("valid_damage_item")) {
            init {
                defaults = mapOf("minecraft:damage" to 0, "minecraft:max_stack_size" to 1)
            }
        }
        assertEquals(ItemDefaults.build(valid, null)[minecraft("damage")], 0)
        assertEquals(ItemDefaults.build(valid, null)[minecraft("max_stack_size")], 1)
    }

    fun `item-specific defaults are checked merged with the bound defaults of the item`() {
        val previous = registries.itemDefaults
        val hoe = item("stone_hoe")
        val andesite = item("andesite")
        try {
            ItemDefaults.register(hoe.identifier, mapOf(minecraft("max_stack_size") to 64))
            ItemDefaults.register(andesite.identifier, mapOf(minecraft("damage") to 0))
            assertThrows(IllegalArgumentException::class.java) { ItemDefaults.of(hoe, registries) }
            assertThrows(IllegalArgumentException::class.java) { ItemDefaults.of(andesite, registries) }
            assertThrows(IllegalArgumentException::class.java) { ItemDefaults.bind(registries, session.tags) }

            ItemDefaults.register(hoe.identifier, mapOf(minecraft("max_stack_size") to 1, minecraft("rarity") to 2))
            ItemDefaults.register(andesite.identifier, mapOf(minecraft("damage") to 0, minecraft("max_stack_size") to 1))
            ItemDefaults.bind(registries, session.tags)
            assertEquals(ItemDefaults.of(hoe, registries)[minecraft("rarity")], 2)
            assertEquals(ItemDefaults.of(hoe, registries)[minecraft("damage")], 0)
            assertEquals(ItemDefaults.of(andesite, registries)[minecraft("damage")], 0)
            assertEquals(ItemDefaults.of(andesite, registries)[minecraft("max_stack_size")], 1)
        } finally {
            ItemDefaults.unregister(hoe.identifier)
            ItemDefaults.unregister(andesite.identifier)
            registries.itemDefaults = previous
        }
    }

    fun `rarity is derived from item defaults and stack components`() {
        val uncommon = object : Item(libreblock("rarity_uncommon")) {
            init {
                defaults = mapOf("minecraft:rarity" to "uncommon")
            }
        }
        val rare = object : Item(libreblock("rarity_rare")) {
            init {
                defaults = mapOf("minecraft:rarity" to 2)
            }
        }
        val common = object : Item(libreblock("rarity_common")) {}
        assertEquals(uncommon.rarity, Rarities.UNCOMMON)
        assertEquals(rare.rarity, Rarities.RARE)
        assertEquals(common.rarity, Rarities.COMMON)
        assertEquals(ItemStack(uncommon).rarity, Rarities.UNCOMMON)
        assertEquals(ItemStack(rare).rarity, Rarities.RARE)
        assertEquals(ItemStack(common).rarity, Rarities.COMMON)
        assertEquals(ItemStack(uncommon, components = ItemComponents(mapOf(minecraft("rarity") to 3))).rarity, Rarities.EPIC)
        assertEquals(ItemStack(uncommon, components = ItemComponents(removed = setOf(minecraft("rarity")))).rarity, Rarities.COMMON)
    }

    fun `client readers see the defaults`() {
        val spear = ItemStack(item("wooden_spear"))
        assertEquals(InteractionComponents.animation(spear, InteractionComponents.ATTACK_ANIMATION), Pair(2, 13))
        assertEquals((InteractionComponents.map(spear, InteractionComponents.KINETIC_WEAPON)!!["hit_sound"] as Codecs.IdOr<*>).id, registries.soundEvent.getId(minecraft("item.spear_wood.hit")))
        assertEquals(ItemData.food(ItemStack(item("beef"))), ItemData.Food(3, 1.8000001f, false))
        assertEquals(ItemData.consumable(ItemStack(item("honey_bottle")))!!.animation, "drink")
        assertEquals(ItemData.equippable(ItemStack(item("iron_helmet")))!!.slot.name, "HEAD")
        assertEquals(ItemData.equippable(ItemStack(item("carved_pumpkin")))!!.cameraOverlay, minecraft("misc/pumpkinblur"))
        assertNull(ItemData.equippable(ItemStack(item("iron_helmet")))!!.cameraOverlay)
        assertTrue(ItemData.isDamageable(ItemStack(item("iron_pickaxe"))))
        assertFalse(InteractionComponents.has(ItemStack(item("stone")), InteractionComponents.CONSUMABLE))
        assertTrue(InteractionComponents.has(ItemStack(item("sweet_berries")), InteractionComponents.CONSUMABLE))
        assertEquals(InteractionComponents.canDestroyInCreative(ItemStack(item("diamond_sword"))), false)
        assertEquals(InteractionComponents.canDestroyInCreative(ItemStack(item("diamond_spear"))), true)
    }

    fun `menus take the stack limit from the defaults`() {
        for (name in listOf("diamond_pickaxe", "iron_chestplate", "elytra", "shield", "potion", "splash_potion", "writable_book", "water_bucket")) {
            assertEquals(ItemRules.maxStackSize(ItemStack(item(name))), 1, name)
        }
        assertEquals(ItemRules.maxStackSize(ItemStack(item("ender_pearl"))), 16)
        assertEquals(ItemRules.maxStackSize(ItemStack(item("bucket"))), 16)
        assertEquals(ItemRules.maxStackSize(ItemStack(item("stone"))), 64)
        assertEquals(ItemRules.maxStackSize(ItemStack(item("potion"), components = ItemComponents(mapOf(minecraft("max_stack_size") to 16)))), 16)
    }

    /** An item reaches its session's registries (its model does), so caching defaults by item kept every ended session's registries alive. */
    fun `cached defaults keep neither items nor registries alive`() {
        class Held(val registries: Registries) : Item(libreblock("defaults_retention")) {
            init {
                defaults = mapOf("minecraft:max_stack_size" to 64)
            }
        }

        fun cache(): Pair<WeakReference<Registries>, WeakReference<Item>> {
            val registries = Registries(false, IT.VERSION)
            val item = Held(registries)
            assertEquals(ItemDefaults.of(item, registries)[minecraft("max_stack_size")], 64)
            ItemDefaults.of(item, null)
            return WeakReference(registries) to WeakReference(item)
        }

        val held = List(3) { cache() }
        for (attempt in 0 until 50) {
            if (held.all { it.first.get() == null && it.second.get() == null }) break
            System.gc()
            Thread.sleep(20)
        }
        assertTrue(held.all { it.first.get() == null }, "registries kept alive")
        assertTrue(held.all { it.second.get() == null }, "items kept alive")
    }

    fun `item and table defaults of one id are cached apart`() {
        val registries = Registries(false, IT.VERSION)
        val bare = object : Item(minecraft("stone")) {}
        assertEquals(ItemDefaults.of(bare, registries), emptyMap<ResourceLocation, Any?>())
        assertEquals(ItemDefaults.table(minecraft("stone"), registries)[minecraft("max_stack_size")], 64)
    }
}
