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

package org.libreblock.data.container.creative

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.container.creative.CreativeTestUtil.element
import org.libreblock.data.container.creative.CreativeTestUtil.id
import org.libreblock.data.container.creative.CreativeTestUtil.registries
import org.libreblock.data.container.creative.CreativeTestUtil.stack
import org.libreblock.data.container.creative.CreativeTestUtil.sync
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeMenu
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.common.FeaturesS2CP
import org.libreblock.protocol.packets.s2c.play.entity.EntityEventS2CP
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.tags.TagManager
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.Test
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/** ui/creative-inventory: building contents (rules 5 to 12), tab contents (13 to 23) and generated stacks (24 to 30). */
@Test(groups = ["creative"])
class CreativeContentsTest {
    private val contents by lazy { CreativeTestUtil.contents() }
    private val operator by lazy { CreativeTestUtil.contents(hasPermissions = true) }

    private fun ids(tab: CreativeTabs, contents: CreativeContents = this.contents) = contents[tab].items.map { it.id }

    private fun CreativeInventory.ahead(): Any? = CreativeInventory::class.java.getDeclaredField("ahead").apply { isAccessible = true }.get(this)

    private fun ItemStack.component(name: String) = components[minecraft(name)]

    private fun event(session: PlaySession, id: Int) {
        val bytes = byteArrayOf(0, 0, 0, session.player.id.toByte(), id.toByte())
        EntityEventS2CP(PlayInByteBuffer(bytes, session)).handle(session)
    }

    // building contents

    private fun offered(protocol: Int) = CreativeContents(CreativeTestUtil.parameters(protocol = protocol))[CreativeTabs.SEARCH].items.mapTo(HashSet()) { it.id }

    /** What a real 1.8.9 server makes of them: every bed is red, the others are stone. */
    fun `an older server is offered only what it has`() {
        val all = offered(ProtocolDefinition.PROTOCOL_VERSION)
        assertEquals(all, ids(CreativeTabs.SEARCH).toSet())
        val beds = all.filter { it.endsWith("_bed") && it != "straw_bed" }
        assertEquals(beds.size, 16)
        for (protocol in listOf(47, 210, 316)) assertEquals(offered(protocol).filter { it.endsWith("_bed") }, listOf("red_bed"), "protocol $protocol")
        for (protocol in listOf(335, 340, 404, 763)) assertEquals(offered(protocol).filter { it.endsWith("_bed") }.toSet(), beds.toSet(), "protocol $protocol")

        val old = offered(47)
        for (id in listOf("stone", "granite", "blue_wool", "diamond_sword", "creeper_spawn_egg", "enchanted_book", "skeleton_skull", "white_banner")) assertTrue(id in old, id)
        for (id in listOf("shield", "elytra", "shulker_box", "white_concrete", "magma_block", "netherite_sword", "copper_ingot")) assertFalse(id in old, id)
    }

    /** Measured: servers from 1.20.5 to 26.3 throw a player out who takes a freezing potion; the older ones do nothing with what they do not know. */
    fun `an older server is offered only the potions it has`() {
        fun potions(protocol: Int, vararg features: String): Set<String> {
            val parameters = CreativeTestUtil.parameters(protocol = protocol, features = CreativeTestUtil.VANILLA + features.map(::minecraft))
            val stacks = CreativeContents(parameters)[CreativeTabs.SEARCH].items.filter { it.id == "potion" }
            return stacks.mapTo(HashSet()) { (parameters.registries.potion[(it.component("potion_contents") as Map<*, *>)["potion_id"] as Int] as ResourceLocation).path }
        }

        val all = potions(ProtocolDefinition.PROTOCOL_VERSION)
        assertEquals(all.size, 48)
        val freezing = setOf("freezing", "long_freezing")
        for (protocol in listOf(777, 769, 767)) assertEquals(all - potions(protocol), freezing, "protocol $protocol")
        val trial = freezing + setOf("wind_charged", "weaving", "oozing", "infested")
        for (protocol in listOf(766, 765, 393)) assertEquals(all - potions(protocol), trial, "protocol $protocol")
        assertEquals(all - potions(766, "update_1_21"), freezing)
        assertEquals(all - potions(765, "update_1_21"), trial, "the experiment of 1.20.4 had none")
        val aquatic = trial + setOf("strong_slowness", "turtle_master", "long_turtle_master", "strong_turtle_master", "slow_falling", "long_slow_falling")
        for (protocol in listOf(340, 110)) assertEquals(all - potions(protocol), aquatic, "protocol $protocol")
        assertEquals(all - potions(47), aquatic + "luck")
    }

    /** Measured with the servers' own completions of `/enchant`. */
    fun `an older server is offered only the enchantments it has`() {
        val since = linkedMapOf(
            47 to listOf("sharpness", "silk_touch", "lure"),
            107 to listOf("mending", "frost_walker"),
            315 to listOf("binding_curse", "vanishing_curse"),
            316 to listOf("sweeping_edge"),
            393 to listOf("loyalty", "impaling", "riptide", "channeling"),
            477 to listOf("multishot", "quick_charge", "piercing"),
            735 to listOf("soul_speed"),
            759 to listOf("swift_sneak"),
        )
        val mace = listOf("density", "breach", "wind_burst")
        val registries = CreativeTestUtil.registries()
        registries.synced[minecraft("enchantment")] = (since.values.flatten() + mace).map { minecraft(it) to CreativeTestUtil.element("max_level" to 1) }
        fun books(protocol: Int, vararg features: String): List<String> {
            val parameters = CreativeTestUtil.parameters(registries = registries, protocol = protocol, features = CreativeTestUtil.VANILLA + features.map(::minecraft))
            val books = CreativeContents(parameters)[CreativeTabs.SEARCH].items.filter { it.id == "enchanted_book" }
            return books.map { registries.synced[minecraft("enchantment")]!![(it.component("stored_enchantments") as Map<*, *>).keys.single() as Int].first.path }
        }
        for (protocol in since.keys + 340 + 765 + 766) assertEquals(books(protocol), since.filterKeys { it <= protocol }.values.flatten(), "protocol $protocol")
        assertEquals(books(765, "update_1_21"), since.values.flatten())
        for (protocol in listOf(767, ProtocolDefinition.PROTOCOL_VERSION)) assertEquals(books(protocol), since.values.flatten() + mace, "protocol $protocol")
        assertEquals(books(766, "update_1_21"), since.values.flatten() + mace)
    }

    fun `enchantments the server sends itself are all offered`() {
        val names = listOf("sharpness", "density", "custom")
        val registries = CreativeTestUtil.registries()
        registries.synced[minecraft("enchantment")] = names.map { minecraft(it) to CreativeTestUtil.element("max_level" to 1) }
        val books = CreativeContents(CreativeTestUtil.parameters(registries = registries, protocol = 767))[CreativeTabs.SEARCH].items.filter { it.id == "enchanted_book" }
        assertEquals(books.map { (it.component("stored_enchantments") as Map<*, *>).keys.single() }, listOf(0, 1, 2))
    }

    /** Measured: a server with the experiment off drops the item without a word. */
    fun `items of an older server's experiment are offered only when it is on`() {
        fun offered(protocol: Int, vararg features: String): Set<String> {
            val parameters = CreativeTestUtil.parameters(protocol = protocol, features = CreativeTestUtil.VANILLA + features.map(::minecraft))
            return CreativeContents(parameters)[CreativeTabs.SEARCH].items.mapTo(HashSet()) { it.id }
        }
        val experiments = listOf(
            Triple(761..762, "update_1_20", listOf("bamboo_planks", "oak_hanging_sign", "chiseled_bookshelf", "camel_spawn_egg")),
            Triple(765..766, "update_1_21", listOf("crafter", "waxed_oxidized_copper_bulb", "trial_key", "breeze_spawn_egg")),
            Triple(768..768, "winter_drop", listOf("pale_oak_log", "pale_moss_carpet", "creaking_heart", "creaking_spawn_egg")),
            Triple(761..767, "bundle", listOf("bundle")),
        )
        for ((protocols, feature, ids) in experiments) {
            for (protocol in protocols) {
                val off = offered(protocol)
                val on = offered(protocol, feature)
                for (id in ids) {
                    assertFalse(id in off, "$id on $protocol")
                    assertTrue(id in on, "$id on $protocol with $feature")
                }
                assertTrue("stone" in off)
            }
            val released = offered(protocols.last + 1)
            for (id in ids) assertTrue(id in released, "$id on ${protocols.last + 1}")
        }
    }

    fun `experiments of older servers are known only there`() {
        val session = CreativeTestUtil.session()
        val buffer = PlayOutByteBuffer(session)
        buffer.writeVarInt(2)
        for (feature in listOf("vanilla", "update_1_21")) buffer.writeResourceLocation(minecraft(feature))
        val packet = FeaturesS2CP(PlayInByteBuffer(buffer.toArray(), session))
        packet.handle(session)
        assertEquals(session.features, setOf(minecraft("vanilla")))
        (session.connection as TestNetwork).serverProtocol = 765
        packet.handle(session)
        assertEquals(session.features, setOf(minecraft("vanilla"), minecraft("update_1_21")))
    }

    fun `another server's items rebuild the contents`() {
        assertFalse(CreativeTestUtil.parameters(protocol = 47).matches(CreativeTestUtil.parameters()))
    }

    fun `entity events 24 to 28 set the permission level`() {
        val session = CreativeTestUtil.session()
        session.player.id = 7
        session.world.entities.add(7, null, session.player)
        for (level in 0..4) {
            event(session, 24 + level)
            assertEquals(session.player.permissionLevel, level)
        }
    }

    fun `gamemaster with the option off has no op blocks`() {
        val creative = CreativeTestUtil.session().player.items.creative
        creative.update(false)
        assertTrue(creative.contents!![CreativeTabs.OP_BLOCKS].items.isEmpty())
        assertFalse(creative.contents!!.isShown(CreativeTabs.OP_BLOCKS))
        assertFalse(creative.contents!![CreativeTabs.SEARCH].items.any { it.id == "command_block" })
    }

    fun `moderator with the option on has no op blocks`() {
        val session = CreativeTestUtil.session()
        session.player.permissionLevel = 1
        val creative = session.player.items.creative
        creative.update(true)
        assertFalse(creative.contents!!.isShown(CreativeTabs.OP_BLOCKS))
    }

    fun `gaining gamemaster rebuilds on the next tick`() {
        val session = CreativeTestUtil.session()
        session.player.permissionLevel = 1
        val creative = session.player.items.creative
        creative.update(true)
        assertFalse(creative.update(true))
        session.player.permissionLevel = 2
        assertTrue(creative.update(true))
        assertEquals(ids(CreativeTabs.OP_BLOCKS, creative.contents!!).take(2), listOf("command_block", "chain_command_block"))
        assertTrue(creative.contents!!.isShown(CreativeTabs.OP_BLOCKS))
    }

    fun `the tabs are built before the screen opens`() {
        val session = CreativeTestUtil.session()
        val creative = session.player.items.creative
        creative.prepare(false)
        val ahead = creative.ahead()!!
        val contents = (ahead::class.java.getDeclaredField("build").apply { isAccessible = true }.get(ahead) as FutureTask<*>).get(30, TimeUnit.SECONDS)
        assertNull(creative.contents)
        assertTrue(creative.update(false))
        assertTrue(creative.contents === contents)
    }

    fun `tabs built ahead with other tags or permissions are not used`() {
        val session = CreativeTestUtil.session()
        val creative = session.player.items.creative
        creative.prepare(false)
        session.tags = CreativeTestUtil.tags()
        creative.update(false)
        assertTrue(creative.contents!!.parameters.tags === session.tags)
        creative.prepare(false)
        assertTrue(creative.update(true))
        assertTrue(creative.contents!!.isShown(CreativeTabs.OP_BLOCKS))
    }

    fun `nothing is built ahead in survival`() {
        val session = CreativeTestUtil.session()
        session.player.abilities = Abilities()
        session.player.items.creative.prepare(false)
        assertNull(session.player.items.creative.ahead())
    }

    fun `the option is sampled when the screen is constructed`() {
        val creative = CreativeTestUtil.session().player.items.creative
        val option = false
        creative.update(option)
        assertFalse(creative.update(option))
        assertFalse(creative.contents!!.isShown(CreativeTabs.OP_BLOCKS))
    }

    fun `a rebuild on the hotbar tab empties its grid until selected again`() {
        val previous = CreativeInventory.selected
        try {
            val session = CreativeTestUtil.session()
            session.player.permissionLevel = 1
            CreativeInventory.selected = CreativeTabs.HOTBAR
            val menu = CreativeMenu(session, session.player.items.inventory, operatorItemsTab = true)
            assertEquals(menu.entries.size, 81)
            session.player.permissionLevel = 2
            menu.update(true)
            assertTrue(menu.entries.isEmpty())
            menu.selectTab(CreativeTabs.HOTBAR)
            assertEquals(menu.entries.size, 81)
        } finally {
            CreativeInventory.selected = previous
        }
    }

    /** Rules 2 and 12: a rebuild switches away from a tab that is no longer shown, but the tab buttons stay as built until the next init. */
    fun `tab buttons are rebuilt on init only`() {
        val session = CreativeTestUtil.session()
        session.player.permissionLevel = 1
        val menu = CreativeMenu(session, session.player.items.inventory, operatorItemsTab = true)
        assertFalse(CreativeTabs.OP_BLOCKS in menu.shownTabs)
        session.player.permissionLevel = 2
        menu.update(true)
        assertTrue(menu.contents.isShown(CreativeTabs.OP_BLOCKS))
        assertFalse(CreativeTabs.OP_BLOCKS in menu.shownTabs)
        menu.initTabs()
        assertTrue(CreativeTabs.OP_BLOCKS in menu.shownTabs)
        menu.selectTab(CreativeTabs.OP_BLOCKS)
        session.player.permissionLevel = 1
        menu.update(true)
        assertEquals(menu.tab, CreativeTabs.BUILDING_BLOCKS)
        assertTrue(CreativeTabs.OP_BLOCKS in menu.shownTabs)
        menu.initTabs()
        assertEquals(menu.shownTabs, CreativeTabs.entries - CreativeTabs.OP_BLOCKS)
        assertEquals(menu.tab, CreativeTabs.BUILDING_BLOCKS)
    }

    fun `new registry data, features and infinite materials rebuild`() {
        val session = CreativeTestUtil.session()
        val creative = session.player.items.creative
        creative.update(true)
        session.registries.updateNbt(session.version, mapOf("minecraft:painting_variant" to listOf(mapOf("name" to "minecraft:kebab", "id" to 0, "element" to element("width" to 1, "height" to 1)))))
        assertTrue(creative.update(true))
        session.features = emptySet()
        assertTrue(creative.update(true))
        assertTrue(creative.contents!![CreativeTabs.BUILDING_BLOCKS].items.isEmpty())
        session.features = CreativeTestUtil.VANILLA
        creative.update(true)
        session.player.abilities = session.player.abilities.copy(infiniteMaterials = false)
        assertTrue(creative.update(true))
        assertFalse(creative.contents!!.isShown(CreativeTabs.OP_BLOCKS))
    }

    fun `same entry ignores count and keeps the first position`() {
        val output = CreativeTabOutput(CreativeTestUtil.parameters())
        output.accept("stone")
        output.accept("dirt")
        output.accept("stone", visibility = CreativeVisibility.SEARCH)
        val built = output.build()
        assertEquals(built.items.map { it.id }, listOf("stone", "dirt"))
        assertEquals(built.search.map { it.id }, listOf("stone", "dirt"))
        assertTrue(built.contains(output.registries.stack("stone").copy(count = 5)))
    }

    fun `visibility selects the sets`() {
        val output = CreativeTabOutput(CreativeTestUtil.parameters())
        output.accept("stone", visibility = CreativeVisibility.PARENT)
        output.accept("dirt", visibility = CreativeVisibility.SEARCH)
        output.accept("sand")
        val built = output.build()
        assertEquals(built.items.map { it.id }, listOf("stone", "sand"))
        assertEquals(built.search.map { it.id }, listOf("dirt", "sand"))
    }

    fun `count other than 1 or a duplicate is fatal`() {
        val output = CreativeTabOutput(CreativeTestUtil.parameters())
        expectThrows(IllegalStateException::class.java) { output.accept(output.registries.stack("stone").copy(count = 2)) }
        output.accept("stone")
        expectThrows(IllegalStateException::class.java) { output.accept("stone") }
        expectThrows(IllegalStateException::class.java) { output.accept("stone", visibility = CreativeVisibility.PARENT) }
    }

    fun `the duplicate check runs before the feature check`() {
        val output = CreativeTabOutput(CreativeParameters(emptySet(), false, registries()))
        output.accept("stone")
        output.accept("stone")
        assertTrue(output.build().items.isEmpty())
        val enabled = CreativeTabOutput(CreativeTestUtil.parameters())
        enabled.accept("stone")
        expectThrows(IllegalStateException::class.java) { enabled.accept("stone") }
    }

    fun `search tab concatenates every other tab de-duplicated`() {
        val search = contents[CreativeTabs.SEARCH]
        val expected = LinkedHashMap<CreativeEntry, ItemStack>()
        for (tab in CreativeTabs.entries) if (tab.type == CreativeTabs.Types.CATEGORY) for (stack in contents[tab].search) expected.putIfAbsent(CreativeEntry(stack), stack)
        assertEquals(search.items, expected.values.toList())
        assertEquals(search.search, search.items)
        assertEquals(search.items.count { it.id == "stone" }, 1)
        assertTrue(contents[CreativeTabs.HOTBAR].items.isEmpty())
        assertTrue(contents[CreativeTabs.INVENTORY].items.isEmpty())
    }

    // tab contents

    fun `every listed id is a 26_4 item`() {
        for (tab in CreativeTabs.entries) {
            if (tab.type != CreativeTabs.Types.CATEGORY) continue
            val output = CreativeTabOutput(CreativeTestUtil.parameters(hasPermissions = true))
            CreativeTabItems.fill(tab, output)
            assertEquals(output.missing, emptyList<String>(), "$tab")
        }
    }

    fun `building blocks`() {
        val ids = ids(CreativeTabs.BUILDING_BLOCKS)
        assertEquals(ids.take(13), listOf("oak_log", "oak_wood", "stripped_oak_log", "stripped_oak_wood", "oak_planks", "oak_stairs", "oak_slab", "oak_fence", "oak_fence_gate", "oak_door", "oak_trapdoor", "oak_pressure_plate", "oak_button"))
        assertEquals(ids[13 * 9], "poplar_log")
        assertEquals(ids[13 * 10], "bamboo_block")
        val copper = ids.subList(ids.indexOf("netherite_block") + 1, ids.size)
        assertEquals(copper.size, 88)
        assertEquals(copper.take(8), listOf("copper_block", "exposed_copper", "weathered_copper", "oxidized_copper", "chiseled_copper", "exposed_chiseled_copper", "weathered_chiseled_copper", "oxidized_chiseled_copper"))
        assertEquals(copper[44], "waxed_copper_block")
        assertEquals(copper.last(), "waxed_oxidized_copper_chain")
    }

    fun `colored blocks`() {
        val ids = ids(CreativeTabs.COLORED_BLOCKS)
        assertEquals(ids.size, 278)
        assertEquals(ids.take(2), listOf("white_wool", "light_gray_wool"))
        assertEquals(ids.last(), "pink_banner")
        assertEquals((ids.size + 8) / 9 - 5, 26)
    }

    fun `natural blocks`() {
        val ids = ids(CreativeTabs.NATURAL_BLOCKS)
        assertEquals(ids.first(), "grass_block")
        assertEquals(ids.subList(ids.indexOf("tube_coral_block"), ids.indexOf("tube_coral_block") + 6), listOf("tube_coral_block", "brain_coral_block", "bubble_coral_block", "fire_coral_block", "horn_coral_block", "dead_tube_coral_block"))
        assertEquals(ids.last(), "bedrock")
    }

    fun `functional blocks`() {
        val stacks = contents[CreativeTabs.FUNCTIONAL_BLOCKS].items
        val ids = stacks.map { it.id }
        assertEquals(ids.take(8), listOf("torch", "soul_torch", "copper_torch", "redstone_torch", "lantern", "soul_lantern", "copper_lantern", "exposed_copper_lantern"))
        val painting = ids.indexOf("painting")
        assertNull(stacks[painting].component("painting/variant"))
        assertEquals(stacks.subList(painting + 1, painting + 3).map { (it.component("painting/variant") as Codecs.IdOr<*>).id }, listOf(0, 1))
        assertEquals(ids[painting + 3], "bookshelf")
        assertEquals(ids.last(), "infested_deepslate")
    }

    fun `redstone blocks`() {
        val ids = ids(CreativeTabs.REDSTONE_BLOCKS)
        assertEquals(ids.size, 70)
        assertEquals(ids.first(), "redstone")
        assertEquals(ids.last(), "redstone_ore")
    }

    fun `tools and utilities`() {
        val ids = ids(CreativeTabs.TOOLS_AND_UTILITIES)
        assertEquals(ids.take(4), listOf("wooden_shovel", "wooden_pickaxe", "wooden_axe", "wooden_hoe"))
        assertEquals(ids.subList(ids.indexOf("bundle"), ids.indexOf("bundle") + 3), listOf("bundle", "white_bundle", "orange_bundle"))
        assertEquals(ids.subList(ids.indexOf("oak_boat"), ids.indexOf("oak_boat") + 3), listOf("oak_boat", "oak_chest_boat", "spruce_boat"))
        assertEquals(ids.last(), "music_disc_flurry")
    }

    fun `combat ends with a tipped arrow for every potion`() {
        val stacks = contents[CreativeTabs.COMBAT].items
        val arrows = stacks.filter { it.id == "tipped_arrow" }
        assertEquals(arrows.size, 48)
        val potions = CreativeTestUtil.vanilla.potion
        assertEquals(potions.getOrNull((arrows.first().component("potion_contents") as Map<*, *>)["potion_id"] as Int), minecraft("water"))
        assertEquals(potions.getOrNull((arrows.last().component("potion_contents") as Map<*, *>)["potion_id"] as Int), minecraft("long_freezing"))
        assertEquals(stacks.first().id, "wooden_sword")
    }

    fun `food and drinks`() {
        val stacks = contents[CreativeTabs.FOOD_AND_DRINKS].items
        val bottles = stacks.filter { it.id == "ominous_bottle" }.map { it.component("ominous_bottle_amplifier") }
        assertEquals(bottles, listOf(0, 1, 2, 3, 4))
        assertEquals(stacks.count { it.id == "potion" }, 48)
        assertEquals(stacks.count { it.id == "splash_potion" }, 48)
        assertEquals(stacks.last().id, "lingering_potion")
    }

    fun `ingredients`() {
        val ids = ids(CreativeTabs.INGREDIENTS)
        assertEquals(ids.first(), "coal")
        assertEquals(ids.subList(ids.indexOf("disc_fragment_5") + 1, ids.indexOf("disc_fragment_5") + 3), listOf("white_dye", "orange_dye"))
        assertEquals(ids[ids.indexOf("ominous_trial_key") + 1], "enchanted_book")
    }

    fun `spawn eggs`() {
        val ids = ids(CreativeTabs.SPAWN_EGGS)
        assertEquals(ids.size, 90)
        assertEquals(ids.first(), "spawner")
        assertEquals(ids[3], "chicken_spawn_egg")
        assertEquals(ids.last(), "shulker_spawn_egg")
        assertEquals((ids.size + 8) / 9 - 5, 5)
        assertFalse("wither_spawn_egg" in ids || "ender_dragon_spawn_egg" in ids)
    }

    fun `op blocks`() {
        val stacks = operator[CreativeTabs.OP_BLOCKS].items
        fun state(index: Int) = (stacks[index].component("block_state") as List<*>).single()
        assertEquals(stacks.subList(10, 14).map { it.id }, List(4) { "test_block" })
        assertEquals(stacks.subList(10, 14).indices.map { state(10 + it) }, listOf("start", "log", "fail", "accept").map { mapOf("name" to "mode", "value" to it) })
        assertEquals(stacks[14].id, "light")
        assertEquals(state(14), mapOf("name" to "level", "value" to "15"))
        assertEquals(state(29), mapOf("name" to "level", "value" to "0"))
        assertEquals((stacks[30].component("painting/variant") as Codecs.IdOr<*>).id, 2)
        assertEquals(stacks.size, 31)
    }

    // generated stacks

    fun `paintings sort by area then width`() {
        val registries = registries()
        registries.sync("painting_variant", "a" to element("width" to 2, "height" to 1), "b" to element("width" to 1, "height" to 2), "c" to element("width" to 1, "height" to 1))
        val tags = TagManager(emptyMap(), mapOf(minecraft("painting_variant") to mapOf(minecraft("placeable") to intArrayOf(0, 1, 2))))
        val stacks = CreativeContents(CreativeTestUtil.parameters(registries = registries, tags = tags))[CreativeTabs.FUNCTIONAL_BLOCKS].items
        val paintings = stacks.mapNotNull { (it.component("painting/variant") as Codecs.IdOr<*>?)?.id }
        assertEquals(paintings, listOf(2, 1, 0))
    }

    fun `ominous banner`() {
        val banner = contents[CreativeTabs.FUNCTIONAL_BLOCKS].items.single { it.component("banner_patterns") != null }
        assertEquals(banner.id, "white_banner")
        val layers = banner.component("banner_patterns").unsafeCast<List<Map<String, Any>>>().map { CreativeTestUtil.BANNER_PATTERNS[(it["pattern"] as Codecs.IdOr<*>).id] to it["color"] }
        assertEquals(layers, listOf("rhombus" to 9, "stripe_bottom" to 8, "stripe_center" to 7, "border" to 8, "stripe_middle" to 15, "half_horizontal" to 8, "circle" to 8, "border" to 15))
        assertEquals(banner.component("item_name"), mapOf("translate" to "block.minecraft.ominous_banner"))
        assertEquals(banner.component("rarity"), 1)
        val hidden = (banner.component("tooltip_display") as Map<*, *>)["hidden_components"]
        assertEquals(hidden, listOf(CreativeTestUtil.vanilla.dataComponentType.getId(minecraft("banner_patterns"))))
    }

    fun `ominous banner leaves out missing patterns and needs the registry`() {
        val registries = registries()
        registries.sync("banner_pattern", "border" to null)
        val banner = CreativeContents(CreativeTestUtil.parameters(registries = registries))[CreativeTabs.FUNCTIONAL_BLOCKS].items.single { it.component("banner_patterns") != null }
        assertEquals(banner.component("banner_patterns").unsafeCast<List<Map<String, Any>>>().map { it["color"] }, listOf(8, 15))
        registries.synced.remove(minecraft("banner_pattern"))
        val missing = CreativeContents(CreativeTestUtil.parameters(registries = registries))
        assertTrue(missing.error is IllegalStateException)
        assertTrue(missing[CreativeTabs.FUNCTIONAL_BLOCKS].items.none { it.component("banner_patterns") != null })
    }

    fun `a missing banner pattern registry fails packet handling instead of the screen`() {
        val session = CreativeTestUtil.session()
        session.registries.synced.remove(minecraft("banner_pattern"))
        assertTrue(session.player.items.creative.update(false))
        assertTrue(session.error is PacketHandleException)
        assertTrue(session.player.items.creative.contents!!.isShown(CreativeTabs.FUNCTIONAL_BLOCKS))
    }

    fun `fireworks with flight duration 1 to 3`() {
        val fireworks = contents[CreativeTabs.TOOLS_AND_UTILITIES].items.filter { it.id == "firework_rocket" }
        assertEquals(fireworks.map { (it.component("fireworks") as Map<*, *>)["flight_duration"] }, listOf(1, 2, 3))
    }

    fun `potions in registry order`() {
        val potions = CreativeTestUtil.vanilla.potion
        assertEquals(potions.size, 48)
        assertEquals((0 until 48).map { potions.getOrNull(it)!!.path }.let { listOf(it.first(), it[3], it.last()) }, listOf("water", "awkward", "long_freezing"))
    }

    fun `suspicious stews`() {
        val stews = contents[CreativeTabs.FOOD_AND_DRINKS].items.filter { it.id == "suspicious_stew" }
        val effects = CreativeTestUtil.vanilla.statusEffect
        val list = stews.map { (it.component("suspicious_stew_effects") as List<*>).single() as Map<*, *> }.map { effects.getOrNull(it["type_id"] as Int)!!.identifier.path to it["duration"] }
        assertEquals(list, listOf("saturation" to 7, "blindness" to 220, "nausea" to 140, "night_vision" to 100, "fire_resistance" to 60, "weakness" to 140, "regeneration" to 140, "jump_boost" to 100, "poison" to 220, "wither" to 140))
        assertEquals(CreativeTabItems.stewTicks(0.35f), 7)
    }

    fun `goat horns in tag order`() {
        val horns = contents[CreativeTabs.TOOLS_AND_UTILITIES].items.filter { it.id == "goat_horn" }
        assertEquals(horns.map { (it.component("instrument") as Codecs.IdOr<*>).id }, listOf(1, 0))
        val registries = registries()
        registries.synced.remove(minecraft("instrument"))
        assertTrue(CreativeContents(CreativeTestUtil.parameters(registries = registries))[CreativeTabs.TOOLS_AND_UTILITIES].items.none { it.id == "goat_horn" })
    }

    fun `enchanted books at max level in the grid and every level in search`() {
        val registries = registries()
        registries.sync("enchantment", "test" to element("max_level" to 3))
        val ingredients = CreativeContents(CreativeTestUtil.parameters(registries = registries))[CreativeTabs.INGREDIENTS]
        fun levels(stacks: List<ItemStack>) = stacks.filter { it.id == "enchanted_book" }.map { it.component("stored_enchantments") }
        assertEquals(levels(ingredients.items), listOf(mapOf(0 to 3)))
        assertEquals(levels(ingredients.search), listOf(mapOf(0 to 1), mapOf(0 to 2), mapOf(0 to 3)))
        assertTrue(ingredients.contains(ItemStack(registries.item[minecraft("enchanted_book")]!!, components = ItemComponents(mapOf(minecraft("stored_enchantments") to mapOf(0 to 1))))))
    }
}
