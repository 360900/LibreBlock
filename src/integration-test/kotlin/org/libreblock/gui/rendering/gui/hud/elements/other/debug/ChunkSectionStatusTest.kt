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

import org.libreblock.data.world.chunk.LightTestingUtil.createEmptyChunk
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Cell colours of `minecraft:chunk_section_status`. */
@Test(groups = ["gui"], dependsOnGroups = ["block"])
class ChunkSectionStatusTest {

    fun `a filled column without lighting is pink`() {
        val chunk = createEmptyChunk(ChunkPosition(40, 40))
        chunk[InChunkPosition(2, 10, 3)] = IT.BLOCK_1
        chunk.light.enabled = false
        assertEquals(DebugHUDElement.chunkSectionCellColor(chunk, compiled = false, queued = false), 0xFFFFCCCC.toInt())
        assertEquals(DebugHUDElement.chunkSectionCellColor(chunk, compiled = true, queued = false), 0xFF00FF00.toInt())
        assertEquals(DebugHUDElement.chunkSectionCellColor(null, compiled = false, queued = false), 0xFFFF0000.toInt())
    }
}
