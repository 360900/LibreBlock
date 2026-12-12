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

import org.junit.jupiter.api.Test
import org.libreblock.data.registries.blocks.flags.FluidContent
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.positions.BlockPosition
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** other/gaps-5 test vectors, Part 4. */
class DebugFluidTest {

    private fun facts(position: BlockPosition, fluid: FluidContent): List<DebugFact> {
        val builder = DebugGroupBuilder()
        DebugFluid.state(builder, position, fluid)
        val group = builder.build(null).single()
        assertEquals(DebugGroups.LOOKING_AT_FLUID, group.type)
        assertTrue(group.lines.isEmpty())
        return group.facts
    }

    private fun List<DebugFact>.text() = map { "${it.name}: ${it.value.message}" }
    private fun ChatComponent.parts(): List<TextComponent> = if (this is BaseComponent) parts.flatMap { it.parts() } else listOf(this as TextComponent)

    @Test
    fun `water source`() {
        val facts = facts(BlockPosition(10, 62, -3), FluidContent(FluidKind.WATER, true, 8, false))
        assertEquals(listOf("Coordinates: 10, 62, -3", "Type: minecraft:water", "level: 8", "source: true"), facts.text())
        val coordinates = facts[0].value.parts()
        assertEquals(listOf("10", ", ", "62", ", ", "-3"), coordinates.map { it.message })
        assertEquals(listOf(DebugFluid.HIGHLIGHT.rgba(), null, DebugFluid.HIGHLIGHT.rgba(), null, DebugFluid.HIGHLIGHT.rgba()), coordinates.map { it.color })
        assertEquals(DebugFluid.HIGHLIGHT.rgba(), facts[1].value.parts().single().color)
        assertEquals(DebugFluid.HIGHLIGHT.rgba(), facts[2].value.parts().single().color)
        assertEquals(0x00FF00, DebugFluid.TRUE.rgb)
        assertEquals(DebugFluid.TRUE.rgba(), facts[3].value.parts().single().color)
    }

    @Test
    fun `falling water`() {
        val facts = facts(BlockPosition(0, 0, 0), FluidContent(FluidKind.WATER, false, 8, true))
        assertEquals(listOf("level: 8", "source: false"), facts.text().drop(2))
        assertEquals(0xFF0000, DebugFluid.FALSE.rgb)
        assertEquals(DebugFluid.FALSE.rgba(), facts[3].value.parts().single().color)
    }

    @Test
    fun `flowing lava`() {
        assertEquals(listOf("Type: minecraft:lava", "level: 3", "source: false"), facts(BlockPosition(0, 0, 0), FluidContent(FluidKind.LAVA, false, 3, false)).text().drop(1))
    }

    @Test
    fun `a dry block shows the empty fluid`() {
        assertEquals(listOf("Coordinates: 0, 64, 0", "Type: minecraft:empty"), facts(BlockPosition(0, 64, 0), FluidContent.EMPTY).text())
    }

    @Test
    fun `tags are plain lines and none adds no group`() {
        val builder = DebugGroupBuilder()
        DebugFluid.tags(builder, emptyList())
        assertTrue(builder.build(null).isEmpty())
        DebugFluid.tags(builder, listOf(minecraft("water"), minecraft("supports_frogspawn")))
        val group = builder.build(null).single()
        assertEquals(listOf("#minecraft:water", "#minecraft:supports_frogspawn"), group.lines.map { it.message })
        assertNull((group.lines[0] as TextComponent).color)
        assertTrue(group.facts.isEmpty())
    }

    @Test
    fun `facts come before the tag lines`() {
        val builder = DebugGroupBuilder()
        DebugFluid.tags(builder, listOf(minecraft("water")))
        DebugFluid.state(builder, BlockPosition(1, 2, 3), FluidContent.WATER_SOURCE)
        val group = builder.build(null).single()
        assertEquals(4, group.facts.size)
        assertEquals(1, group.lines.size)
    }
}
