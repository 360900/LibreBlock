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

package org.libreblock.gui.rendering.gui.hud.elements.other.debug

import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec.DebugSide

/** Group definitions of spec ui/debug-overlay, Data and identifiers. */
enum class DebugGroups(val title: String?, val accent: Int?, val preference: DebugSide?) {
    PRIORITY_LEFT(null, null, DebugSide.LEFT),
    PRIORITY_RIGHT(null, null, DebugSide.RIGHT),
    MISCELLANEOUS(null, null, null),
    HELP("Help", null, null),
    LIGHT("Light", 0xffff00, null),
    LOOKING_AT_BLOCK("Looking At Block", 0xcc00ff, null),
    LOOKING_AT_FLUID("Looking At Fluid", 0xffcc00, null),
    LOOKING_AT_ENTITY("Looking At Entity", 0x00ffcc, null),
    MEMORY("Memory", 0xff9b00, DebugSide.RIGHT),
    POSITION("Position", 0xffffff, DebugSide.LEFT),
    CHUNK_RENDERING("Chunk Rendering", 0xf0b0a0, null),
    PERFORMANCE_IMPACTORS("Performance Impactors", 0x00ff00, DebugSide.RIGHT),
    SYSTEM_SPECS("System Specs", 0xff0000, DebugSide.RIGHT),
    HEIGHTMAP("Heightmap", 0x00aaff, null),
    CHUNK_GENERATION("Chunk Generation", 0x99ff6a, null),
    ENTITY_SPAWN_COUNTS("Entity Spawn Counts", 0xff4744, null),
    ENVIRONMENT_ATTRIBUTE("Environment Attribute", null, null),
    ;
}

interface DebugCustomRenderer {
    val height: Int
    fun width(width: Int): Int
    fun render(canvas: HudCanvas, x: Int, y: Int)
}

class DebugFact(val name: String, val value: ChatComponent, val swatch: Int? = null)

class DebugGroup(val type: DebugGroups) {
    val lines: MutableList<ChatComponent> = mutableListOf()
    val facts: MutableList<DebugFact> = mutableListOf()
    val custom: MutableList<DebugCustomRenderer> = mutableListOf()

    val empty get() = lines.isEmpty() && facts.isEmpty() && custom.isEmpty()

    /** Box height of Behavior 3.6. */
    val height get() = (lines.size + facts.size) * 9 + (if (type.title != null) 9 else 0) + custom.sumOf { it.height }
}

/** Collects the lines of the enabled entries into groups (Behavior 3.1 to 3.4). */
class DebugGroupBuilder {
    val left = DebugGroup(DebugGroups.PRIORITY_LEFT)
    val right = DebugGroup(DebugGroups.PRIORITY_RIGHT)
    private val groups: MutableMap<DebugGroups, DebugGroup> = linkedMapOf()

    operator fun get(type: DebugGroups) = groups.getOrPut(type) { DebugGroup(type) }

    fun priority(line: String) {
        (if (left.lines.size > right.lines.size) right else left).lines += TextComponent(line)
    }

    fun line(line: String) = line(DebugGroups.MISCELLANEOUS, line)
    fun line(group: DebugGroups, line: String) = line(group, TextComponent(line))
    fun line(group: DebugGroups, line: ChatComponent) {
        this[group].lines += line
    }

    fun fact(group: DebugGroups, name: String, value: String, swatch: Int? = null) = fact(group, name, TextComponent(value), swatch)
    fun fact(group: DebugGroups, name: String, value: ChatComponent, swatch: Int? = null) {
        this[group].facts += DebugFact(name, value, swatch)
    }

    fun custom(group: DebugGroups, renderer: DebugCustomRenderer) {
        this[group].custom += renderer
    }

    /** Groups after the priority groups: insertion order, Miscellaneous last, then Help. */
    fun build(help: List<String>?): List<DebugGroup> {
        val result = groups.values.filter { it.type != DebugGroups.MISCELLANEOUS }.toMutableList()
        groups[DebugGroups.MISCELLANEOUS]?.let { result += it }
        if (help != null) result += DebugGroup(DebugGroups.HELP).apply { help.mapTo(lines) { TextComponent(it) } }
        return result
    }
}
