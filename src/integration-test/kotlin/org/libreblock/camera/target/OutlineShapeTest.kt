/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.camera.target

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.registries.blocks.base.RandomOffset
import org.libreblock.data.registries.blocks.flags.StateFlags
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.properties.offset.RandomOffsetBlock
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.versions.Versions
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Selection outline shapes use block/shapes rules, including the rules marked moved by the random offset. */
@Test(groups = ["raycasting"])
class OutlineShapeTest {

    fun `outline moves only shapes whose rule is moved by the offset`() {
        val session = createSession(1)
        session.registries.parent = CreativeTestUtil.vanilla
        val position = BlockPosition(1, 120, 2)

        val grass = session.registries.block[minecraft("short_grass")]!!.states.default
        session.world[position] = grass
        val grassBounds = StateFlags.bounds(session.camera.target.outline(grass, position)!!)!!
        assertEquals(grassBounds.min.x, position.x + 2.0 / 16.0, 1.0e-7)
        assertEquals(grassBounds.max.x, position.x + 14.0 / 16.0, 1.0e-7)
        assertEquals(grassBounds.min.y, position.y.toDouble(), 1.0e-7)
        assertEquals(grassBounds.max.y, position.y + 13.0 / 16.0, 1.0e-7)
        assertEquals(grassBounds.min.z, position.z + 2.0 / 16.0, 1.0e-7)
        assertEquals(grassBounds.max.z, position.z + 14.0 / 16.0, 1.0e-7)

        val flower = session.registries.block[minecraft("dandelion")]!!.states.default
        session.world[position] = flower
        val offset = RandomOffset(false).get(position.x, position.z)
        val flowerBounds = StateFlags.bounds(session.camera.target.outline(flower, position)!!)!!
        assertEquals(flowerBounds.min.x, position.x + offset.x + 5.0 / 16.0, 1.0e-7)
        assertEquals(flowerBounds.max.x, position.x + offset.x + 11.0 / 16.0, 1.0e-7)
        assertEquals(flowerBounds.min.y, position.y.toDouble(), 1.0e-7)
        assertEquals(flowerBounds.max.y, position.y + 10.0 / 16.0, 1.0e-7)
        assertEquals(flowerBounds.min.z, position.z + offset.z + 5.0 / 16.0, 1.0e-7)
        assertEquals(flowerBounds.max.z, position.z + offset.z + 11.0 / 16.0, 1.0e-7)
    }

    fun `outline fallback keeps the random offset without a block shapes entry`() {
        val session = createSession(1)
        val position = BlockPosition(1, 120, 2)
        val offsetKind = RandomOffset(true)
        val block = object : Block(libreblock("outline_offset_without_shapes"), BlockSettings(Versions.AUTOMATIC)), OutlinedBlock, RandomOffsetBlock {
            override val outlineShape = AABB(2.0 / 16.0, 0.0, 2.0 / 16.0, 14.0 / 16.0, 13.0 / 16.0, 14.0 / 16.0)
            override val randomOffset get() = offsetKind
        }
        val state = BlockState(block, emptyMap(), BlockStateFlags.of(block))
        val offset = offsetKind.get(position.x, position.z)
        val bounds = StateFlags.bounds(session.camera.target.outline(state, position)!!)!!
        assertEquals(bounds.min.x, position.x + offset.x + 2.0 / 16.0, 1.0e-7)
        assertEquals(bounds.max.x, position.x + offset.x + 14.0 / 16.0, 1.0e-7)
        assertEquals(bounds.min.y, position.y + offset.y, 1.0e-7)
        assertEquals(bounds.max.y, position.y + offset.y + 13.0 / 16.0, 1.0e-7)
        assertEquals(bounds.min.z, position.z + offset.z + 2.0 / 16.0, 1.0e-7)
        assertEquals(bounds.max.z, position.z + offset.z + 14.0 / 16.0, 1.0e-7)
    }
}
