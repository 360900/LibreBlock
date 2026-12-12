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

package org.libreblock.gui.narrator

import org.junit.jupiter.api.Test
import org.libreblock.data.container.menu.SlotSection
import org.libreblock.gui.narrator.WidgetNarration.Directions
import org.libreblock.gui.rendering.gui.gui.screen.container.TabOrder
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Test vectors of spec ui/narration section 5, container screens. */
class SlotNarrationTest {
    private val collector = NarrationCollector()

    private fun pass(trigger: NarrationTriggers = NarrationTriggers.MOUSE, builder: (NarrationOutput) -> Unit): String {
        collector.update(trigger, NarrationTexts::english, builder)
        return collector.collect(false)
    }

    /** A preceding pass that spoke the screen title and selected another candidate. */
    private fun preceding() = pass { it.add(NarrationElements.TITLE, "Crafting"); it.add(NarrationElements.POSITION, "other") }

    private fun grid(columns: Int, rows: Int, x: Int, y: Int) = (0 until rows).flatMap { row -> (0 until columns).map { column -> Pair(x + column * 18, y + row * 18) } }

    private val inventory = grid(9, 3, 8, 84)
    private val hotbar = grid(9, 1, 8, 142)
    private val equipment = grid(1, 4, 8, 8) + Pair(77, 62)
    private val craftingInput = listOf(Pair(98, 18), Pair(116, 18), Pair(98, 36), Pair(116, 36))

    private fun slot(output: NarrationOutput, positions: List<Pair<Int, Int>>, index: Int, contents: String?, name: String, usage: String? = null, hint: String? = null, focused: Boolean = false, screen: Pair<Int, Int>? = null) {
        val shape = SlotNarration.shape(positions)
        if (screen != null) output.add(NarrationElements.TITLE, "Crafting")
        if (screen != null) output.add(NarrationElements.POSITION, output.tr("narrator.position.screen", screen.first, screen.second))
        SlotNarration.group(output.nest(), SlotNarration.title(output, contents, name, SlotNarration.position(output, shape, positions.size, index)), hint, usage, SlotNarration.groupUsage(output, shape, positions.size), focused)
    }

    @Test
    fun `player inventory candidates follow the Tab order ranks`() {
        val order = TabOrder()
        for (section in listOf(SlotSection.RESULT, SlotSection.INPUT, SlotSection.EQUIPMENT, SlotSection.INVENTORY, SlotSection.HOTBAR)) order.add(section, section.rank) { section }
        order.add("toggle", 9) { "toggle" }
        assertEquals(listOf(SlotSection.EQUIPMENT, SlotSection.INPUT, SlotSection.RESULT, "toggle", SlotSection.INVENTORY, SlotSection.HOTBAR), order.available().sortedBy { it.second }.map { it.first })
    }

    @Test
    fun `player inventory slots`() {
        preceding()
        assertEquals("Empty, Inventory slot, Column 1 of 9, row 1 of 3. Screen element 5 out of 6", pass { slot(it, inventory, 0, null, "Inventory", screen = Pair(5, 6)) })
        preceding()
        assertEquals("Empty, Offhand slot, 5 out of 5. Screen element 1 out of 6", pass { slot(it, equipment, 4, null, "Offhand", screen = Pair(1, 6)) })
        preceding()
        assertEquals("Empty, Input slot, Column 2 of 2, row 2 of 2. Screen element 2 out of 6", pass { slot(it, craftingInput, 3, null, "Input", screen = Pair(2, 6)) })
        val shape = SlotNarration.shape(equipment)
        assertNull(shape.columns)
        assertEquals(Directions.ANY, shape.direction)
    }

    @Test
    fun `recipe book toggle`() {
        preceding()
        assertEquals("Recipe Book button. Closed. Screen element 4 out of 6. Recipe Book. Left-click to open", pass {
            it.add(NarrationElements.TITLE, "Crafting")
            it.add(NarrationElements.POSITION, it.tr("narrator.position.screen", 4, 6))
            RecipeBookNarration.toggle(it.nest(), false, true, false, "Recipe Book")
        })
        assertEquals("Recipe Book button. Open. Press Enter to close", pass(NarrationTriggers.KEYBOARD) { RecipeBookNarration.toggle(it, true, true, true, null) })
    }

    @Test
    fun `chest slots by mouse and keyboard`() {
        val chest = grid(9, 3, 8, 18)
        pass { it.add(NarrationElements.TITLE, "Chest"); it.add(NarrationElements.POSITION, "other") }
        val usage = { output: NarrationOutput -> SlotNarration.usage(output, false, false, null, SlotNarration.Stack(SlotNarration.item(output, 64, "Stone"), "Stone"), pickup = true, place = false) }
        assertEquals("64 Stone, Chest slot, Column 5 of 9, row 2 of 3. Screen element 1 out of 3. Left-click to pick up", pass {
            it.add(NarrationElements.TITLE, "Chest")
            it.add(NarrationElements.POSITION, it.tr("narrator.position.screen", 1, 3))
            SlotNarration.group(it.nest(), SlotNarration.title(it, SlotNarration.item(it, 64, "Stone"), "Chest", SlotNarration.position(it, SlotNarration.shape(chest), 27, 13)), SlotNarration.hint(listOf("Stone")), usage(it), null, false)
        })
        fun focused(output: NarrationOutput, index: Int) {
            output.add(NarrationElements.TITLE, "Chest")
            output.add(NarrationElements.POSITION, output.tr("narrator.position.screen", 1, 3))
            output.add(NarrationElements.USAGE, output.tr("narration.component_list.usage"))
            val shape = SlotNarration.shape(chest)
            SlotNarration.group(output.nest(), SlotNarration.title(output, null, "Chest", SlotNarration.position(output, shape, 27, index)), null, null, SlotNarration.groupUsage(output, shape, 27), true)
        }
        val fresh = NarrationCollector()
        fresh.update(NarrationTriggers.SYSTEM, NarrationTexts::english) { it.add(NarrationElements.TITLE, "Chest"); it.add(NarrationElements.USAGE, it.tr("narrator.screen.usage")) }
        fresh.collect(true)
        fresh.update(NarrationTriggers.KEYBOARD, NarrationTexts::english) { focused(it, 0) }
        assertEquals("Empty, Chest slot, Column 1 of 9, row 1 of 3. Screen element 1 out of 3. Press Tab to navigate to the next element. Press the arrow keys to go to another slot", fresh.collect(false))
        fresh.update(NarrationTriggers.KEYBOARD, NarrationTexts::english) { focused(it, 1) }
        assertEquals("Empty, Chest slot, Column 2 of 9, row 1 of 3", fresh.collect(false))
    }

    @Test
    fun `hotbar and brewing groups`() {
        val hotbarShape = SlotNarration.shape(hotbar)
        pass { output ->
            assertEquals("5 Bread, Hotbar slot, 4 out of 9", SlotNarration.title(output, SlotNarration.item(output, 5, "Bread"), "Hotbar", SlotNarration.position(output, hotbarShape, 9, 3)))
            assertEquals("Press the left or right arrow keys to go to another slot", SlotNarration.groupUsage(output, hotbarShape, 9))
            val bottles = listOf(Pair(56, 51), Pair(79, 58), Pair(102, 51))
            assertEquals("Empty, Potion slot, 2 out of 3", SlotNarration.title(output, null, output.tr("narration.slot.name.potion"), SlotNarration.position(output, SlotNarration.shape(bottles), 3, 1)))
            assertEquals(Directions.VERTICAL, SlotNarration.shape(listOf(Pair(8, 18), Pair(8, 36))).direction)
        }
    }

    @Test
    fun `slot usage`() {
        pass { output ->
            val stone = SlotNarration.Stack(SlotNarration.item(output, 3, "Stone"), "Stone")
            val bundle = SlotNarration.Stack("Bundle", "Bundle", bundle = true)
            assertEquals("Left-click to store 3 Stone in Bundle", SlotNarration.usage(output, false, false, bundle, stone, pickup = true, place = true))
            assertEquals("Left-click to store 3 Stone in Bundle", SlotNarration.usage(output, false, false, stone, bundle, pickup = true, place = false))
            assertEquals("Press Enter to pick up", SlotNarration.usage(output, true, false, null, stone, pickup = true, place = false))
            assertEquals("Left-click to place 3 Stone", SlotNarration.usage(output, false, false, stone, null, pickup = false, place = true))
            assertNull(SlotNarration.usage(output, false, true, null, stone, pickup = true, place = false))
            assertNull(SlotNarration.usage(output, false, false, stone, null, pickup = false, place = false))
        }
    }

    @Test
    fun `creative picker`() {
        pass { output ->
            assertEquals("Stone, Building Blocks, Column 2 of 9, row 4 of 12", SlotNarration.creativeTitle(output, "Stone", "Building Blocks", 2, 10, 100))
            val stone = SlotNarration.Stack(SlotNarration.item(output, 64, "Stone"), "Stone")
            assertNull(SlotNarration.creativeUsage(output, false, stone, same = true, belowMax = false) { "never" })
            assertEquals("Left-click to destroy Dirt", SlotNarration.creativeUsage(output, false, SlotNarration.Stack("Dirt", "Dirt"), same = false, belowMax = true) { "never" })
            assertEquals("Left-click to pick up", SlotNarration.creativeUsage(output, false, null, same = false, belowMax = true) { output.tr("narration.slot.usage.hovered.pick_up") })
        }
    }

    @Test
    fun `recipe buttons`() {
        assertEquals("Recipe for Oak Planks. Press Enter to activate. Press Control + Enter to show more recipes", pass(NarrationTriggers.KEYBOARD) { RecipeBookNarration.recipe(it, "Oak Planks", 3, true, true, null) })
        assertEquals("Press Enter to activate. Press Control + Enter to show more recipes", pass(NarrationTriggers.KEYBOARD) { RecipeBookNarration.recipe(it, "Oak Planks", 3, true, true, null) })
        val single = NarrationCollector()
        single.update(NarrationTriggers.KEYBOARD, NarrationTexts::english) { RecipeBookNarration.recipe(it, "Oak Planks", 1, true, true, null) }
        single.collect(false)
        single.update(NarrationTriggers.KEYBOARD, NarrationTexts::english) { RecipeBookNarration.recipe(it, "Oak Planks", 1, true, true, null) }
        assertEquals("", single.collect(false))
        assertEquals("Next Page button. Current page 2 of 4. Left-click to activate", pass { RecipeBookNarration.page(it, true, 1, 4, false) })
        assertEquals("Press the arrow keys to go to another recipe. Press Escape to close", pass { RecipeBookNarration.overlayUsage(it, 3) })
        assertEquals(4, RecipeBookNarration.overlayColumns(16))
        assertEquals(5, RecipeBookNarration.overlayColumns(17))
    }

    @Test
    fun `slot hints`() {
        assertNull(SlotNarration.hint(listOf("Oak Planks")))
        assertEquals("Oak Planks", SlotNarration.hint(listOf("Oak Planks"), ghost = true))
        assertEquals("A\nB", SlotNarration.hint(listOf("Sword", "A", "B")))
    }

    @Test
    fun `crafter slots`() {
        pass { output ->
            assertEquals("Press Enter to enable slot", SlotNarration.crafterUsage(output, true, disabled = true, empty = true, carried = false))
            assertNull(SlotNarration.crafterUsage(output, false, disabled = false, empty = true, carried = true))
            assertEquals("narration.crafter_slot.usage.hovered.disable", SlotNarration.crafterUsage(output, false, disabled = false, empty = true, carried = false))
        }
    }
}
