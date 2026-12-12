/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.chunk.entities.renderer.golem

import de.bixilon.kutil.enums.inline.IntInlineSet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.blocks.properties.primitives.NamedProperty
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.versions.Versions

/** The statue reads the 26.4 `copper_golem_pose` property (data/block-states, Property domains). */
class CopperGolemStatueRendererTest {
    private class TestBlock : Block(minecraft("copper_golem_statue"), BlockSettings(Versions.AUTOMATIC))

    private val pose = NamedProperty("copper_golem_pose", listOf("standing", "sitting", "running", "star"))

    @Test
    fun `pose comes from copper_golem_pose`() {
        assertEquals("star", CopperGolemStatueRenderer.pose(BlockState(TestBlock(), mapOf(pose to "star"), IntInlineSet())))
        assertEquals("sitting", CopperGolemStatueRenderer.pose(BlockState(TestBlock(), mapOf(pose to "sitting"), IntInlineSet())))
    }

    @Test
    fun `a property named pose is not the statue pose`() {
        val other = NamedProperty("pose", listOf("standing", "star"))
        assertEquals("standing", CopperGolemStatueRenderer.pose(BlockState(TestBlock(), mapOf(other to "star"), IntInlineSet())))
    }
}
