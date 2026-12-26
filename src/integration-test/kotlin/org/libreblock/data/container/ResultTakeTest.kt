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

package org.libreblock.data.container

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.SoundCategories
import org.libreblock.data.container.creative.CreativeInventorySync
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.menu.SlotSection
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.CraftingMenu
import org.libreblock.data.container.types.GrindstoneMenu
import org.libreblock.data.container.types.LoomMenu
import org.libreblock.data.container.types.SmithingMenu
import org.libreblock.data.container.types.StonecutterMenu
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.test
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP
import org.libreblock.protocol.packets.s2c.play.recipes.RecipesS2CP
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.ItemSlotDisplay
import org.libreblock.test.testInfiniteMaterials
import org.testng.Assert.*
import org.testng.annotations.Test

/** What one input takes from a result slot, and what forbids dropping. */
@Test(groups = ["container"])
class ResultTakeTest {
    private class Sounds : AbstractAudioPlayer {
        val played = ArrayList<ResourceLocation>()
        val places = ArrayList<Pair<SoundCategories, Vec3d?>>()

        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) {
            played += sound
            places += category to position
        }

        override fun stopAll() = Unit
        override fun stop(sound: ResourceLocation) = Unit
    }

    private fun PlaySession.item(name: String, count: Int = 1, components: ItemComponents = ItemComponents.EMPTY) = ItemStack(registries.item[minecraft(name)]!!, count, components = components)
    private fun PlaySession.bundle(vararg contents: ItemStack) = item("bundle", 1, ItemComponents(added = mapOf(ItemRules.BUNDLE_CONTENTS to contents.toList())))
    private fun PlaySession.sounds() = Sounds().also { world.audio = it }
    private val ItemStack?.text get() = this?.let { "${it.item.identifier.path} ${it.count}" }
    private fun PlaySession.contents(bundle: ItemStack?) = ItemRules.bundleContents(this, bundle!!).map { it.text }
    private fun Container.filled(slots: IntRange) = slots.mapNotNull { slot -> this[slot]?.let { slot to it.text } }

    private fun PlaySession.crafting(carried: ItemStack? = null, result: ItemStack = item("oak_planks", 4)) = CraftingMenu(this, ContainerTestUtil.menuType("crafting"), null, 1).apply {
        setItem(1, item("oak_log", 3))
        setItem(0, result)
        floating = carried
    }

    private fun Container.assertCrafted() {
        assertNull(this[0])
        assertEquals(this[1].text, "oak_log 2")
    }

    private fun Container.assertKept(result: String = "oak_planks 4") {
        assertEquals(this[0].text, result)
        assertEquals(this[1].text, "oak_log 3")
    }

    fun `a secondary click takes the whole crafting result`() {
        val s = createSession()
        val menu = s.crafting()
        menu.click(0, 1, Container.PICKUP)
        assertEquals(menu.floating.text, "oak_planks 4")
        menu.assertCrafted()
    }

    fun `the drop key drops the whole crafting result with one swing and no swing packet`() {
        for (button in 0..1) {
            val s = createSession()
            val dropped = ArrayList<String?>()
            val menu = object : Container(s, ContainerTestUtil.menuType("crafting"), null, 1) {
                init {
                    result(0, 0, 0) { useGrid(1, 1) }
                    own(1, 0, 0, SlotSection.INPUT)
                }

                override fun drop(stack: ItemStack) {
                    dropped += stack.text
                    super.drop(stack)
                }
            }
            menu.setItem(1, s.item("oak_log", 3))
            menu.setItem(0, s.item("oak_planks", 4))
            assertNull(s.player.swing.active)
            ContainerClicks.click(menu, 0, button, Container.THROW)
            assertEquals(dropped, listOf("oak_planks 4"))
            assertNotNull(s.player.swing.active)
            assertTrue(s.test().take() is ContainerClickC2SP)
            s.assertNoPacket()
            menu.assertCrafted()
        }
    }

    fun `a shift click crafts once on the client`() {
        val s = createSession()
        val menu = s.crafting()
        menu.click(0, 0, Container.QUICK_MOVE)
        assertEquals(menu.filled(10..45), listOf(45 to "oak_planks 4"))
        menu.assertCrafted()
    }

    fun `a click adds the whole result to the carried stack or nothing`() {
        val s = createSession()
        for (button in 0..1) {
            val full = s.crafting(s.item("oak_planks", 62))
            full.click(0, button, Container.PICKUP)
            assertEquals(full.floating.text, "oak_planks 62")
            full.assertKept()

            val fits = s.crafting(s.item("oak_planks", 60))
            fits.click(0, button, Container.PICKUP)
            assertEquals(fits.floating.text, "oak_planks 64")
            fits.assertCrafted()
        }
    }

    fun `a carried bundle takes the whole result or nothing`() {
        val s = createSession()
        val sounds = s.sounds()
        val fits = s.crafting(s.bundle(s.item("cobblestone", 60)))
        fits.click(0, 0, Container.PICKUP)
        assertEquals(s.contents(fits.floating), listOf("oak_planks 4", "cobblestone 60"))
        fits.assertCrafted()
        assertEquals(sounds.played, listOf(BundleClicks.INSERT))
        assertEquals(sounds.places, listOf(SoundCategories.PLAYER to s.player.physics.position))

        sounds.played.clear()
        val full = s.crafting(s.bundle(s.item("cobblestone", 61)))
        full.click(0, 0, Container.PICKUP)
        assertEquals(s.contents(full.floating), listOf("cobblestone 61"))
        full.assertKept()
        assertEquals(sounds.played, listOf(BundleClicks.INSERT_FAIL))

        sounds.played.clear()
        val secondary = s.crafting(s.bundle())
        secondary.click(0, 1, Container.PICKUP)
        assertEquals(s.contents(secondary.floating), emptyList<String>())
        secondary.assertKept()
        assertEquals(sounds.played, emptyList<ResourceLocation>())

        val box = s.crafting(s.bundle(), s.item("shulker_box"))
        box.click(0, 0, Container.PICKUP)
        assertEquals(s.contents(box.floating), emptyList<String>())
        box.assertKept("shulker_box 1")
        assertEquals(sounds.played, listOf(BundleClicks.INSERT_FAIL))
    }

    fun `a furnace result goes into a bundle whole, other takes follow the asked amount`() {
        val s = createSession()
        val sounds = s.sounds()
        val menu = ContainerTestUtil.createFurnace(s)
        menu.setItem(2, s.item("iron_ingot", 10))
        menu.floating = s.bundle(s.item("cobblestone", 60))
        menu.click(2, 0, Container.PICKUP)
        assertEquals(menu[2].text, "iron_ingot 10")
        assertEquals(s.contents(menu.floating), listOf("cobblestone 60"))
        assertEquals(sounds.played, listOf(BundleClicks.INSERT_FAIL))

        menu.floating = null
        menu.click(2, 1, Container.PICKUP)
        assertEquals(menu.floating.text, "iron_ingot 5")
        assertEquals(menu[2].text, "iron_ingot 5")
        menu.floating = null
        menu.click(2, 0, Container.THROW)
        assertEquals(menu[2].text, "iron_ingot 4")
        menu.click(2, 1, Container.THROW)
        assertNull(menu[2])
    }

    fun `a bundle as result is only taken by a primary click with nothing carried`() {
        val s = createSession()
        val sounds = s.sounds()
        val menu = s.crafting(result = s.bundle())
        menu.click(0, 1, Container.PICKUP)
        assertNull(menu.floating)
        menu.assertKept("bundle 1")
        menu.floating = s.item("stone")
        menu.click(0, 1, Container.PICKUP)
        menu.assertKept("bundle 1")
        assertEquals(sounds.played, emptyList<ResourceLocation>())
        menu.click(0, 0, Container.PICKUP)
        assertEquals(menu.floating.text, "stone 1")
        menu.assertKept("bundle 1")
        assertEquals(sounds.played, listOf(BundleClicks.INSERT_FAIL))
        menu.floating = null
        menu.click(0, 0, Container.PICKUP)
        assertEquals(menu.floating.text, "bundle 1")
        menu.assertCrafted()
    }

    fun `a collect leaves the crafting result, a clone copies it`() {
        val s = createSession()
        val collect = s.crafting(s.item("oak_planks", 10))
        collect.click(20, 0, Container.PICKUP_ALL)
        assertEquals(collect.floating.text, "oak_planks 10")
        collect.assertKept()

        s.player.testInfiniteMaterials(true)
        val clone = s.crafting()
        clone.click(0, 2, Container.CLONE)
        assertEquals(clone.floating.text, "oak_planks 64")
        clone.assertKept()
    }

    fun `leftovers that do not fit swing, with infinite materials they vanish`() {
        for (infinite in listOf(false, true)) {
            val s = createSession()
            s.player.testInfiniteMaterials(infinite)
            val menu = s.crafting(result = s.item("stone"))
            for (slot in 10..45) menu.setItem(slot, s.item("stone", 64))
            s.player.items.inventory.setItem(45, s.item("stone", 64))
            menu.setItem(1, s.item("lava_bucket", 2))
            menu.click(0, 0, Container.PICKUP)
            assertEquals(menu[1].text, "lava_bucket 1")
            assertEquals(s.player.swing.active != null, !infinite)
        }
    }

    private fun PlaySession.stonecutter() = StonecutterMenu(this, ContainerTestUtil.menuType("stonecutter"), null, 5).also {
        val id = { name: String -> registries.item.getId(registries.item[minecraft(name)]!!) }
        player.items.recipes.stonecutter = listOf(RecipesS2CP.StonecutterRecipe(Codecs.IdSet(null, intArrayOf(id("stone"))), ItemSlotDisplay(id("stone_slab"))))
        it.setItem(0, item("stone", 3))
        assertTrue(it.clickButton(0))
        assertNull(it[1])
        it.setItem(1, item("stone_slab", 2))
    }

    fun `the stonecutter gives one result per input until the server sends the next`() {
        val s = createSession()
        val menu = s.stonecutter()
        menu.click(1, 0, Container.QUICK_MOVE)
        assertEquals(menu.filled(0..37), listOf(0 to "stone 2", 37 to "stone_slab 2"))
        assertEquals(menu.selected, 0)
        for ((mode, button) in listOf(Container.THROW to 1, Container.THROW to 0, Container.PICKUP to 1, Container.SWAP to 0)) {
            val other = createSession().stonecutter()
            other.click(1, button, mode)
            assertEquals(other.filled(0..1), listOf(0 to "stone 2"), "$mode $button")
            assertEquals(other.selected, 0)
        }
    }

    private fun PlaySession.twins() = StonecutterMenu(this, ContainerTestUtil.menuType("stonecutter"), null, 5).also {
        val id = { name: String -> registries.item.getId(registries.item[minecraft(name)]!!) }
        val recipe = RecipesS2CP.StonecutterRecipe(Codecs.IdSet(null, intArrayOf(id("stone"))), ItemSlotDisplay(id("stone_slab")))
        player.items.recipes.stonecutter = listOf(recipe, recipe)
        it.setItem(0, item("stone", 3))
        assertTrue(ContainerClicks.button(it, 0))
        it.setItem(1, item("stone_slab", 2))
    }

    fun `a stonecutter recipe with the same result empties the slot until the server sends one`() {
        val s = createSession()
        val menu = s.twins()
        assertTrue(ContainerClicks.button(menu, 1))
        assertEquals(menu.selected, 1)
        assertEquals(menu.filled(0..37), listOf(0 to "stone 3"))
        assertEquals(menu.recipes().size, 2)
        assertFalse(ContainerClicks.button(menu, 1))
        assertEquals(menu.selected, 1)
        assertNull(menu[1])

        menu.click(1, 0, Container.PICKUP)
        assertNull(menu.floating)
        assertEquals(menu.filled(0..37), listOf(0 to "stone 3"))
        menu.floating = s.item("stone_slab", 2)
        menu.setItem(0, s.item("stone", 2))
        assertEquals(menu.selected, 1)
        assertNull(menu[1])

        menu.setItem(1, s.item("stone_slab", 1))
        assertEquals(menu[1].text, "stone_slab 1")
        assertFalse(ContainerClicks.button(menu, 1))
        assertEquals(menu[1].text, "stone_slab 1")
    }

    private fun PlaySession.smithing(templates: Int = 5, base: Int = 1, additions: Int = 5, result: ItemStack = item("netherite_sword")) = SmithingMenu(this, ContainerTestUtil.menuType("smithing"), null, 6).apply {
        setItem(0, item("netherite_upgrade_smithing_template", templates))
        setItem(1, item("diamond_sword", base))
        setItem(2, item("netherite_ingot", additions))
        setItem(3, result)
    }

    private val smithed = listOf(0 to "netherite_upgrade_smithing_template 4", 2 to "netherite_ingot 4")
    private val smithable = listOf(0 to "netherite_upgrade_smithing_template 5", 1 to "diamond_sword 1", 2 to "netherite_ingot 5", 3 to "netherite_sword 1")

    fun `every smithing take uses one of each input`() {
        val s = createSession()
        for (button in 0..1) {
            val menu = s.smithing()
            menu.click(3, button, Container.PICKUP)
            assertEquals(menu.floating.text, "netherite_sword 1")
            assertEquals(menu.filled(0..3), smithed)
        }
        for (button in 0..1) {
            val session = createSession()
            val menu = session.smithing(base = 3)
            ContainerClicks.click(menu, 3, button, Container.THROW)
            assertNotNull(session.player.swing.active)
            assertEquals(menu.filled(0..39), listOf(smithed[0], 1 to "diamond_sword 2", smithed[1]))
        }
        for (button in listOf(0, Container.OFFHAND_BUTTON)) {
            val session = createSession()
            val menu = session.smithing()
            menu.click(3, button, Container.SWAP)
            assertEquals(session.player.items.inventory.getInventoryItem(button).text, "netherite_sword 1")
            assertEquals(menu.filled(0..3), smithed)
        }
        val shift = createSession().smithing(base = 3)
        shift.click(3, 0, Container.QUICK_MOVE)
        assertEquals(shift.filled(0..39), listOf(smithed[0], 1 to "diamond_sword 2", smithed[1], 39 to "netherite_sword 1"))
    }

    fun `a carried bundle takes the smithing result with the inputs`() {
        val s = createSession()
        val sounds = s.sounds()
        val menu = s.smithing()
        menu.floating = s.bundle()
        menu.click(3, 0, Container.PICKUP)
        assertEquals(s.contents(menu.floating), listOf("netherite_sword 1"))
        assertEquals(menu.filled(0..3), smithed)
        assertEquals(sounds.played, listOf(BundleClicks.INSERT))
    }

    fun `a refused smithing take uses nothing`() {
        val s = createSession()
        val swap = s.smithing()
        s.player.items.inventory.setInventoryItem(0, s.item("stone"))
        swap.click(3, 0, Container.SWAP)
        assertEquals(swap.filled(0..3), smithable)

        val carried = createSession().smithing()
        carried.floating = s.item("stone")
        carried.click(3, 0, Container.PICKUP)
        assertEquals(carried.filled(0..3), smithable)
        carried.floating = carried[3]
        carried.click(20, 0, Container.PICKUP_ALL)
        assertEquals(carried.filled(0..3), smithable)

        val full = createSession().smithing()
        for (slot in 4..39) full.setItem(slot, s.item("stone", 64))
        full.click(3, 0, Container.QUICK_MOVE)
        assertEquals(full.filled(0..3), smithable)
    }

    fun `a changed smithing input empties the result until its own slot packet`() {
        val s = createSession()
        val menu = s.smithing()
        menu.setItem(2, s.item("netherite_ingot", 3))
        assertNull(menu[3])
        menu.setItem(3, s.item("netherite_sword"))
        assertEquals(menu[3].text, "netherite_sword 1")
        menu.click(0, 0, Container.PICKUP)
        assertEquals(menu.filled(0..3), listOf(1 to "diamond_sword 1", 2 to "netherite_ingot 3"))
    }

    fun `a partly fitting smithing result loses the rest without a drop`() {
        val s = createSession()
        val menu = s.smithing(result = s.item("stone", 5))
        for (slot in 4..39) menu.setItem(slot, s.item("dirt", 64))
        menu.setItem(20, s.item("stone", 62))
        menu.click(3, 0, Container.QUICK_MOVE)
        assertEquals(menu[20].text, "stone 64")
        assertEquals(menu.filled(0..3), smithed)
        assertNull(s.player.swing.active)
    }

    private fun PlaySession.enchanted(name: String) = item(name, 1, ItemComponents(added = mapOf((if (name == "enchanted_book") ItemRules.STORED_ENCHANTMENTS else ItemRules.ENCHANTMENTS) to mapOf(0 to 1))))
    private fun PlaySession.damaged(damage: Int) = item("iron_sword", 1, ItemComponents(added = mapOf(ItemRules.DAMAGE to damage)))
    private fun PlaySession.grindstone(first: ItemStack? = damaged(200), second: ItemStack? = damaged(240)) = GrindstoneMenu(this, ContainerTestUtil.menuType("grindstone"), null, 7).apply {
        setItem(0, first)
        setItem(1, second)
    }

    fun `the grindstone computes its result when an input changes`() {
        val s = createSession()
        val menu = s.grindstone(second = null)
        assertNull(menu[2])
        menu.setItem(1, s.damaged(240))
        assertEquals(menu[2].text, "iron_sword 1")
        assertEquals(menu[2]!!.components.damage, 178)
        menu.click(0, 0, Container.PICKUP)
        assertNull(menu[2])
        assertEquals(s.grindstone(s.enchanted("stone"), s.enchanted("stone"))[2].text, "stone 2")
        assertEquals(s.grindstone(s.enchanted("enchanted_book"), null)[2].text, "book 1")
    }

    fun `every grindstone take empties both inputs`() {
        val s = createSession()
        val click = s.grindstone()
        click.click(2, 0, Container.PICKUP)
        assertEquals(click.floating.text, "iron_sword 1")
        assertEquals(click.filled(0..2), emptyList<Pair<Int, String?>>())
        for (button in 0..1) {
            val session = createSession()
            val menu = session.grindstone()
            ContainerClicks.click(menu, 2, button, Container.THROW)
            assertNotNull(session.player.swing.active)
            assertEquals(menu.filled(0..38), emptyList<Pair<Int, String?>>())
        }
        val shift = createSession().grindstone()
        shift.click(2, 0, Container.QUICK_MOVE)
        assertEquals(shift.filled(0..38), listOf(38 to "iron_sword 1"))
    }

    fun `a hotbar key takes the grindstone result into an empty slot only`() {
        val s = createSession()
        val menu = s.grindstone()
        menu.click(2, 0, Container.SWAP)
        assertEquals(s.player.items.inventory.getInventoryItem(0).text, "iron_sword 1")
        assertEquals(menu.filled(0..2), emptyList<Pair<Int, String?>>())

        val filled = s.grindstone()
        filled.click(2, 0, Container.SWAP)
        assertEquals(filled.filled(0..2), listOf(0 to "iron_sword 1", 1 to "iron_sword 1", 2 to "iron_sword 1"))
    }

    fun `a collect takes the grindstone result when all of it fits`() {
        val s = createSession()
        val menu = s.grindstone(s.enchanted("enchanted_book"), null)
        menu.floating = s.item("book")
        menu.click(20, 0, Container.PICKUP_ALL)
        assertEquals(menu.floating.text, "book 2")
        assertEquals(menu.filled(0..2), emptyList<Pair<Int, String?>>())

        val full = s.grindstone(s.enchanted("stone"), s.enchanted("stone"))
        full.floating = s.item("stone", 63)
        full.click(20, 0, Container.PICKUP_ALL)
        assertEquals(full.floating.text, "stone 63")
        assertEquals(full[2].text, "stone 2")
    }

    fun `a partly fitting grindstone result loses the rest without a drop`() {
        val s = createSession()
        val menu = s.grindstone(s.enchanted("stone"), s.enchanted("stone"))
        for (slot in 3..38) menu.setItem(slot, s.item("dirt", 64))
        menu.click(2, 0, Container.QUICK_MOVE)
        assertEquals(menu.filled(0..2), listOf(0 to "stone 1", 1 to "stone 1", 2 to "stone 2"))
        menu.setItem(20, s.item("stone", 63))
        menu.click(2, 0, Container.QUICK_MOVE)
        assertEquals(menu[20].text, "stone 64")
        assertEquals(menu.filled(0..2), emptyList<Pair<Int, String?>>())
        assertNull(s.player.swing.active)
    }

    fun `a carried bundle takes the whole grindstone result or nothing`() {
        val s = createSession()
        val sounds = s.sounds()
        val full = s.grindstone()
        full.floating = s.bundle(s.item("stone"))
        full.click(2, 0, Container.PICKUP)
        assertEquals(s.contents(full.floating), listOf("stone 1"))
        assertEquals(full.filled(0..2).size, 3)
        assertEquals(sounds.played, listOf(BundleClicks.INSERT_FAIL))

        sounds.played.clear()
        val empty = s.grindstone()
        empty.floating = s.bundle()
        empty.click(2, 0, Container.PICKUP)
        assertEquals(s.contents(empty.floating), listOf("iron_sword 1"))
        assertEquals(empty.filled(0..2), emptyList<Pair<Int, String?>>())
        assertEquals(sounds.played, listOf(BundleClicks.INSERT))
    }

    fun `a bundle on an empty result slot puts its stack back to the front`() {
        val s = createSession()
        val sounds = s.sounds()
        val menu = s.grindstone(null, null)
        val bundle = s.bundle(s.item("stone", 1), s.item("dirt", 2), s.item("cobblestone", 3))
        fun click(selection: Int, carried: ItemStack, button: Int = 1): List<String?> {
            menu.floating = carried
            menu.carriedBundleSelection = selection
            menu.click(2, button, Container.PICKUP)
            assertNull(menu[2])
            assertEquals(sounds.played, emptyList<ResourceLocation>())
            return s.contents(menu.floating)
        }
        assertEquals(click(-1, bundle), listOf("stone 1", "dirt 2", "cobblestone 3"))
        assertEquals(click(2, bundle), listOf("cobblestone 3", "stone 1", "dirt 2"))
        assertEquals(menu.carriedBundleSelection, -1)
        assertEquals(click(-1, bundle, 0), listOf("stone 1", "dirt 2", "cobblestone 3"))
        assertEquals(click(-1, s.bundle()), emptyList<String>())
        assertEquals(click(-1, s.bundle(s.item("shulker_box"), s.item("dirt", 2))), listOf("dirt 2"))
        assertEquals(click(-1, s.bundle(s.item("stone", 40), s.item("dirt", 40))), listOf("stone 24", "dirt 40"))
        assertEquals(click(-1, s.bundle(s.item("stone", 40), s.item("dirt", 64))), listOf("dirt 64"))
    }

    fun `picking a bundle up clears its selection`() {
        val s = createSession()
        val menu = s.grindstone(null, null)
        menu.setItem(5, s.bundle(s.item("stone", 1), s.item("dirt", 2)).apply { bundleSelectedIndex = 1 })
        menu.bundleSelection[5] = 1
        menu.click(5, 0, Container.PICKUP)
        assertEquals(menu.floating!!.bundleSelectedIndex, -1)
        assertEquals(menu.bundleSelection, emptyMap<Int, Int>())
        menu.click(2, 1, Container.PICKUP)
        assertEquals(s.contents(menu.floating), listOf("stone 1", "dirt 2"))
    }

    private fun PlaySession.loom(dyes: Int = 2) = LoomMenu(this, ContainerTestUtil.menuType("loom"), null, 4).apply {
        setItem(2, item("flower_banner_pattern", 1, ItemComponents(added = mapOf(ItemRules.PROVIDES_BANNER_PATTERNS to Codecs.IdSet(null, intArrayOf(0, 1, 2))))))
        setItem(0, item("white_banner", 3))
        setItem(1, item("red_dye", dyes, ItemComponents(added = mapOf(ItemRules.DYE to 14))))
        assertTrue(clickButton(1))
        assertEquals(this[3].text, "white_banner 1")
    }

    private fun LoomMenu.assertInputs(banners: Int, dyes: Int) {
        assertEquals(this[0]?.count ?: 0, banners)
        assertEquals(this[1]?.count ?: 0, dyes)
        assertNotNull(this[2])
        assertEquals(this[3].text, if (banners > 0 && dyes > 0) "white_banner 1" else null)
        assertEquals(selected, if (banners > 0 && dyes > 0) 1 else -1)
    }

    fun `the loom repeats a shift click until an input runs out or the result does not fit`() {
        val s = createSession()
        val menu = s.loom()
        menu.click(3, 0, Container.QUICK_MOVE)
        assertEquals(menu.filled(4..39), listOf(39 to "white_banner 2"))
        menu.assertInputs(1, 0)

        val full = s.loom()
        for (slot in 4..39) full.setItem(slot, s.item("stone", 64))
        full.click(3, 0, Container.QUICK_MOVE)
        full.assertInputs(3, 2)
        full.setItem(20, full[3]!!.with(count = 15))
        full.click(3, 0, Container.QUICK_MOVE)
        assertEquals(full[20].text, "white_banner 16")
        full.assertInputs(2, 1)
    }

    fun `the loom drops with control until an input runs out, else once`() {
        for ((button, drops) in listOf(1 to 2, 0 to 1)) {
            val s = createSession()
            val menu = s.loom()
            val swing = s.player.swing
            menu.click(3, button, Container.THROW)
            assertNotNull(swing.active)
            menu.assertInputs(3 - drops, 2 - drops)
        }
    }

    fun `other loom takes happen once`() {
        val s = createSession()
        val sounds = s.sounds()
        val click = s.loom()
        click.click(3, 0, Container.PICKUP)
        assertEquals(click.floating.text, "white_banner 1")
        click.assertInputs(2, 1)
        assertEquals(sounds.played, emptyList<ResourceLocation>())

        val bundle = s.loom().apply { floating = s.bundle() }
        bundle.click(3, 0, Container.PICKUP)
        assertEquals(s.contents(bundle.floating), listOf("white_banner 1"))
        bundle.assertInputs(2, 1)

        val swap = s.loom()
        swap.click(3, 0, Container.SWAP)
        assertEquals(s.player.items.inventory.getInventoryItem(0).text, "white_banner 1")
        swap.assertInputs(2, 1)

        s.player.testInfiniteMaterials(true)
        val clone = s.loom()
        clone.click(3, 2, Container.CLONE)
        assertEquals(clone.floating.text, "white_banner 16")
        clone.assertInputs(3, 2)
    }

    fun `a collect takes the loom result up to twice`() {
        for ((dyes, carried, expected) in listOf(Triple(2, 1, Triple(3, 1, 0)), Triple(2, 15, Triple(16, 2, 1)), Triple(1, 1, Triple(2, 2, 0)))) {
            val menu = createSession().loom(dyes)
            menu.floating = menu[3]!!.with(count = carried)
            menu.click(20, 0, Container.PICKUP_ALL)
            assertEquals(menu.floating?.count, expected.first)
            menu.assertInputs(expected.second, expected.third)
        }
        val menu = createSession().loom()
        menu.floating = menu[3]
        menu.click(3, 0, Container.PICKUP_ALL)
        assertEquals(menu.floating?.count, 1)
        menu.assertInputs(3, 2)
    }

    fun `a full throttle blocks the drop key in every menu but not a click outside`() {
        val s = createSession()
        val menu = s.crafting()
        val sync = s.player.items.creative.sync
        sync.throttle = CreativeInventorySync.DROP_LIMIT
        for (button in 0..1) {
            ContainerClicks.click(menu, 0, button, Container.THROW)
            menu.assertKept()
            assertNull(s.player.swing.active)
            assertTrue(s.test().take() is ContainerClickC2SP)
        }
        menu.floating = s.item("stone", 5)
        menu.click(Container.OUTSIDE, 0, Container.PICKUP)
        assertNull(menu.floating)
        assertNotNull(s.player.swing.active)
        sync.throttle = CreativeInventorySync.DROP_LIMIT - 1
        menu.click(0, 0, Container.THROW)
        menu.assertCrafted()
    }
}
