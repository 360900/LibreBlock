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
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Test vectors of spec ui/narration section 7 and the screen-specific texts of statements 35a, 37 and 46a. */
class ScreenTitleNarrationTest {
    private val collector = NarrationCollector()

    private fun pass(trigger: NarrationTriggers = NarrationTriggers.SYSTEM, force: Boolean = false, builder: (NarrationOutput) -> Unit): String {
        collector.update(trigger, NarrationTexts::english, builder)
        return collector.collect(force)
    }

    private fun texts(block: (NarrationOutput) -> Unit) {
        pass(builder = block)
    }

    private class Recorder : NarratorBackend {
        override val active = true
        val spoken = ArrayList<String>()
        override fun say(text: String, interrupt: Boolean, volume: Float) {
            spoken += text
        }

        override fun clear() = Unit
    }

    private fun screens(): Pair<ScreenNarrator, Recorder> {
        val backend = Recorder()
        return Pair(ScreenNarrator(Narrator(backend, { NarratorModes.ALL }).apply { translator = NarrationTexts::english }), backend)
    }

    private fun screen(title: String, navigation: Boolean = true, entries: List<NarratableEntry> = emptyList()) = object : NarratableScreen {
        override val narrationTitle = title
        override val narrateNavigation = navigation
        override fun narratables() = entries
    }

    @Test
    fun `world loading percentage repeats on every timed pass`() {
        assertEquals("42%", pass { WidgetNarration.loadingTitle(it, 0.426f) })
        assertEquals("42%", pass { WidgetNarration.loadingTitle(it, 0.426f) })
        assertEquals(". ", pass { WidgetNarration.loadingTitle(it, null); it.add(NarrationElements.USAGE, "") })
    }

    @Test
    fun `empty titles start with a separator`() {
        val (narrator, backend) = screens()
        narrator.open(screen(""))
        assertEquals(". Use mouse cursor or Tab button to select element", backend.spoken.last())
        narrator.open(screen("", entries = listOf(NarratableEntry("box", true, false) { it.add(NarrationElements.TITLE, "Command edit box: ") }, NarratableEntry("done", false, false) {})))
        assertTrue(backend.spoken.last().startsWith(". "))
        narrator.open(screen("", navigation = false))
        assertEquals(2, backend.spoken.size)
    }

    @Test
    fun `game mode switcher`() {
        val (narrator, backend) = screens()
        narrator.open(object : NarratableScreen {
            override val narrationTitle = "Creative Mode"
            override val narrateNavigation = false
            override fun narratables() = emptyList<NarratableEntry>()
            override fun narrateTitle(output: NarrationOutput) {
                output.add(NarrationElements.TITLE, narrationTitle)
                output.add(NarrationElements.USAGE, output.tr("debug.gamemodes.select_next", "F4"))
            }
        })
        assertEquals("Creative Mode. F4 Next", backend.spoken.last())
    }

    @Test
    fun `joined titles`() {
        assertEquals("Title. Message", WidgetNarration.join("Title", "Message"))
        assertEquals("Title Screen", NarrationTexts.english("narrator.screen.title", emptyArray()))
    }

    @Test
    fun `world creation texts`() = texts { output ->
        assertEquals("Seed for the world generator edit box: 123. Leave blank for a random seed", WorldNarration.seedBox(output, "Seed for the world generator", "123"))
        val desc = "Desc"
        assertEquals("R: ON button\nDesc\nDefault: true", WorldNarration.booleanRule(output, "R", "ON", WorldNarration.ruleNarration(output, desc, "true")))
        assertEquals("N\nDefault: 3\n edit box: 3", WorldNarration.integerRule(output, "N", "3", WorldNarration.ruleNarration(output, null, "3")))
    }

    @Test
    fun `switch grid buttons`() {
        assertEquals("Generate Structures. : ON button. D. Left-click to switch to OFF", pass(force = true) { WorldNarration.switch(it, "Generate Structures", true, true, false, tooltip = "D") })
        assertEquals("P. : OFF button. D. Press Enter to switch to ON", pass(force = true) { WorldNarration.switch(it, "P", false, true, true, description = "D") })
    }

    @Test
    fun `superflat, preset and biome rows`() = texts { output ->
        assertEquals("Selected: Grass Block. Height. 1", WorldNarration.flatLayer(output, "Grass Block", 1))
        assertEquals("Selected: Water Bucket. Height. 3", WorldNarration.flatLayer(output, "Water Bucket", 3))
        assertEquals("", WorldNarration.flatLayer(output, null, 1))
        assertEquals("Layer Material. Height", WorldNarration.flatHeader(output))
        assertEquals("Selected: Classic Flat", RowNarration.select(output, "Classic Flat"))
        assertEquals("Selected: Plains", WorldNarration.biome(output, "Plains", "minecraft:plains"))
        assertEquals("Selected: custom:foo", WorldNarration.biome(output, null, "custom:foo"))
    }

    @Test
    fun `superflat list position counts the header`() {
        assertEquals(". Selected list row 3 out of 4", pass { WidgetNarration.selectionList(it, WorldNarration.flatLayer(it, null, 1), 2, 4, false) })
    }

    @Test
    fun `telemetry event list`() {
        val events = listOf(WorldNarration.TelemetryEvent("performance_metrics", false, listOf("frame_rate")), WorldNarration.TelemetryEvent("graphics_capabilities", true, listOf("gpu")))
        val off = pass { it.add(NarrationElements.TITLE, WorldNarration.telemetry(it, events, false)) }
        assertTrue(off.startsWith("telemetry.event.graphics_capabilities.title (Required)\ntelemetry.event.graphics_capabilities.description\nIncluded Data\ntelemetry.property.gpu.title\n"))
        assertTrue(off.contains("telemetry.event.performance_metrics.title (Optional) - Disabled\n"))
        assertTrue(off.endsWith("\n"))
        val on = pass { it.add(NarrationElements.TITLE, WorldNarration.telemetry(it, events, true)) }
        assertTrue(on.contains("telemetry.event.performance_metrics.title (Optional)\n"))
    }

    @Test
    fun `test instance status panel`() = texts { output ->
        assertEquals("S", WorldNarration.testStatus(output, "S", null))
        assertEquals("Failed: E\n\nS", WorldNarration.testStatus(output, "S", "E"))
        assertEquals("Invalid test ID", output.tr("test_instance.description.invalid_id"))
    }

    @Test
    fun `status panel before its first status`() {
        pass { it.add(NarrationElements.TITLE, "Test Instance"); it.nest().add(NarrationElements.TITLE, "minecraft:a"); it.add(NarrationElements.POSITION, it.tr("narrator.position.screen", 1, 12)) }
        assertEquals(". Screen element 2 out of 12", pass(NarrationTriggers.KEYBOARD) { it.add(NarrationElements.TITLE, "Test Instance"); it.nest().add(NarrationElements.TITLE, ""); it.add(NarrationElements.POSITION, it.tr("narrator.position.screen", 2, 12)) })
        assertEquals("S", pass(NarrationTriggers.KEYBOARD) { it.add(NarrationElements.TITLE, "Test Instance"); it.nest().add(NarrationElements.TITLE, WorldNarration.testStatus(it, "S", null)); it.add(NarrationElements.POSITION, it.tr("narrator.position.screen", 2, 12)) })
    }

    @Test
    fun `player options buttons`() {
        assertEquals("Copy profile name Alex to clipboard button. Copy to Clipboard. Left-click to activate", pass(force = true) {
            WidgetNarration.button(it, WidgetNarration.buttonTitle(it, it.tr("gui.friends.my_profile_name.narration", "Alex")), true, false, it.tr("chat.copy"))
        })
        assertEquals("Press enter to send a friend request to Alex", pass(force = true) { WidgetNarration.button(it, it.tr("gui.friends.narration.button.send_request", "Alex"), true, true) }.substringBefore(". "))
    }

    @Test
    fun `recipe button hint follows the last drawn frame`() {
        assertNull(RecipeBookNarration.hint(false, listOf("Oak Planks", "Building")))
        assertEquals("Building", RecipeBookNarration.hint(true, listOf("Oak Planks", "Building")))
    }

    @Test
    fun `create world footer buttons sort last`() {
        val (narrator, backend) = screens()
        val names = listOf("Tabs", "Name", "Game Mode", "Difficulty", "Allow Commands")
        val entries = listOf(NarratableEntry("Create", false, true, 1) { it.add(NarrationElements.TITLE, "Create") }, NarratableEntry("Cancel", false, false, 1) {}) + names.map { NarratableEntry(it, false, false) {} }
        narrator.open(screen("Create New World", entries = entries))
        assertEquals("Create New World. Create. Screen element 6 out of 7", backend.spoken.last())
    }
}
