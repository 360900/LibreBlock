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

import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.gui.narrator.NarrationElements.HINT
import org.libreblock.gui.narrator.NarrationElements.POSITION
import org.libreblock.gui.narrator.NarrationElements.TITLE
import org.libreblock.gui.narrator.NarrationElements.USAGE

/** The state a cycle button narrates (ui/narration 16, 17): [next] is the label after one forward step. */
class CycleNarration(val name: String, val value: String, val next: String, val showsName: Boolean = true)

/** The parts each widget type writes at the depth of its output (spec ui/narration section 4). */
object WidgetNarration {
    const val SEPARATOR = ". "

    enum class Directions(val key: String) {
        ANY("narration.group_navigation.usage.direction.any"),
        HORIZONTAL("narration.group_navigation.usage.direction.horizontal"),
        VERTICAL("narration.group_navigation.usage.direction.vertical"),
    }

    fun buttonTitle(output: NarrationOutput, label: String) = output.tr("gui.narrate.button", label)

    fun tooltip(output: NarrationOutput, text: String?) {
        if (text != null) output.add(HINT, text)
    }

    private fun usage(output: NarrationOutput, enabled: Boolean, focused: Boolean, focusedKey: String, hoveredKey: String, vararg data: Any?) {
        if (enabled) output.add(USAGE, output.tr(if (focused) focusedKey else hoveredKey, *data))
    }

    /** Statement 15: [title] is the full title, `gui.narrate.button` around the label unless the screen replaces it. */
    fun button(output: NarrationOutput, title: String, enabled: Boolean, focused: Boolean, tooltip: String? = null) {
        output.add(TITLE, title)
        tooltip(output, tooltip)
        usage(output, enabled, focused, "narration.button.usage.focused", "narration.button.usage.hovered")
    }

    /** A cycle button: "name: value" as title, or the name alone for icon-only buttons ([icon]); a screen may replace the [title]. */
    fun cycle(output: NarrationOutput, cycle: CycleNarration, enabled: Boolean, focused: Boolean, tooltip: String? = null, icon: Boolean = false, title: String? = null) {
        output.add(TITLE, title ?: buttonTitle(output, if (icon) cycle.name else output.tr("options.generic_value", cycle.name, cycle.value)))
        tooltip(output, tooltip)
        val next = if (cycle.showsName || icon) output.tr("options.generic_value", cycle.name, cycle.next) else cycle.next
        usage(output, enabled, focused, "narration.cycle_button.usage.focused", "narration.cycle_button.usage.hovered", next)
    }

    /** Statement 18: [adjusting] is the value-changing mode. */
    fun slider(output: NarrationOutput, label: String, enabled: Boolean, focused: Boolean, adjusting: Boolean, tooltip: String? = null) {
        output.add(TITLE, output.tr("gui.narrate.slider", label))
        tooltip(output, tooltip)
        if (!enabled) return
        output.add(USAGE, output.tr(when {
            !focused -> "narration.slider.usage.hovered"
            adjusting -> "narration.slider.usage.focused"
            else -> "narration.slider.usage.focused.keyboard_cannot_change_value"
        }))
    }

    /** Statement 19. */
    fun checkbox(output: NarrationOutput, label: String, checked: Boolean, enabled: Boolean, focused: Boolean, tooltip: String? = null) {
        output.add(TITLE, buttonTitle(output, label))
        tooltip(output, tooltip)
        val state = if (checked) "uncheck" else "check"
        usage(output, enabled, focused, "narration.checkbox.usage.focused.$state", "narration.checkbox.usage.hovered.$state")
    }

    /** Statement 19: the screen's tooltip is kept only when the label needs more than 2 lines. */
    fun checkboxTooltip(tooltip: String?, lines: Int) = tooltip?.takeIf { lines > 2 }

    /** Statement 20: the full text, never the hint and never masked. */
    fun editBoxTitle(output: NarrationOutput, name: String, text: String) = output.tr("gui.narrate.editBox", name, text)

    fun editBox(output: NarrationOutput, name: String, text: String, tooltip: String? = null) {
        output.add(TITLE, editBoxTitle(output, name, text))
        tooltip(output, tooltip)
    }

    /** Statements 34, 35a: the text as title and nothing else. */
    fun text(output: NarrationOutput, text: String) = output.add(TITLE, text)

    /** Statement 35. */
    fun item(output: NarrationOutput, name: String, tooltip: String?) {
        output.add(TITLE, output.tr("narration.item", name))
        tooltip(output, tooltip)
    }

    /** Statement 21: the narrated row is the hovered row unless the trigger is keyboard or none is hovered, then the selected row. */
    fun <T> narratedRow(trigger: NarrationTriggers, hovered: T?, selected: T?) = if (trigger != NarrationTriggers.KEYBOARD && hovered != null) hovered else selected

    /** Statement 21: the row title, its position among [count] rows one level deeper and the usage while the list has focus. */
    fun selectionList(output: NarrationOutput, title: String?, index: Int, count: Int, focused: Boolean, hint: String? = null) {
        if (title == null) return
        output.add(TITLE, title)
        if (hint != null) output.add(HINT, hint)
        if (count > 1) output.nest().add(POSITION, output.tr("narrator.position.list", index + 1, count))
        if (focused) output.add(USAGE, output.tr("narration.selection.usage"))
    }

    /**
     * Statement 21: the hovered row from the pointer truncated to integers, the first row in list order containing it,
     * only while the list is active, the last input was the mouse and the point is inside the list rectangle.
     */
    fun hoveredRow(list: IntArray, rows: List<IntArray>, x: Double, y: Double, active: Boolean, mouse: Boolean): Int? {
        if (!active || !mouse) return null
        val px = x.toInt()
        val py = y.toInt()
        fun inside(rect: IntArray) = px >= rect[0] && py >= rect[1] && px < rect[0] + rect[2] && py < rect[1] + rect[3]
        if (!inside(list)) return null
        return rows.indexOfFirst { inside(it) }.takeIf { it >= 0 }
    }

    /**
     * Statement 22: the picked widget of the narrated row at depth + 2, its place among the row's [widgets] at depth + 1
     * and the row's place among [rows] at the list's depth.
     */
    fun widgetRow(output: NarrationOutput, widget: ((NarrationOutput) -> Unit)?, widgetIndex: Int, widgets: Int, row: Int, rows: Int) {
        if (widget != null) {
            val deeper = output.nest()
            widget(deeper.nest())
            if (widgets > 1) deeper.add(POSITION, output.tr("narrator.position.object_list", widgetIndex + 1, widgets))
        }
        if (rows > 1) output.add(POSITION, output.tr("narrator.position.list", row + 1, rows))
    }

    /**
     * Statement 23: [hint] is the tab's extra narration (empty except for loading tabs), replaced by the tooltip narration when present;
     * [bar] names a named bar; [index] counts every tab of the bar in its order.
     */
    fun tab(output: NarrationOutput, label: String, hint: String, tooltip: String?, index: Int, count: Int, bar: String?, focused: Boolean, mac: Boolean = PlatformInfo.OS == OSTypes.MAC) {
        output.add(TITLE, output.tr("gui.narrate.tab", label))
        output.add(HINT, hint)
        tooltip(output, tooltip)
        if (count > 1) output.nest().add(POSITION, if (bar == null) output.tr("narrator.position.tab", index + 1, count) else output.tr("narrator.position.tab.named", bar, output.tr("narrator.position.tab.index", index + 1, count)))
        if (focused) output.add(USAGE, output.tr(if (mac) "narration.tab_navigation.mac.usage" else "narration.tab_navigation.usage"))
    }

    /** Statement 26: grid position of member [index] among [count] in [columns] columns, or null when there is at most one member. */
    fun gridPosition(output: NarrationOutput, columns: Int, count: Int, index: Int): String? {
        if (count <= 1) return null
        return output.tr("narrator.position.grid", index % columns + 1, minOf(columns, count), index / columns + 1, (count + columns - 1) / columns)
    }

    /** Statement 26: list position with the group's [key], or null when there is at most one member. */
    fun listPosition(output: NarrationOutput, key: String, count: Int, index: Int) = if (count <= 1) null else output.tr(key, index + 1, count)

    /** Statement 26: the group usage with its direction, or null when there is at most one member. */
    fun groupUsage(output: NarrationOutput, key: String, direction: Directions, count: Int) = if (count <= 1) null else output.tr(key, output.tr(direction.key))

    /** Statement 24: a scrollable group narrates its child one level deeper, then its position and, while focused, its usage. */
    fun group(output: NarrationOutput, child: (NarrationOutput) -> Unit, position: String?, usage: String?, focused: Boolean) {
        child(output.nest())
        if (position != null) output.add(POSITION, position)
        if (focused && usage != null) output.add(USAGE, usage)
    }

    /**
     * Statement 52: the world loading screen writes an empty title, then, while the server progress is known, the percentage in the same pass,
     * so the percentage counts as changed on every pass.
     */
    fun loadingTitle(output: NarrationOutput, progress: Float?) {
        output.add(TITLE, "")
        if (progress != null) output.add(TITLE, output.tr("loading.progress", (progress * 100.0f).toInt()))
    }

    const val LOADING_NARRATION_MS = 2000L

    /** Statement 54: the speech for a chosen command suggestion, with its tooltip when it has one. */
    fun suggestion(translate: (String, Array<out Any?>) -> String, index: Int, count: Int, text: String, tooltip: String?) =
        if (tooltip == null) translate("narration.suggestion", arrayOf<Any?>(index + 1, count, text)) else translate("narration.suggestion.tooltip", arrayOf<Any?>(index + 1, count, text, tooltip))

    /** Statement 51, ui/chat 29: the chat screen's whole part list, the input as a nested title while it is not empty. */
    fun chatScreen(output: NarrationOutput, title: String, usage: String, message: String?) {
        output.add(TITLE, title)
        output.add(USAGE, usage)
        if (message != null) output.nest().add(TITLE, message)
    }

    /** Joins title and extra text as one fragment, "A. B" (statement 47). */
    fun join(vararg parts: String) = parts.joinToString(SEPARATOR)
}
