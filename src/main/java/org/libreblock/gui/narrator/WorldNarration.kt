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

import org.libreblock.gui.narrator.WidgetNarration.join

/** Screen-specific texts of world, telemetry and test block screens (spec ui/narration statements 35a and 55). */
object WorldNarration {
    const val FLAT = "createWorld.customize.flat."

    /** Statement 55 (c): the seed box title with the seed hint in the same fragment. */
    fun seedBox(output: NarrationOutput, name: String, text: String) = join(WidgetNarration.editBoxTitle(output, name, text), output.tr("selectWorld.seedInfo"))

    private fun value(output: NarrationOutput, on: Boolean) = output.tr(if (on) "options.on" else "options.off")

    /** Statement 55 (d): a switch grid button whose own name is empty; the experiments screen appends the [description]. */
    fun switch(output: NarrationOutput, label: String, on: Boolean, enabled: Boolean, focused: Boolean, description: String? = null, tooltip: String? = null) {
        val title = join(label, WidgetNarration.buttonTitle(output, ": " + value(output, on)))
        output.add(NarrationElements.TITLE, if (description == null) title else join(title, description))
        WidgetNarration.tooltip(output, tooltip)
        if (enabled) output.add(NarrationElements.USAGE, output.tr(if (focused) "narration.cycle_button.usage.focused" else "narration.cycle_button.usage.hovered", value(output, !on)))
    }

    /** Statement 55 (g): the rule description, a line feed and the default, or the default alone. */
    fun ruleNarration(output: NarrationOutput, description: String?, default: String): String {
        val text = output.tr("editGamerule.default", default)
        return if (description == null) text else description + "\n" + text
    }

    /** Statement 55 (g): a boolean rule's button title. */
    fun booleanRule(output: NarrationOutput, name: String, value: String, narration: String) = WidgetNarration.buttonTitle(output, output.tr("options.generic_value", name, value)) + "\n" + narration

    /** Statement 55 (g): an integer rule's edit box title, its name being the rule name, the narration text and line feeds. */
    fun integerRule(output: NarrationOutput, name: String, value: String, narration: String) = WidgetNarration.editBoxTitle(output, name + "\n" + narration + "\n", value)

    /** Statement 55 (i): the superflat layer list header row. */
    fun flatHeader(output: NarrationOutput) = join(output.tr(FLAT + "tile"), output.tr(FLAT + "height"))

    /** Statement 55 (i): a layer row; without a display item it narrates the empty string. */
    fun flatLayer(output: NarrationOutput, item: String?, height: Int) = if (item == null) "" else join(RowNarration.select(output, item), output.tr(FLAT + "height"), height.toString())

    /** Statement 55 (k): the biome name, or its id when the language has no name. */
    fun biome(output: NarrationOutput, name: String?, id: String) = RowNarration.select(output, name ?: id)

    /** A telemetry event of statement 35a (b): its id, whether it is required and its property ids. */
    class TelemetryEvent(val id: String, val required: Boolean, val properties: List<String>)

    /** Statement 35a (b): every event's header, description, property heading and property titles, each followed by a line feed. */
    fun telemetry(output: NarrationOutput, events: List<TelemetryEvent>, optIn: Boolean): String {
        val text = StringBuilder()
        for (event in events.sortedBy { !it.required }) {
            val title = output.tr("telemetry.event.${event.id}.title")
            val header = when {
                event.required -> output.tr("telemetry.event.required", title)
                optIn -> output.tr("telemetry.event.optional", title)
                else -> output.tr("telemetry.event.optional.disabled", title)
            }
            text.append(header).append('\n')
            text.append(output.tr("telemetry.event.${event.id}.description")).append('\n')
            text.append(output.tr("telemetry_info.property_title")).append('\n')
            for (property in event.properties) text.append(output.tr("telemetry.property.$property.title")).append('\n')
        }
        return text.toString()
    }

    /** Statement 35a (c): a status message, preceded by the block's error message and two line feeds. */
    fun testStatus(output: NarrationOutput, status: String, error: String?) = if (error == null) status else output.tr("test_instance.description.failed", error) + "\n\n" + status
}
