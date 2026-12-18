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

package org.libreblock.gui.rendering.gui.hud.elements.other.debug

import org.libreblock.data.registries.blocks.flags.FluidContent
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.positions.BlockPosition

/** The lines of the targeted fluid debug entries, see spec `other/gaps-5` Part 4. */
object DebugFluid {
    val HIGHLIGHT = RGBColor(0xFFFFFF)
    val TRUE = RGBColor(0x00FF00)
    val FALSE = RGBColor(0xFF0000)

    fun id(fluid: FluidContent): ResourceLocation = when (fluid.kind) {
        FluidKind.NONE -> minecraft("empty")
        FluidKind.WATER -> minecraft("water")
        FluidKind.LAVA -> minecraft("lava")
        FluidKind.OTHER -> fluid.fluid ?: minecraft("empty")
    }

    private fun highlight(value: Any) = TextComponent(value.toString()).color(HIGHLIGHT)

    /** Statement 30: the facts for the fluid state [fluid] at the hit position [position]. */
    fun state(builder: DebugGroupBuilder, position: BlockPosition, fluid: FluidContent) {
        builder.fact(DebugGroups.LOOKING_AT_FLUID, "Coordinates", BaseComponent(highlight(position.x), TextComponent(", "), highlight(position.y), TextComponent(", "), highlight(position.z)))
        builder.fact(DebugGroups.LOOKING_AT_FLUID, "Type", highlight(id(fluid)))
        if (fluid.empty) return
        builder.fact(DebugGroups.LOOKING_AT_FLUID, "level", highlight(fluid.level))
        builder.fact(DebugGroups.LOOKING_AT_FLUID, "source", TextComponent(fluid.source.toString()).color(if (fluid.source) TRUE else FALSE))
    }

    /** Statement 31: one plain line per tag in [tags], which the overlay sorts by tag id where 26.4 has no stable order. */
    fun tags(builder: DebugGroupBuilder, tags: Collection<ResourceLocation>) {
        for (tag in tags) builder.line(DebugGroups.LOOKING_AT_FLUID, "#$tag")
    }
}
