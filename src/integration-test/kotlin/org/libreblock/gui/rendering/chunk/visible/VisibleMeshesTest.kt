/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.chunk.visible

import de.bixilon.kutil.enums.inline.IntInlineSet
import org.libreblock.data.world.chunk.ChunkSection
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.chunk.mesh.ChunkMesh
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshes
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypeMap
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypes
import org.libreblock.gui.rendering.system.dummy.buffer.DummyTexelBuffer
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** rendering/terrain rule 83 */
@Test(groups = ["chunk_renderer"])
class VisibleMeshesTest {

    private fun section(x: Int): ChunkMeshes {
        val meshes = ChunkMeshTypeMap()
        for (type in ChunkMeshTypes) meshes.data[type.ordinal] = ChunkMesh(DummyTexelBuffer(IntArray(0)), SectionPosition(x, 4, 0), 0)
        return ChunkMeshes(ChunkSection::class.java.allocate(), SectionPosition(x, 4, 0), InSectionPosition(0, 0, 0), InSectionPosition(15, 15, 15), IntInlineSet(), meshes, null)
    }

    fun `opaque layers keep the visible list order, translucent sections are turned around`() {
        // the visible list is not sorted by distance: the far section 5 comes before the near section 1
        val list = listOf(section(0), section(5), section(1), section(-3))
        val visible = VisibleMeshes()
        for (section in list) visible.add(section)
        visible.finish()

        for (type in arrayOf(ChunkMeshTypes.OPAQUE, ChunkMeshTypes.CUTOUT, ChunkMeshTypes.TEXT)) {
            assertEquals(visible.meshes[type.ordinal], list.map { it.meshes[type] }, type.name)
        }
        assertEquals(visible.meshes[ChunkMeshTypes.TRANSLUCENT.ordinal], list.reversed().map { it.meshes[ChunkMeshTypes.TRANSLUCENT] })
    }

    fun `rendered sections count every added section whatever layers it has`() {
        val water = ChunkMeshTypeMap().apply { data[ChunkMeshTypes.TRANSLUCENT.ordinal] = ChunkMesh(DummyTexelBuffer(IntArray(0)), SectionPosition(0, 4, 0), 0) }
        val visible = VisibleMeshes()
        visible.add(section(1))
        visible.add(ChunkMeshes(ChunkSection::class.java.allocate(), SectionPosition(0, 4, 0), InSectionPosition(0, 0, 0), InSectionPosition(15, 15, 15), IntInlineSet(), water, null))
        visible.finish()
        assertEquals(visible.sections, 2)
        assertEquals(visible.meshes[ChunkMeshTypes.OPAQUE.ordinal].size, 1)
    }
}
