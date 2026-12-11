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

import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement

/** A widget the narrator can select, with its state at the time of narration. */
class NarratableEntry(val element: Any, val focused: Boolean, val hovered: Boolean, val narrate: (NarrationOutput) -> Unit) {

    companion object {

        /** A focusable widget narrated by its label. */
        fun widget(element: Element, focused: Boolean, hovered: Boolean) = NarratableEntry(element, focused, hovered) { it.add(NarrationElements.TITLE, label(element)) }

        private fun label(element: Element) = when (element) {
            is AbstractButtonElement -> element.textElement.chatComponent.message
            is TextBoxElement -> element.value
            else -> ""
        }
    }
}

/** A list row that narrates itself. */
interface Narratable {
    fun narratable(): NarratableEntry
}

interface NarratableScreen {
    val narrationTitle: String
    val narrateNavigation: Boolean get() = true
    fun narratables(): List<NarratableEntry>
}

/** Narration of the open screen (ui/social-accessibility 2.4 and 2.5). */
class ScreenNarrator(private val narrator: Narrator, private val clock: () -> Long = System::currentTimeMillis) {
    val schedule = NarrationSchedule()
    private val selector = NarrationSelector<Any>()
    private val collector = NarrationCollector()
    var keyboard = false
    var screen: NarratableScreen? = null
        private set

    fun open(screen: NarratableScreen?) {
        this.screen = screen ?: return
        narrate(screen, false, NarrationTriggers.SYSTEM)
        schedule.init(clock(), keyboard)
    }

    fun close(screen: NarratableScreen?) {
        if (this.screen === screen) this.screen = null
    }

    fun keyboardAction() {
        keyboard = true
        schedule.keyboard(clock())
    }

    fun mouseAction() {
        keyboard = false
        schedule.mouseAction(clock())
    }

    fun mouseMove() {
        keyboard = false
        schedule.mouseMove(clock())
    }

    fun enabled(trigger: NarrationTriggers) = schedule.enabled(clock(), trigger)

    fun frame() {
        val screen = screen ?: return
        val trigger = schedule.poll(clock(), narrator.active) ?: return
        narrate(screen, true, trigger)
    }

    fun narrate(screen: NarratableScreen, onlyChanged: Boolean, trigger: NarrationTriggers) {
        collector.update { build(screen, trigger, it) }
        narrator.say(NarratorChannels.SYSTEM_NOW, collector.collect(!onlyChanged))
    }

    private fun build(screen: NarratableScreen, trigger: NarrationTriggers, output: NarrationOutput) {
        output.add(NarrationElements.TITLE, screen.narrationTitle)
        val entries = screen.narratables()
        val selected = selector.select(entries.map { it.element }, trigger) { element -> entries.first { it.element === element }.let { NarrationPriorities.of(it.focused, it.hovered, trigger) } }
        if (selected == null) {
            if (screen.narrateNavigation) output.add(NarrationElements.USAGE, narrator.translate("narrator.screen.usage"))
            return
        }
        if (entries.size > 1) output.add(NarrationElements.POSITION, narrator.translate("narrator.position.screen", selected.index + 1, entries.size))
        if (selected.priority == NarrationPriorities.FOCUSED) output.add(NarrationElements.USAGE, narrator.translate("narration.component_list.usage"))
        entries[selected.index].narrate(output.nest())
    }
}
