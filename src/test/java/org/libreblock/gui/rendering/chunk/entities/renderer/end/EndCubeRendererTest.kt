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

package org.libreblock.gui.rendering.chunk.entities.renderer.end

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.data.world.time.WorldTime

class EndCubeRendererTest {

    @Test
    fun `first portal layer`() {
        val uv = EndCubeRenderer.layerUV(1, 0.5f, 0.5f, 0.0f)
        assertEquals(10.02005f, uv.x, 1.0E-4f)
        assertEquals(2.97364f, uv.y, 1.0E-4f)
    }

    @Test
    fun layers() {
        assertEquals(15, EndCubeRenderer.PORTAL_LAYERS)
        assertEquals(16, EndCubeRenderer.GATEWAY_LAYERS)
        assertEquals(16, EndCubeRenderer.COLORS.size)
        assertEquals(0.022087f, EndCubeRenderer.COLORS[0].x)
        assertEquals(0.661491f, EndCubeRenderer.COLORS[15].z)
    }

    @Test
    fun `game time`() {
        assertEquals(5.5f / 24000.0f, WorldTime.shaderTime(24005L, 0.5f), 1.0E-9f)
        assertEquals(0.00022917f, WorldTime.shaderTime(24005L, 0.5f), 1.0E-8f)
    }
}
