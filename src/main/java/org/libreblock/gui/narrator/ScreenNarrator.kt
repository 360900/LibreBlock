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

/** A candidate the narrator can select, with its state at the time of narration; candidates sort by [rank] (ui/narration 11). */
class NarratableEntry(val element: Any, val focused: Boolean, val hovered: Boolean, val rank: Int = 0, val narrate: (NarrationOutput) -> Unit) {

    companion object {

        /** A widget narrated by its own rules (ui/narration 15 to 35b), or by its label. */
        fun widget(element: Element, focused: Boolean, hovered: Boolean, rank: Int = 0) = NarratableEntry(element, focused, hovered, rank) {
            if (element is NarratableWidget) element.narrate(it, focused) else it.add(NarrationElements.TITLE, label(element))
        }

        private fun label(element: Element) = when (element) {
            is AbstractButtonElement -> element.textElement.chatComponent.plain
            is TextBoxElement -> element.value
            else -> ""
        }
    }
}

/** A widget that writes its own parts at the depth of [NarrationOutput]. */
interface NarratableWidget {
    fun narrate(output: NarrationOutput, focused: Boolean)
}

/** A list row that narrates itself. */
interface Narratable {
    fun narratable(): NarratableEntry
}

/** A row of a selection list (ui/narration 21): its text and whether it is the selected row. */
interface NarratableRow {
    val rowSelected: Boolean
    val rowHovered: Boolean get() = false
    fun rowTitle(output: NarrationOutput): String

    companion object {

        /** One candidate for a whole selection list: the hovered row unless the trigger is keyboard, else the selected (or focused) row. */
        fun list(list: Any, rows: List<NarratableRow>, focused: NarratableRow?, hovered: NarratableRow?, rank: Int = 0) = NarratableEntry(list, focused != null, hovered != null, rank) { output ->
            val row = WidgetNarration.narratedRow(output.trigger, hovered, rows.firstOrNull { it.rowSelected } ?: focused)
            WidgetNarration.selectionList(output, row?.rowTitle(output), rows.indexOf(row), rows.size, focused != null)
        }
    }
}

interface NarratableScreen {
    val narrationTitle: String
    val narrateNavigation: Boolean get() = true

    /** Whether a resize re-runs the show step and so a full pass (ui/narration 6). */
    val narratesOnResize: Boolean get() = false

    /** The active candidates in the order they were added (ui/narration 11, 12). */
    fun narratables(): List<NarratableEntry>

    fun narrateTitle(output: NarrationOutput) = output.add(NarrationElements.TITLE, narrationTitle)

    /** Replaces the screen usage hint while it is open, or null for the default. */
    fun narrationUsage(output: NarrationOutput): String? = null
}

/** Narration of the open screen (ui/social-accessibility 2.4 and 2.5, ui/narration 2 and 3). */
class ScreenNarrator(private val narrator: Narrator, private val keyboard: () -> Boolean = { false }, private val clock: () -> Long = System::currentTimeMillis) {
    val schedule = NarrationSchedule()
    private val selector = NarrationSelector<Any>()
    private val collector = NarrationCollector()
    var screen: NarratableScreen? = null
        private set

    /** A screen was shown: a full system pass (ui/narration 6). */
    fun open(screen: NarratableScreen?) {
        this.screen = screen ?: return
        if (narrator.backend.active) narrate(screen, false, NarrationTriggers.SYSTEM)
        schedule.init(clock(), keyboard())
    }

    fun close(screen: NarratableScreen?) {
        if (this.screen === screen) this.screen = null
    }

    /** The window was resized: only some screens narrate again (ui/narration 6). */
    fun resized() {
        screen?.takeIf { it.narratesOnResize }?.let { open(it) }
    }

    /** An extra pass of changed parts with system trigger (ui/narration 10). */
    fun changed(screen: NarratableScreen) {
        if (this.screen === screen && narrator.backend.active) narrate(screen, true, NarrationTriggers.SYSTEM)
    }

    /** A pass of changed parts with system trigger for [screen] while it is being built, before it is shown (ui/narration). */
    fun building(screen: NarratableScreen) {
        if (narrator.backend.active) narrate(screen, true, NarrationTriggers.SYSTEM)
    }

    fun keyboardAction() {
        schedule.keyboard(clock())
    }

    fun mouseAction() {
        schedule.mouseAction(clock())
    }

    fun mouseMove() {
        schedule.mouseMove(clock())
    }

    fun enabled(trigger: NarrationTriggers) = schedule.enabled(clock(), trigger)

    fun frame() {
        val screen = screen ?: return
        val trigger = schedule.poll(clock(), narrator.backend.active) ?: return
        narrate(screen, true, trigger)
    }

    fun narrate(screen: NarratableScreen, onlyChanged: Boolean, trigger: NarrationTriggers) {
        collector.update(trigger, narrator.translator) { build(screen, trigger, it) }
        narrator.say(NarratorChannels.SYSTEM_NOW, collector.collect(!onlyChanged))
    }

    private fun build(screen: NarratableScreen, trigger: NarrationTriggers, output: NarrationOutput) {
        screen.narrateTitle(output)
        val entries = screen.narratables().sortedBy { it.rank }
        val selected = selector.select(entries.map { it.element }, trigger) { element -> entries.first { it.element === element }.let { NarrationPriorities.of(it.focused, it.hovered, trigger) } }
        if (selected == null) {
            if (screen.narrateNavigation) output.add(NarrationElements.USAGE, screen.narrationUsage(output) ?: output.tr("narrator.screen.usage"))
            return
        }
        if (entries.size > 1) {
            output.add(NarrationElements.POSITION, output.tr("narrator.position.screen", selected.index + 1, entries.size))
            if (selected.priority == NarrationPriorities.FOCUSED) output.add(NarrationElements.USAGE, screen.narrationUsage(output) ?: output.tr("narration.component_list.usage"))
        }
        entries[selected.index].narrate(output.nest())
    }
}
