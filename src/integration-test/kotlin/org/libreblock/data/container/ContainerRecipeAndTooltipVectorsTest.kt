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

package org.libreblock.data.container

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.CraftingMenu
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.gui.rendering.gui.gui.screen.container.BundleSlotScroll
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerFormulas
import org.libreblock.gui.rendering.gui.gui.screen.container.Draw
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips.tr
import org.libreblock.gui.rendering.gui.gui.screen.container.RecipeBookPanel
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.test
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP
import org.libreblock.protocol.packets.c2s.play.recipe.RecipeBookC2SP
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.play.CompositeSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.EmptySlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ItemSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ItemStackSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.ShapelessRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.SlotDisplay
import org.libreblock.protocol.versions.Versions
import org.libreblock.recipes.book.GhostRecipe
import org.libreblock.recipes.book.RecipeBookCategories
import org.libreblock.recipes.book.RecipeBookEntry
import org.libreblock.recipes.book.RecipeBookMenu
import org.libreblock.recipes.book.RecipeBookTypes
import org.libreblock.recipes.book.RecipeBookWidget
import org.libreblock.recipes.book.SlotDisplayResolver
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.testEntryGamemode
import org.testng.Assert.*
import org.testng.annotations.Test

/** Integration tests encoding the recipe book, item tooltip and bundle vectors of spec inventory/containers. */
@Test(groups = ["container"])
class ContainerRecipeAndTooltipVectorsTest {

    private class Sounds : AbstractAudioPlayer {
        data class Played(val sound: ResourceLocation, val volume: Float, val pitch: Float)

        val played = mutableListOf<Played>()

        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) {
            played += Played(sound, volume, pitch)
        }

        override fun stopAll() = Unit
        override fun stop(sound: ResourceLocation) = Unit
    }

    /** Renders a key as its path and its arguments, or as a fixed text from [names] (keyed by the full key). */
    private class Keys(private val names: Map<String, String>) : Translator {
        override fun template(key: ResourceLocation?) = names[key.toString()]

        override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? {
            if (key == null) return null
            names[key.toString()]?.let { return TextComponent(it) }
            if (data.isEmpty()) return TextComponent(key.path)
            return TextComponent(key.path + data.joinToString(",", "(", ")") { (it as? ChatComponent)?.message ?: it.toString() })
        }
    }

    private fun session(): PlaySession {
        val s = createSession()
        val stone = s.registries.item[minecraft("stone")]!!
        s.language = Keys(mapOf("${stone.translationKey}" to "Stone", "${minecraft("item.minecraft.bundle.empty.description")}" to "Can hold a mixed stack of items"))
        return s
    }

    private fun PlaySession.item(name: String, count: Int = 1, components: ItemComponents = ItemComponents.EMPTY): ItemStack {
        val item = registries.item[minecraft(name)]!!
        return ItemStack(item, count = count, components = components)
    }

    private fun PlaySession.itemId(name: String) = registries.item.getId(registries.item[minecraft(name)]!!)

    private fun PlaySession.wireHex(packet: PlayC2SPacket): String {
        val type = DefaultPackets.C2S[ProtocolStates.PLAY]!![packet::class]
        val id = Versions["26.4"]!!.c2s[ProtocolStates.PLAY, type]
        val buf = PlayOutByteBuffer(this)
        buf.writeVarInt(id)
        packet.write(buf)
        return buf.toArray().joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
    }

    private fun PlaySession.takeHex(): String {
        val packet = test().take() as? PlayC2SPacket ?: throw AssertionError("Expected a PlayC2SPacket, got null")
        return wireHex(packet)
    }

    private fun PlaySession.drain() {
        while (test().take() != null) Unit
    }

    private fun PlaySession.sounds() = Sounds().also { world.audio = it }

    private fun crafting(s: PlaySession): CraftingMenu {
        val menu = CraftingMenu(s, ContainerTestUtil.menuType("crafting"), null, 1)
        s.player.items.containers[1] = menu
        return menu
    }

    /** A crafting book at width [width] (panel at (100, 40) when wide), holding [entries], clicking through the world audio as the screen does. */
    private fun book(s: PlaySession, menu: Container = crafting(s), width: Int = 520, entries: List<RecipeBookEntry> = emptyList()): RecipeBookWidget {
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        s.player.recipeBook.add(entries.map { Pair(it, 0) }, replace = true)
        val anchor = if (menu is CraftingMenu) RecipeBookWidget.ToggleAnchor.CRAFTING else RecipeBookWidget.ToggleAnchor.INVENTORY
        return RecipeBookWidget(s, menu, RecipeBookMenu.of(menu)!!, anchor) { s.world.audio?.play2D(RecipeBookPanel.BUTTON_CLICK) }.apply { layout(width, 246) }
    }

    /** Replaces the book's entries and lists them. */
    private fun RecipeBookWidget.set(vararg entries: RecipeBookEntry) {
        book.add(entries.map { Pair(it, 0) }, replace = true)
        tick()
    }

    private fun recipe(id: Int, result: SlotDisplay, requirements: List<Set<Item>>? = emptyList(), group: Int? = null) = RecipeBookEntry(id, ShapelessRecipeDisplay(emptyList(), result, EmptySlotDisplay), group, RecipeBookCategories.CRAFTING_BUILDING_BLOCKS, requirements)

    private fun RecipeBookWidget.results(s: PlaySession): (RecipeBookEntry) -> List<ItemStack?> {
        val resolver = SlotDisplayResolver(s)
        return { resolver.resolve(it.display.result) }
    }

    private fun color(line: ChatComponent) = (line as TextComponent).color

    fun `recipe card press and cycle vectors 655 656 697 698`() {
        val s = session()
        val stone = s.itemId("stone")
        val widget = book(s, entries = listOf(recipe(7, ItemSlotDisplay(stone))))
        assertEquals(listOf(widget.panelX, widget.panelY), listOf(PX, PY))
        // Vectors 655, 656: the card press sends place recipe with the window, the display id and Shift
        widget.pressButton(widget.buttonAt(PAGE_X + 5, PAGE_Y + 5), shift = false)
        assertEquals(s.takeHex(), "27 01 07 00")
        widget.pressButton(widget.buttonAt(PAGE_X + 5, PAGE_Y + 5), shift = true)
        assertEquals(s.takeHex(), "27 01 07 01")
        s.assertNoPacket()

        // Vector 697: entry 0 results [A], entry 1 results [B, C]; clock 0, 30, 60, 90 show A, B, A, C and place entry 0, 1, 0, 1
        widget.set(
            recipe(10, ItemSlotDisplay(s.itemId("stone")), group = 1),
            recipe(11, CompositeSlotDisplay(listOf(ItemSlotDisplay(s.itemId("granite")), ItemSlotDisplay(s.itemId("diorite")))), group = 1),
        )
        val collection = widget.buttons.single()
        for ((clock, shown, placed) in listOf(Triple(0.0, "stone", "0A"), Triple(30.0, "granite", "0B"), Triple(60.0, "stone", "0A"), Triple(90.0, "diorite", "0B"))) {
            widget.clock = clock
            assertEquals(widget.displayed(collection, widget.results(s))!!.item.identifier, minecraft(shown))
            widget.pressButton(widget.buttonAt(PAGE_X, PAGE_Y), shift = false)
            assertEquals(s.takeHex(), "27 01 $placed 00")
        }

        // Vector 698: clock 89.5 with Control held for 40 ticks stays 89.5 (index 2, A shown)
        widget.clock = 89.5
        repeat(40) { widget.frame(1.0f, control = true) }
        assertEquals(widget.clock, 89.5, 0.0)
        assertEquals(widget.cycle, 2)
        assertEquals(widget.displayed(collection, widget.results(s))!!.item.identifier, minecraft("stone"))
        widget.frame(0.5f, control = false)
        assertEquals(widget.cycle, 3)
        assertEquals(widget.displayed(collection, widget.results(s))!!.item.identifier, minecraft("diorite"))
    }

    fun `repeat recipe key vectors 684 685 686`() {
        val s = session()
        val sounds = s.sounds()
        val inv = s.player.items.inventory
        val stone = s.itemId("stone")
        val r7 = recipe(7, ItemSlotDisplay(stone), listOf(setOf(s.item("stone").item)))
        val widget = book(s, entries = listOf(r7))
        // Vector 686: no place request yet: the key is not taken
        assertFalse(widget.pressRepeat(shift = false))
        s.assertNoPacket()
        assertTrue(sounds.played.isEmpty())

        // Vector 684: last request recipe 7, craftable: click sound then `27 01 07 00`; with Shift `27 01 07 01`
        inv.setItem(36, s.item("stone"))
        widget.tick()
        assertTrue(widget.buttons.single().isCraftable(r7))
        widget.pressButton(0, shift = false)
        assertEquals(s.takeHex(), "27 01 07 00")
        sounds.played.clear()
        assertTrue(widget.pressRepeat(shift = false))
        assertEquals(sounds.played.map { it.sound }, listOf(RecipeBookPanel.BUTTON_CLICK))
        assertEquals(s.takeHex(), "27 01 07 00")
        assertTrue(widget.pressRepeat(shift = true))
        assertEquals(s.takeHex(), "27 01 07 01")
        s.assertNoPacket()

        // Vector 685: recipe 7 is the last placed recipe and is not craftable: click sound only, nothing sent
        inv.setItem(36, null)
        widget.tick()
        assertFalse(widget.buttons.single().isCraftable(r7))
        sounds.played.clear()
        assertTrue(widget.pressRepeat(shift = false))
        assertEquals(sounds.played.map { it.sound }, listOf(RecipeBookPanel.BUTTON_CLICK))
        s.assertNoPacket()
        // Clicking a crafting slot forgets the last placed recipe but not the repeat request
        widget.slotClicked(1)
        assertTrue(widget.pressRepeat(shift = false))
        assertEquals(s.takeHex(), "27 01 07 00")
    }

    fun `escape on a recipe book screen vectors 687 688 689`() {
        val s = session()
        val menu = crafting(s)
        s.player.items.opened = menu
        val stone = s.itemId("stone")
        val entries = (1..5).map { recipe(20 + it, ItemSlotDisplay(stone), group = 2) }
        // Vector 687: width 400, overlay open: Escape only closes the overlay
        val widget = book(s, menu, width = 400, entries = entries)
        widget.openOverlay(0, widget.buttonX(0), widget.buttonY(0))
        assertNotNull(widget.overlay)
        assertTrue(widget.escape())
        assertNull(widget.overlay)
        assertTrue(widget.visible)
        s.assertNoPacket()

        // Vector 688: width 300 (narrow), no overlay: the book hides with the settings packet, no close packet
        widget.layout(300, 246)
        assertTrue(widget.escape())
        assertFalse(widget.visible)
        val settings = s.test().take() as RecipeBookC2SP
        assertEquals(settings.book, RecipeBookC2SP.RecipeBooks.CRAFTING)
        assertFalse(settings.bookOpen)
        assertFalse(settings.filterActive)
        s.assertNoPacket()

        // Vector 689: width 400, search focused (not an input of the decision), no overlay: the screen closes with `13 01`
        val wide = book(s, menu, width = 400, entries = entries)
        wide.searchFocused = true
        assertFalse(wide.escape())
        assertTrue(wide.visible)
        s.assertNoPacket()
        menu.close()
        assertEquals(s.takeHex(), "13 01")
        // Hidden book or spectator: Escape always closes
        val narrow = book(s, menu, width = 300, entries = entries)
        narrow.openOverlay(0, narrow.buttonX(0), narrow.buttonY(0))
        s.player.testEntryGamemode(Gamemodes.SPECTATOR)
        assertFalse(narrow.escape())
        s.player.testEntryGamemode(Gamemodes.SURVIVAL)
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, false)
        narrow.tick()
        s.drain()
        assertFalse(narrow.escape())
    }

    fun `recipe overlay geometry and presses vectors 699 to 704`() {
        val s = session()
        val sounds = s.sounds()
        val stone = s.itemId("stone")
        val missing = listOf(setOf(s.item("stone").item))
        fun entry(id: Int, craftable: Boolean, group: Int? = 1) = recipe(id, ItemSlotDisplay(stone), if (craftable) emptyList() else missing, group)

        // Vector 699: opener at column 0, row 0; 5 entries, 3 craftable
        val widget = book(s, entries = listOf(entry(1, false), entry(2, true), entry(3, false), entry(4, true), entry(5, true)))
        widget.openOverlay(widget.buttonAt(PX + 11, PY + 31), PX + 11, PY + 31)
        assertEquals(sounds.played.map { it.sound }, listOf(RecipeBookPanel.BUTTON_CLICK))
        val overlay = widget.overlay!!
        assertEquals(listOf(overlay.columns, overlay.rows, overlay.width, overlay.height), listOf(4, 2, 108, 58))
        assertEquals(listOf(overlay.x, overlay.y), listOf(PX + 11, PY + 31))
        assertEquals(overlay.entries.map { it.id }, listOf(2, 4, 5, 1, 3))
        assertEquals(listOf(overlay.buttonX(4), overlay.buttonY(4)), listOf(PX + 15, PY + 61))
        assertEquals(RecipeBookWidget.overlaySprite(RecipeBookTypes.CRAFTING, overlay.collection.isCraftable(overlay.entries[4]), false), "recipe_book/crafting_overlay_disabled")
        assertEquals(RecipeBookWidget.overlaySprite(RecipeBookTypes.CRAFTING, overlay.collection.isCraftable(overlay.entries[0]), false), "recipe_book/crafting_overlay")
        s.assertNoPacket()

        // Vector 703: right press on an overlay button closes it; nothing is placed
        widget.pressOverlayAt(overlay.at(overlay.buttonX(0), overlay.buttonY(0)), left = false, shift = false)
        assertNull(widget.overlay)
        s.assertNoPacket()
        // ... and so does a left press off every overlay button
        widget.openOverlay(0, PX + 11, PY + 31)
        widget.pressOverlayAt(widget.overlay!!.at(PX + 300, PY + 300), left = true, shift = false)
        assertNull(widget.overlay)
        s.assertNoPacket()

        // Vector 700: opener at column 4, row 3 (px + 111, py + 106), 6 entries
        widget.set(*((1..19).map { entry(it, true, group = null) } + (40..45).map { entry(it, true, group = 3) }).toTypedArray())
        assertEquals(widget.buttons.size, 20)
        assertEquals(widget.buttonAt(PX + 111, PY + 106), 19)
        widget.openOverlay(19, PX + 111, PY + 106)
        assertEquals(listOf(widget.overlay!!.columns, widget.overlay!!.rows), listOf(4, 2))
        assertEquals(listOf(widget.overlay!!.x, widget.overlay!!.y), listOf(PX + 36, PY + 81))
        assertEquals(listOf(widget.overlay!!.buttonX(5), widget.overlay!!.buttonY(5)), listOf(PX + 65, PY + 111))
        widget.closeOverlay()

        // Vector 701: 17 shown entries: 5 columns, 4 rows, 133 x 108
        widget.set(*(21..37).map { entry(it, true) }.toTypedArray())
        widget.openOverlay(0, PAGE_X, PAGE_Y)
        assertEquals(widget.overlay!!.let { listOf(it.columns, it.rows, it.width, it.height) }, listOf(5, 4, 133, 108))
        widget.closeOverlay()

        // Vector 702: one shown entry: a right press opens nothing and plays no sound
        sounds.played.clear()
        widget.set(entry(40, true, group = null))
        widget.openOverlay(0, PAGE_X, PAGE_Y)
        assertNull(widget.overlay)
        assertTrue(sounds.played.isEmpty())
        s.assertNoPacket()

        // Vector 704: Shift + left press on the overlay button of display 9 places `27 01 09 01`; overlay and book stay open
        widget.set(entry(9, true), entry(8, true))
        widget.openOverlay(0, PAGE_X, PAGE_Y)
        val nine = widget.overlay!!.entries.indexOfFirst { it.id == 9 }
        widget.pressOverlayAt(widget.overlay!!.at(widget.overlay!!.buttonX(nine) + 2, widget.overlay!!.buttonY(nine) + 2), left = true, shift = true)
        assertEquals(s.takeHex(), "27 01 09 01")
        assertNotNull(widget.overlay)
        assertTrue(widget.visible)
        s.assertNoPacket()
    }

    fun `recipe card tooltip vectors 705 706`() {
        val s = session()
        val stone = s.itemId("stone")
        // Vector 705: displayed stack empty, several entries: no tooltip
        val widget = book(s, entries = listOf(recipe(30, EmptySlotDisplay, group = 1), recipe(31, EmptySlotDisplay, group = 1)))
        assertNull(widget.card(widget.buttons.single(), hovered = true, widget.results(s)))
        // Vector 706: several entries, hovered (and focused): last line gui.recipebook.moreRecipes
        widget.set(recipe(32, ItemSlotDisplay(stone), group = 1), recipe(33, ItemSlotDisplay(stone), group = 1))
        val several = widget.buttons.single()
        val (stack, more) = widget.card(several, hovered = true, widget.results(s))!!
        val lines = ContainerTooltips.buildLines(s, stack, trailingLines = listOf(s.language.tr(more!!)))
        assertEquals(lines.first().message, "Stone")
        assertEquals(lines.last().message, "gui.recipebook.moreRecipes")
        assertEquals(widget.card(several, hovered = false, widget.results(s))!!.second, "gui.recipebook.moreRecipes.keyboard")
        widget.set(recipe(34, ItemSlotDisplay(stone)))
        assertNull(widget.card(widget.buttons.single(), hovered = true, widget.results(s))!!.second)
    }

    fun `ghost recipe fills and tooltip vectors 707 708 709`() {
        val s = session()
        val menu = crafting(s)
        val widget = book(s, menu)
        val planks = ItemStackSlotDisplay(ItemStackTemplate(s.itemId("oak_planks"), 4, ItemComponents.EMPTY))
        fun position(container: Container, left: Int, top: Int): (Int) -> Pair<Int, Int>? = { slot -> container.slots.getOrNull(slot)?.let { Pair(left + it.x, top + it.y) } }
        // Vector 707: crafting table at (100, 50), result slot 0 at (124, 35): 24 x 24 red fill, item, white 16 x 16 fill, count
        assertEquals(listOf(menu.slots[0].x, menu.slots[0].y), listOf(124, 35))
        s.player.recipeBook.ghost = GhostRecipe.of(s, menu, ShapelessRecipeDisplay(listOf(ItemSlotDisplay(s.itemId("oak_log"))), planks, EmptySlotDisplay))
        val draws = widget.ghostDraws(largeResult = true, position(menu, 100, 50))
        val result = draws.single { it.slot == 0 }
        assertEquals(result.under, listOf(220, 81, 244, 105))
        assertEquals(listOf(result.x, result.y), listOf(224, 85))
        assertEquals(result.over, listOf(224, 85, 240, 101))
        assertTrue(result.result)
        assertEquals(result.stack!!.count, 4)
        val ingredient = draws.single { it.slot == 1 }
        assertFalse(ingredient.result)
        assertEquals(ingredient.under, ingredient.over)
        assertEquals(RecipeBookWidget.GHOST_UNDER, 0x30FF0000)
        assertEquals(RecipeBookWidget.GHOST_OVER, 0x30FFFFFF)

        // Vector 708: player inventory at (100, 50), result slot 0 at (154, 28): the red fill is 16 x 16
        val inv = s.player.items.inventory
        assertEquals(listOf(inv.slots[0].x, inv.slots[0].y), listOf(154, 28))
        val invBook = book(s, inv)
        s.player.recipeBook.ghost = GhostRecipe.of(s, inv, ShapelessRecipeDisplay(listOf(ItemSlotDisplay(s.itemId("oak_log"))), planks, EmptySlotDisplay))
        assertEquals(invBook.ghostDraws(largeResult = false, position(inv, 100, 50)).single { it.slot == 0 }.under, listOf(254, 78, 270, 94))

        // Vector 709: empty grid slot with ghost [oak planks, spruce planks], cycle index 3: spruce planks (3 mod 2 = 1)
        val choice = CompositeSlotDisplay(listOf(ItemSlotDisplay(s.itemId("oak_planks")), ItemSlotDisplay(s.itemId("spruce_planks"))))
        s.player.recipeBook.ghost = GhostRecipe.of(s, menu, ShapelessRecipeDisplay(listOf(choice), planks, EmptySlotDisplay))
        widget.clock = 90.0
        assertEquals(widget.cycle, 3)
        assertNull(menu[1])
        val ghost = widget.ghostStack(1)!!
        assertEquals(ghost.item.identifier, minecraft("spruce_planks"))
        assertEquals(ContainerTooltips.buildLines(s, ghost).first().message, ContainerTooltips.buildLines(s, s.item("spruce_planks")).first().message)
    }

    fun `container rarity and attribute tooltip lines vectors 724 to 729`() {
        val s = session()
        // Vector 724: six stacks: five item_count lines, then one italic more_items line with 1
        val box = s.item("shulker_box", 1, ItemComponents(added = mapOf(ContainerTooltips.CONTAINER to List(6) { s.item("stone") })))
        val boxLines = ContainerTooltips.buildLines(s, box)
        assertEquals(boxLines.subList(1, 6).map { it.message }, List(5) { "container.shulkerBox.itemCount(1,Stone)" })
        assertEquals(boxLines[6].message, "container.shulkerBox.more(1)")
        assertTrue(FormattingCodes.ITALIC in (boxLines[6] as TextComponent).formatting)
        assertEquals(boxLines.size, 7)

        // Vectors 725 to 728: name line colours
        fun nameColor(components: Map<ResourceLocation, Any?>) = color(ContainerTooltips.buildLines(s, s.item("stone", 1, ItemComponents(added = components))).first())
        assertEquals(nameColor(mapOf(ItemRules.ENCHANTMENTS to mapOf(0 to 1))), ChatColors.AQUA)
        assertEquals(nameColor(mapOf(ContainerTooltips.RARITY to 2, ItemRules.ENCHANTMENTS to mapOf(0 to 1))), ChatColors.LIGHT_PURPLE)
        assertEquals(nameColor(mapOf(ContainerTooltips.RARITY to 3, ItemRules.ENCHANTMENTS to mapOf(0 to 1))), ChatColors.LIGHT_PURPLE)
        assertEquals(nameColor(mapOf(ContainerTooltips.RARITY to 1, ItemRules.STORED_ENCHANTMENTS to mapOf(0 to 1))), ChatColors.YELLOW)

        // Vector 729: head modifier listed first, mainhand second: mainhand group comes first
        val head = mapOf("slot" to "head", "amount" to 2.0, "type" to "minecraft:armor")
        val main = mapOf("slot" to "mainhand", "amount" to 5.0, "type" to "minecraft:attack_damage")
        val item = s.item("stone", 1, ItemComponents(added = mapOf(ContainerTooltips.ATTRIBUTE_MODIFIERS to listOf(head, main))))
        val lines = ContainerTooltips.buildLines(s, item)
        val headLine = ContainerTooltips.modifierLine(s.language, head)!!.message
        val mainLine = ContainerTooltips.modifierLine(s.language, main)!!.message
        assertEquals(headLine, "attribute.modifier.plus.0(2,attribute.name.armor)")
        assertEquals(mainLine, "attribute.modifier.plus.0(5,attribute.name.attack_damage)")
        assertEquals(lines.drop(1).map { it.message }, listOf("", "item.modifiers.mainhand", mainLine, "", "item.modifiers.head", headLine))
        assertEquals(color(lines[2]), ChatColors.GRAY)
        assertEquals(color(lines[5]), ChatColors.GRAY)
    }

    fun `container tooltips run every component provider`() {
        val s = session()
        // item/client-behavior 44.2 and 46.9: the shield name follows its base colour; a written book lists author and generation after its title
        val shield = s.item("shield", 1, ItemComponents(added = mapOf(minecraft("base_color") to 11)))
        assertEquals(ContainerTooltips.buildLines(s, shield).map { it.message }, listOf("item.minecraft.shield.blue"))
        val book = s.item("written_book", 1, ItemComponents(added = mapOf(ContainerTooltips.WRITTEN_BOOK_CONTENT to mapOf("title" to mapOf("raw" to "T"), "author" to "A", "generation" to 1, "pages" to emptyList<Any>()))))
        val lines = ContainerTooltips.buildLines(s, book, extraLines = listOf(TextComponent("x")), trailingLines = listOf(TextComponent("y")))
        assertEquals(lines.map { it.message }, listOf("T", "x", "book.byAuthor(A)", "book.generation.1", "y"))
        assertEquals(color(lines[2]), ChatColors.GRAY)
        assertEquals(color(lines[3]), ChatColors.GRAY)
    }

    fun `bundle preview and advanced tooltip vectors 732 to 735 and 741`() {
        val s = session()
        val measure = { c: ChatComponent -> c.message.length * 6 }
        // Vector 732: weight exactly 1: full sprite, 94-pixel fill, item.minecraft.bundle.full
        val full = ContainerTooltips.bundlePreview(s, s.item("bundle", 1, ItemComponents(added = mapOf(ItemRules.BUNDLE_CONTENTS to listOf(s.item("stone", 64))))))!!
        assertEquals(full.fillSprite, "container/bundle/bundle_progressbar_full")
        assertEquals(full.fillWidth, 94)
        assertEquals(full.barKey, "item.minecraft.bundle.full")
        // The fill uses its nine-slice sprite at 94 pixels, inside the 96 x 13 border.
        assertEquals(ContainerTooltips.bundleBar(full, 10, 20), listOf(
            Draw.Sprite("container/bundle/bundle_progressbar_full", 11, 20, 94, 13),
            Draw.Sprite("container/bundle/bundle_progressbar_border", 10, 20, 96, 13),
        ))
        // Vector 733: no contents: description wrapped to 96 pixels and item.minecraft.bundle.empty
        val empty = ContainerTooltips.bundlePreview(s, s.item("bundle", 1, ItemComponents(added = mapOf(ItemRules.BUNDLE_CONTENTS to emptyList<ItemStack>()))))!!
        assertEquals(empty.barKey, "item.minecraft.bundle.empty")
        val description = ContainerTooltips.emptyDescription(s, measure)
        assertEquals(description.map { it.message }, listOf("Can hold a mixed", "stack of items"))
        assertTrue(description.all { measure(it) <= 96 && color(it) == ChatColors.GRAY })

        // Vector 734: stone with no added components, advanced: "Stone", dark-gray id, dark-gray item.components with the default count
        val defaults = s.registries.item[minecraft("stone")]!!.defaults.size
        assertTrue(defaults > 0)
        val stoneLines = ContainerTooltips.buildLines(s, s.item("stone"), advanced = true)
        assertEquals(stoneLines.map { it.message }, listOf("Stone", "minecraft:stone", "item.components($defaults)"))
        assertEquals(color(stoneLines[1]), ChatColors.DARK_GRAY)
        assertEquals(color(stoneLines[2]), ChatColors.DARK_GRAY)

        // Vector 735: max damage 250, damage 10: item.durability 240/250 in the default colour, directly before the registry id
        val damaged = s.item("stone", 1, ItemComponents(added = mapOf(ItemRules.MAX_DAMAGE to 250, ContainerTooltips.DAMAGE to 10)))
        val damagedLines = ContainerTooltips.buildLines(s, damaged, advanced = true)
        val idIndex = damagedLines.indexOfFirst { it.message == "minecraft:stone" }
        assertEquals(damagedLines[idIndex - 1].message, "item.durability(240,250)")
        assertNull(color(damagedLines[idIndex - 1]))

        // Vector 741: a 200-pixel bundle title wraps to 2 lines with split-lines on; the preview follows the gap after them
        val wide = { c: ChatComponent -> c.message.length * 10 }
        val contents = ItemRules.BUNDLE_CONTENTS to listOf(s.item("stone"))
        val name = ContainerTooltips.CUSTOM_NAME to "aaaaaaaaaa bbbbbbbbb"
        val split = s.item("bundle", 1, ItemComponents(added = mapOf(contents, name)))
        assertNotNull(ContainerTooltips.bundlePreview(s, split))
        assertTrue(ContainerTooltips.splitLines(s, split))
        val (title, body) = ContainerTooltips.splitTitle(ContainerTooltips.buildLines(s, split), true, wide)
        assertEquals(title.map { it.message }, listOf("aaaaaaaaaa", "bbbbbbbbb"))
        assertEquals(ContainerTooltips.imageY(0, title.size, title.size + 1 + body.size), 22)
        val flat = s.item("bundle", 1, ItemComponents(added = mapOf(contents, name, ContainerTooltips.TOOLTIP_DISPLAY to mapOf("split_lines" to false))))
        assertFalse(ContainerTooltips.splitLines(s, flat))
        val (flatTitle, flatBody) = ContainerTooltips.splitTitle(ContainerTooltips.buildLines(s, flat), false, wide)
        assertEquals(flatTitle.map { it.message }, listOf("aaaaaaaaaa bbbbbbbbb"))
        assertEquals(ContainerTooltips.imageY(0, flatTitle.size, flatTitle.size + 1 + flatBody.size), 12)
    }

    fun `only non-empty bees weigh a whole item in a bundle`() {
        val s = session()
        val bee = mapOf("entity_data" to mapOf("id" to "minecraft:bee"), "ticks_in_hive" to 0, "min_ticks_in_hive" to 600)
        val empty = s.item("stone", 2, ItemComponents(added = mapOf(ItemRules.BEES to emptyList<Any>())))
        val full = s.item("stone", 1, ItemComponents(added = mapOf(ItemRules.BEES to listOf(bee))))
        assertEquals(ItemRules.unitWeight(s, empty), ItemRules.Fraction(1, 64))
        assertEquals(ItemRules.unitWeight(s, full), ItemRules.Fraction(1, 1))
        assertEquals(ItemRules.bundleSpace(s, listOf(s.item("stone", 63)), empty), 1)
    }

    fun `bundle slot scroll packets vectors 743 to 751`() {
        val s = session()
        val bundleItem = s.registries.item[minecraft("bundle")]!!
        s.tags = TagManager(mapOf(MinecraftTagTypes.ITEM to TagList(mapOf(ContainerClicks.BUNDLES to Tag<RegistryItem>(setOf(bundleItem))))))
        val inv = s.player.items.inventory
        inv.setItem(36, s.item("bundle", 1, ItemComponents(added = mapOf(ItemRules.BUNDLE_CONTENTS to listOf(s.item("stone"), s.item("granite"), s.item("diorite"))))))
        val slot = inv.slots[36]
        fun scroll(selected: Int, vararg events: Pair<Double, Double>): Int {
            if (selected < 0) inv.bundleSelection -= 36 else inv.bundleSelection[36] = selected
            val tracker = ContainerFormulas.BundleScroll()
            for ((dx, dy) in events) assertTrue(BundleSlotScroll.scroll(inv, slot, tracker, dx, dy))
            return inv.bundleSelection[36] ?: -1
        }
        assertEquals(scroll(0, 0.0 to -1.0), 1) // 743
        assertEquals(s.takeHex(), "03 24 01")
        assertEquals(scroll(-1, 0.0 to -1.0), 0) // 744
        assertEquals(s.takeHex(), "03 24 00")
        assertEquals(scroll(-1, 0.0 to 1.0), 2) // 745
        assertEquals(s.takeHex(), "03 24 02")
        assertEquals(scroll(0, 0.0 to 1.0), 2) // 746
        assertEquals(s.takeHex(), "03 24 02")
        assertEquals(scroll(2, 0.0 to -1.0), 0) // 747
        assertEquals(s.takeHex(), "03 24 00")
        assertEquals(scroll(0, 0.0 to -3.0), 1) // 748
        assertEquals(s.takeHex(), "03 24 01")
        s.assertNoPacket()
        // Vector 749: -0.5 is taken without a packet, the second -0.5 reaches a notch
        inv.bundleSelection[36] = 0
        val tracker = ContainerFormulas.BundleScroll()
        assertTrue(BundleSlotScroll.scroll(inv, slot, tracker, 0.0, -0.5))
        s.assertNoPacket()
        assertTrue(BundleSlotScroll.scroll(inv, slot, tracker, 0.0, -0.5))
        assertEquals(inv.bundleSelection[36], 1)
        assertEquals(slot.stack!!.bundleSelectedIndex, 1)
        assertEquals(s.takeHex(), "03 24 01")
        ContainerClicks.deselectBundle(inv, 36)
        assertEquals(slot.stack!!.bundleSelectedIndex, -1)
        assertEquals(s.takeHex(), "03 24 FF FF FF FF 0F")
        // Vector 750: sign changes reset the total: no packet
        assertEquals(scroll(0, 0.0 to -0.5, 0.0 to 0.5, 0.0 to -0.5), 0)
        s.assertNoPacket()
        // Vector 751: vertical 0, horizontal +1: inverted notch -1
        assertEquals(scroll(0, 1.0 to 0.0), 1)
        assertEquals(s.takeHex(), "03 24 01")
        s.assertNoPacket()
    }

    fun `bundle click sounds vectors 756 to 759`() {
        val s = session()
        val sounds = s.sounds()
        val inv = s.player.items.inventory
        val emptyBundle = s.item("bundle", 1, ItemComponents(added = mapOf(ItemRules.BUNDLE_CONTENTS to emptyList<ItemStack>())))
        fun lastSound(sound: ResourceLocation, randomPitch: Boolean) {
            val played = sounds.played.last()
            assertEquals(played.sound, sound)
            if (randomPitch) {
                assertEquals(played.volume, 0.8f)
                assertTrue(played.pitch >= 0.8f && played.pitch < 1.2f)
            } else {
                assertEquals(played.volume, 1.0f)
                assertEquals(played.pitch, 1.0f)
            }
        }
        // Vector 756: carried empty bundle, left click on stone 64: all move in, insert sound
        inv.floating = emptyBundle
        inv.setItem(36, s.item("stone", 64))
        inv.click(36, 0, Container.PICKUP)
        assertNull(inv[36])
        assertEquals(ItemRules.bundleContents(s, inv.floating!!).single().count, 64)
        lastSound(BundleClicks.INSERT, true)
        // Vector 759: carried bundle with contents, selected index 0, right click an empty slot: moves out, selection cleared, remove-one sound
        inv.carriedBundleSelection = 0
        inv.click(36, 1, Container.PICKUP)
        assertEquals(inv[36]?.count, 64)
        assertEquals(inv.carriedBundleSelection, -1)
        assertTrue(ItemRules.bundleContents(s, inv.floating!!).isEmpty())
        lastSound(BundleClicks.REMOVE_ONE, true)
        // Vector 757: carried stone 64, left click an empty bundle: carried empty, bundle holds 64, insert sound
        inv.setItem(36, emptyBundle)
        inv.floating = s.item("stone", 64)
        inv.click(36, 0, Container.PICKUP)
        assertNull(inv.floating)
        assertEquals(ItemRules.bundleContents(s, inv[36]!!).single().count, 64)
        lastSound(BundleClicks.INSERT, true)
        // Vector 758: carried stone 64, left click a bundle holding 64 stone: nothing moves, insert-fail sound
        val before = sounds.played.size
        inv.floating = s.item("stone", 64)
        inv.click(36, 0, Container.PICKUP)
        assertEquals(inv.floating?.count, 64)
        assertEquals(sounds.played.size, before + 1)
        lastSound(BundleClicks.INSERT_FAIL, false)
        // only the fail sound is skipped for a silent player
        s.player.data[Entity.SILENT_DATA] = true
        inv.click(36, 0, Container.PICKUP)
        assertEquals(sounds.played.size, before + 1)
        inv.floating = null
        inv.click(36, 1, Container.PICKUP)
        assertEquals(sounds.played.size, before + 2)
        lastSound(BundleClicks.REMOVE_ONE, true)
        s.drain()
    }

    fun `a bundle click that clears the selection also clears the stack's selected index`() {
        val s = session()
        s.sounds()
        val inv = s.player.items.inventory
        fun bundle(vararg contents: ItemStack) = s.item("bundle", 1, ItemComponents(added = mapOf(ItemRules.BUNDLE_CONTENTS to contents.toList())))
        fun select(index: Int) {
            inv.bundleSelection[36] = index
            inv[36]!!.bundleSelectedIndex = index
        }
        // A right click on an empty bundle takes nothing but clears the selection
        inv.setItem(36, bundle())
        select(0)
        val empty = inv[36]!!
        inv.click(36, 1, Container.PICKUP)
        assertNull(inv.bundleSelection[36])
        assertEquals(empty.bundleSelectedIndex, -1)
        // A right click on a filled bundle takes the selected item; the remaining bundle shows no selection
        inv.setItem(36, bundle(s.item("stone"), s.item("granite")))
        select(1)
        val filled = inv[36]!!
        inv.click(36, 1, Container.PICKUP)
        assertEquals(inv.floating?.item, s.item("granite").item)
        assertNull(inv.bundleSelection[36])
        assertEquals(filled.bundleSelectedIndex, -1)
        assertEquals(inv[36]!!.bundleSelectedIndex, -1)
        inv.floating = null
        // A left click with an empty cursor picks the bundle up without its stale selection
        select(0)
        inv.click(36, 0, Container.PICKUP)
        assertNull(inv[36])
        assertNull(inv.bundleSelection[36])
        assertEquals(inv.floating!!.bundleSelectedIndex, -1)
        s.drain()
    }

    fun `a bundle changed by a click hashes and the click packet is sent`() {
        val s = session()
        s.sounds()
        val inv = s.player.items.inventory
        inv.floating = s.item("bundle", 1, ItemComponents(added = mapOf(ItemRules.BUNDLE_CONTENTS to emptyList<ItemStack>())))
        inv.setItem(36, s.item("stone", 64))
        s.drain()
        ContainerClicks.click(inv, 36, 0, Container.PICKUP)
        assertEquals(ItemRules.bundleContents(s, inv.floating!!).single().count, 64)
        assertNull(ContainerClicks.hashError(inv, inv.floating))
        val click = s.test().take() as ContainerClickC2SP
        assertEquals(click.slot, 36)
        assertTrue(click.changes.containsKey(36))
        assertNull(click.changes[36])
    }

    fun `a stack over the hashed slot limit sends no click packet`() {
        val s = session()
        s.sounds()
        val inv = s.player.items.inventory
        val added = (0 until 257).associate { ResourceLocation.of("test:added$it") to 0 }
        val removed = (0 until 257).map { ResourceLocation.of("test:removed$it") }.toSet()
        assertNotNull(ContainerClicks.hashError(inv, s.item("stone", components = ItemComponents(added = added))))
        assertNotNull(ContainerClicks.hashError(inv, s.item("stone", components = ItemComponents(removed = removed))))
        inv.setItem(36, s.item("stone", components = ItemComponents(added = added)))
        s.drain()
        ContainerClicks.click(inv, 36, 0, Container.PICKUP)
        assertNotNull(inv[36])
        assertNull(inv.floating)
        s.assertNoPacket()
    }

    private companion object {
        const val PX = 100
        const val PY = 40
        const val PAGE_X = PX + 11
        const val PAGE_Y = PY + 31
    }
}
