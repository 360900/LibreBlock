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

package org.libreblock.data.world.map

import org.libreblock.data.container.stack.ItemComponents.MapPostProcessing
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors

object MapTooltip {
    val UNKNOWN = minecraft("filled_map.unknown")
    val ID = minecraft("filled_map.id")
    val LOCKED = minecraft("filled_map.locked")
    val SCALE = minecraft("filled_map.scale")
    val LEVEL = minecraft("filled_map.level")
    const val MAX_SCALE = 4

    data class Line(val key: ResourceLocation, val args: List<Any> = emptyList())

    fun lines(mapId: Int, record: MapRecord?, customName: Boolean, post: MapPostProcessing?, advanced: Boolean): List<Line> {
        if (record == null) return listOf(Line(UNKNOWN))
        val lines = ArrayList<Line>(4)
        if (!customName && post == null) lines += Line(ID, listOf(mapId))
        if (record.locked || post == MapPostProcessing.LOCK) lines += Line(LOCKED)
        if (advanced) {
            val level = minOf(record.scale + if (post == MapPostProcessing.SCALE) 1 else 0, MAX_SCALE)
            lines += Line(SCALE, listOf(1 shl level))
            lines += Line(LEVEL, listOf(level, MAX_SCALE))
        }
        return lines
    }

    fun lines(stack: ItemStack, maps: WorldMaps?, advanced: Boolean): List<Line>? {
        val id = stack.components.mapId ?: return null
        return lines(id, maps?.get(id), stack.components.customName != null, stack.components.mapPostProcessing, advanced)
    }

    fun format(translator: Translator, lines: List<Line>): List<ChatComponent> = lines.map {
        translator.forceTranslate(it.key, TextComponent("").color(ChatColors.GRAY), false, null, *it.args.toTypedArray())
    }
}
