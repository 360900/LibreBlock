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

import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/** Spec ui/narration: collector details, pass timing and screen level narration. */
class ScreenNarrationTest {

    private class Backend : NarratorBackend {
        override var active = true
        val spoken = ArrayList<String>()
        override fun say(text: String, interrupt: Boolean, volume: Float) {
            spoken += text
        }

        override fun clear() = Unit
    }

    private class Screen(override var narrationTitle: String, var entries: List<NarratableEntry> = emptyList()) : NarratableScreen {
        override fun narratables() = entries
    }

    private class Setup(initial: NarratorModes = NarratorModes.ALL) {
        var mode = initial
        var now = 0L
        var keyboard = false
        val backend = Backend()
        val narrator = Narrator(backend, { mode }).apply { translator = { key, data -> NarrationTexts.english(key, data) } }
        val screens = ScreenNarrator(narrator, { keyboard }) { now }

        fun last() = backend.spoken.lastOrNull()
    }

    @Test
    fun `list parts and double writes are spoken on every pass`() {
        val collector = NarrationCollector()
        val passes = (0 until 3).map {
            collector.update { output ->
                output.add(NarrationElements.TITLE, "T")
                output.add(NarrationElements.USAGE, "A", "B")
                output.add(NarrationElements.HINT, "")
                output.add(NarrationElements.HINT, "")
            }
            collector.collect(false)
        }
        assertEquals(listOf("T. . A. B", ". A. B", ". A. B"), passes)
    }

    @Test
    fun `silent passes still mark their parts`() {
        val setup = Setup(NarratorModes.OFF)
        val focused = entry("A", focused = true)
        val screen = Screen("S", listOf(focused))
        setup.keyboard = true
        setup.screens.open(screen)
        assertEquals(emptyList<String>(), setup.backend.spoken)
        setup.mode = NarratorModes.ALL
        screen.entries = listOf(entry("B", focused = true))
        setup.screens.keyboardAction()
        setup.now = 201
        setup.screens.frame()
        assertEquals("B", setup.last())
    }

    @Test
    fun `suppression on open follows the last input type, not the last key`() {
        val setup = Setup()
        setup.screens.keyboardAction()
        val screen = Screen("Inventory", listOf(entry("A")))
        setup.screens.open(screen)
        screen.entries = listOf(entry("A", hovered = true))
        setup.now = 500
        setup.screens.mouseMove()
        setup.now = 2001
        setup.screens.frame()
        assertEquals("A", setup.last())

        setup.keyboard = true
        setup.screens.open(screen)
        val spoken = setup.backend.spoken.size
        setup.now = 2500
        setup.screens.mouseMove()
        setup.now = 100_000
        setup.screens.frame()
        assertEquals(spoken, setup.backend.spoken.size)
    }

    @Test
    fun `no pass without a backend`() {
        val setup = Setup()
        setup.backend.active = false
        val screen = Screen("S")
        setup.screens.open(screen)
        setup.backend.active = true
        setup.screens.keyboardAction()
        setup.now = 201
        setup.screens.frame()
        assertEquals(listOf("S. Use mouse cursor or Tab button to select element"), setup.backend.spoken)
    }

    @Test
    fun `resize narrates only on the listed screens`() {
        val setup = Setup()
        val screen = Screen("Options")
        setup.screens.open(screen)
        setup.screens.resized()
        assertEquals(1, setup.backend.spoken.size)
        val anvil = object : NarratableScreen {
            override val narrationTitle = "Repair & Name"
            override val narratesOnResize = true
            override fun narratables() = emptyList<NarratableEntry>()
        }
        setup.screens.open(anvil)
        setup.screens.resized()
        assertEquals(listOf("Repair & Name. Use mouse cursor or Tab button to select element", "Repair & Name. Use mouse cursor or Tab button to select element"), setup.backend.spoken.drop(1))
    }

    @Test
    fun `key repeats narrate once after the last one`() {
        val setup = Setup()
        val screen = Screen("S", listOf(entry("A"), entry("B")))
        setup.screens.open(screen)
        screen.entries = listOf(entry("A", focused = true), entry("B"))
        for (time in 0L..1000L step 30) {
            setup.now = 5000 + time
            setup.screens.keyboardAction()
            setup.screens.frame()
        }
        setup.now = 5990 + 200
        setup.screens.frame()
        assertEquals(1, setup.backend.spoken.size)
        setup.now++
        setup.screens.frame()
        assertEquals(2, setup.backend.spoken.size)
        assertEquals("A. Screen element 1 out of 2. Press Tab to navigate to the next element", setup.last())
    }

    @Test
    fun `extra system pass speaks changed parts`() {
        val setup = Setup()
        val screen = Screen("S")
        setup.screens.open(screen)
        screen.entries = listOf(entry("A", focused = true))
        setup.screens.changed(screen)
        assertEquals("A", setup.last())
    }

    @Test
    fun `screen usage override replaces both default usage hints`() {
        val setup = Setup()
        val screen = object : NarratableScreen {
            override val narrationTitle = "S"
            override fun narrationUsage(output: NarrationOutput) = "Custom"
            override fun narratables() = listOf(entry("A", focused = true), entry("B"))
        }
        setup.screens.open(screen)
        assertEquals("S. A. Screen element 1 out of 2. Custom", setup.last())
        setup.screens.open(Screen("S"))
        setup.screens.open(object : NarratableScreen {
            override val narrationTitle = "S"
            override fun narrationUsage(output: NarrationOutput) = "Custom"
            override fun narratables() = emptyList<NarratableEntry>()
        })
        assertEquals("S. Custom", setup.last())
    }

    @Test
    fun `screen position and component usage need more than one candidate`() {
        val setup = Setup()
        setup.screens.open(Screen("S", listOf(entry("A", focused = true))))
        assertEquals("S. A", setup.last())
        setup.screens.open(Screen("S", listOf(entry("A"), entry("B"), entry("C", focused = true))))
        assertEquals("S. C. Screen element 3 out of 3. Press Tab to navigate to the next element", setup.last())
    }

    @Test
    fun `candidates sort stably by rank`() {
        val setup = Setup()
        val screen = Screen("D", listOf(entry("A"), entry("B"), entry("C"), entry("Warning", hovered = true, rank = -10)))
        setup.screens.open(screen)
        assertEquals("D. Warning. Screen element 1 out of 4", setup.last())
        val stats = Screen("Statistics", listOf(entry("Done", hovered = true, rank = 1), entry("Tabs"), entry("List")))
        setup.screens.open(stats)
        assertEquals("Statistics. Done. Screen element 3 out of 3", setup.last())
    }

    @Test
    fun `nothing selected after the screen usage was spoken`() {
        val setup = Setup()
        val screen = Screen("S", listOf(entry("A"), entry("B")))
        setup.screens.open(screen)
        setup.screens.mouseAction()
        setup.now = 2201
        setup.screens.frame()
        assertEquals(listOf("S. Use mouse cursor or Tab button to select element"), setup.backend.spoken)
    }

    @Test
    fun `chat screen narrates its own parts, the typed message as a nested title, and again on resize`() {
        val setup = Setup()
        var message: String? = null
        val chat = object : NarratableScreen {
            override val narrationTitle = "Chat"
            override val narrateNavigation = false
            override val narratesOnResize = true
            override fun narratables() = emptyList<NarratableEntry>()
            override fun narrateTitle(output: NarrationOutput) = WidgetNarration.chatScreen(output, narrationTitle, "U", message)
        }
        setup.screens.open(chat)
        assertEquals("Chat. U", setup.last())
        message = "Message: hi"
        for (time in listOf(100L, 160L, 220L)) {
            setup.now = time
            setup.screens.keyboardAction()
        }
        setup.now = 421
        setup.screens.frame()
        assertEquals(listOf("Chat. U", "Message: hi"), setup.backend.spoken)
        setup.screens.resized()
        assertEquals("Chat. Message: hi. U", setup.last())
    }

    companion object {

        fun entry(title: String, focused: Boolean = false, hovered: Boolean = false, rank: Int = 0) = NarratableEntry(title, focused, hovered, rank = rank) { it.add(NarrationElements.TITLE, title) }
    }
}
