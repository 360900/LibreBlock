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
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Test vectors of spec ui/narration section 4, widget types. */
class WidgetNarrationTest {
    private val collector = NarrationCollector()

    private fun pass(trigger: NarrationTriggers = NarrationTriggers.SYSTEM, force: Boolean = false, builder: (NarrationOutput) -> Unit): String {
        collector.update(trigger, NarrationTexts::english, builder)
        return collector.collect(force)
    }

    private class Screen(override val narrationTitle: String, val entries: () -> List<NarratableEntry>) : NarratableScreen {
        override fun narratables() = entries()
    }

    private fun button(label: String, focused: Boolean = false, hovered: Boolean = false, enabled: Boolean = true) = NarratableEntry(label, focused, hovered) { WidgetNarration.button(it, WidgetNarration.buttonTitle(it, label), enabled, focused) }

    @Test
    fun `options screen with focused done button, then the mouse`() {
        var now = 0L
        val spoken = ArrayList<String>()
        val backend = object : NarratorBackend {
            override val active = true
            override fun say(text: String, interrupt: Boolean, volume: Float) {
                spoken += text
            }

            override fun clear() = Unit
        }
        val narrator = Narrator(backend, { org.libreblock.config.profile.profiles.gui.chat.NarratorModes.ALL }).apply { translator = NarrationTexts::english }
        val screens = ScreenNarrator(narrator) { now }
        var hovered = false
        val screen = Screen("Options") { listOf(button("Video Settings...", hovered = hovered), button("Controls..."), button("Done", focused = true)) }
        screens.open(screen)
        assertEquals("Options. Done button. Screen element 3 out of 3. Press Tab to navigate to the next element. Press Enter to activate", spoken.last())
        hovered = true
        now = 2000
        screens.mouseMove()
        now = 2751
        screens.frame()
        assertEquals("Video Settings... button. Screen element 1 out of 3. Left-click to activate", spoken.last())
    }

    @Test
    fun `cycle buttons`() {
        assertEquals("VSync: ON button. Press Enter to switch to VSync: OFF", pass { WidgetNarration.cycle(it, CycleNarration("VSync", "ON", "OFF"), true, true) })
        assertEquals("VSync: OFF button. Press Enter to switch to VSync: ON", pass(NarrationTriggers.KEYBOARD) { WidgetNarration.cycle(it, CycleNarration("VSync", "OFF", "ON"), true, true) })
        assertEquals("N: O button. Left-click to switch to X", pass(force = true) { WidgetNarration.cycle(it, CycleNarration("N", "O", "X", showsName = false), true, false) })
        assertEquals("Sort button. T. Left-click to switch to Sort: B", pass(force = true) { WidgetNarration.cycle(it, CycleNarration("Sort", "A", "B"), true, false, "T", icon = true) })
        assertEquals("N: O button", pass(force = true) { WidgetNarration.cycle(it, CycleNarration("N", "O", "X"), false, true) })
    }

    @Test
    fun `value-only cycle button hovered as only candidate`() {
        val spoken = ArrayList<String>()
        val backend = object : NarratorBackend {
            override val active = true
            override fun say(text: String, interrupt: Boolean, volume: Float) {
                spoken += text
            }

            override fun clear() = Unit
        }
        val screens = ScreenNarrator(Narrator(backend, { org.libreblock.config.profile.profiles.gui.chat.NarratorModes.ALL }).apply { translator = NarrationTexts::english })
        screens.open(Screen("T") { listOf(NarratableEntry("N", false, true) { WidgetNarration.cycle(it, CycleNarration("N", "O", "X", showsName = false), true, false) }) })
        assertEquals(listOf("T. N: O button. Left-click to switch to X"), spoken)
    }

    @Test
    fun sliders() {
        assertEquals("FOV: 70 slider. Press the left or right keyboard buttons to change the value", pass { WidgetNarration.slider(it, "FOV: 70", true, true, true) })
        assertEquals("Press Enter to start changing the slider value", pass { WidgetNarration.slider(it, "FOV: 70", true, true, false) })
        assertEquals("Drag the slider to change its value", pass { WidgetNarration.slider(it, "FOV: 70", true, false, false) })
        assertEquals("", pass { WidgetNarration.slider(it, "FOV: 70", false, false, false) })
    }

    @Test
    fun checkboxes() {
        assertEquals("L button. Press Enter to check", pass { WidgetNarration.checkbox(it, "L", false, true, true) })
        assertEquals("Press Enter to uncheck", pass(NarrationTriggers.KEYBOARD) { WidgetNarration.checkbox(it, "L", true, true, true) })
        assertEquals("Left-click to uncheck", pass { WidgetNarration.checkbox(it, "L", true, true, false) })
        assertNull(WidgetNarration.checkboxTooltip("T", 1))
        assertNull(WidgetNarration.checkboxTooltip("T", 2))
        assertEquals("T", WidgetNarration.checkboxTooltip("T", 3))
        assertEquals("L button. Left-click to check", pass(force = true) { WidgetNarration.checkbox(it, "L", false, true, false, WidgetNarration.checkboxTooltip("T", 1)) })
        assertEquals("L button. T. Left-click to check", pass(force = true) { WidgetNarration.checkbox(it, "L", false, true, false, WidgetNarration.checkboxTooltip("T", 3)) })
    }

    @Test
    fun `edit box title`() {
        assertEquals("Search recipes edit box: oak", pass { WidgetNarration.editBox(it, "Search recipes", "oak") })
    }

    @Test
    fun `replaced button titles`() {
        val title = pass { WidgetNarration.button(it, WidgetNarration.join(WidgetNarration.buttonTitle(it, it.tr("narrator.button.difficulty_lock")), it.tr("narrator.button.difficulty_lock.locked")), true, false) }
        assertEquals("Difficulty lock button. Locked. Left-click to activate", title)
    }

    @Test
    fun `tab bar`() {
        fun tabs(index: Int, label: String, tooltip: String? = null) = { output: NarrationOutput ->
            output.add(NarrationElements.POSITION, output.tr("narrator.position.screen", 1, 2))
            WidgetNarration.tab(output.nest(), label, "", tooltip, index, 3, null, false, false)
        }
        assertEquals("Muted tab. Screen element 1 out of 2. Selected tab 2 out of 3. ", pass(NarrationTriggers.MOUSE, builder = tabs(1, "Muted")))
        assertEquals("Blocked tab. Selected tab 3 out of 3", pass(NarrationTriggers.MOUSE, builder = tabs(2, "Blocked")))
        assertEquals("Selected top row tab 1 out of 5", pass(force = true) { WidgetNarration.tab(it, "Building Blocks", "", null, 0, 5, "top row", false, false) }.split(". ")[1])
        assertEquals("Press Command and Tab to switch between tabs", pass(force = true) { WidgetNarration.tab(it, "A", "", null, 0, 1, null, true, true) }.substringAfterLast(". "))
    }

    @Test
    fun `statistics tab with tooltip repeats its hint`() {
        fun items(output: NarrationOutput) {
            output.add(NarrationElements.POSITION, output.tr("narrator.position.screen", 1, 3))
            WidgetNarration.tab(output.nest(), "Items", "", "No statistics found.", 1, 3, null, false, false)
        }
        pass(NarrationTriggers.MOUSE) { it.add(NarrationElements.POSITION, it.tr("narrator.position.screen", 3, 3)) }
        assertEquals("Items tab. Screen element 1 out of 3. Selected tab 2 out of 3. No statistics found.", pass(NarrationTriggers.MOUSE, builder = ::items))
        assertEquals("No statistics found.", pass(NarrationTriggers.MOUSE, builder = ::items))
    }

    @Test
    fun `group positions`() {
        pass { output ->
            assertEquals("Column 5 of 9, row 2 of 3", WidgetNarration.gridPosition(output, 9, 27, 13))
            assertEquals("Column 3 of 3, row 1 of 1", WidgetNarration.gridPosition(output, 5, 3, 2))
            assertNull(WidgetNarration.listPosition(output, "narrator.position.list", 1, 0))
            assertNull(WidgetNarration.groupUsage(output, "narration.group_navigation.usage.slot", WidgetNarration.Directions.VERTICAL, 1))
            assertEquals("Press the up or down arrow keys to go to another slot", WidgetNarration.groupUsage(output, "narration.group_navigation.usage.slot", WidgetNarration.Directions.VERTICAL, 3))
        }
    }

    @Test
    fun `selection list rows`() {
        assertEquals("Row. Selected list row 2 out of 3. Press the up and down buttons to move to another entry", pass { WidgetNarration.selectionList(it, "Row", 1, 3, true) })
        assertEquals("Row. Selected list row 2 out of 3. Hint", pass(force = true) { WidgetNarration.selectionList(it, "Row", 1, 3, false, "Hint") })
        assertEquals("Only", pass(force = true) { WidgetNarration.selectionList(it, "Only", 0, 1, false) })
        assertEquals("hovered", WidgetNarration.narratedRow(NarrationTriggers.MOUSE, "hovered", "selected"))
        assertEquals("selected", WidgetNarration.narratedRow(NarrationTriggers.KEYBOARD, "hovered", "selected"))
        assertEquals("selected", WidgetNarration.narratedRow(NarrationTriggers.SYSTEM, null, "selected"))
    }

    @Test
    fun `hovered row truncates the pointer`() {
        val list = intArrayOf(0, 32, 427, 176)
        val rows = listOf(intArrayOf(100, 80, 220, 20), intArrayOf(100, 100, 220, 20))
        assertEquals(0, WidgetNarration.hoveredRow(list, rows, 150.0, 99.9, active = true, mouse = true))
        assertNull(WidgetNarration.hoveredRow(list, rows, 150.0, 99.9, active = true, mouse = false))
        assertNull(WidgetNarration.hoveredRow(list, rows, 150.0, 20.0, active = true, mouse = true))
    }

    @Test
    fun `widget row positions`() {
        val always = { output: NarrationOutput -> output.add(NarrationElements.TITLE, "fps: Currently off: Always") }
        assertEquals("fps: Currently off: Always. Selected list row 4 out of 9. Selected row element 3 out of 3", pass { WidgetNarration.widgetRow(it, always, 2, 3, 3, 9) })
        assertEquals("Selected list row 2 out of 9", pass(force = true) { WidgetNarration.widgetRow(it, null, -1, 3, 1, 9) })
        assertEquals("Rule", pass(force = true) { WidgetNarration.widgetRow(it, { o -> o.add(NarrationElements.TITLE, "Rule") }, 0, 1, 0, 1) })
    }

    @Test
    fun `skin preview adds only the screen position`() {
        assertEquals("Screen element 2 out of 4", pass { it.add(NarrationElements.POSITION, it.tr("narrator.position.screen", 2, 4)); it.nest() })
    }

    @Test
    fun `chosen command suggestion`() {
        assertEquals("Selected suggestion 1 out of 5: give", WidgetNarration.suggestion(NarrationTexts::english, 0, 5, "give", null))
        assertEquals("Selected suggestion 2 out of 5: @a (All players)", WidgetNarration.suggestion(NarrationTexts::english, 1, 5, "@a", "All players"))
    }
}
