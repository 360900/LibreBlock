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

package org.libreblock.gui.rendering.util.mesh.integrated

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderTestUtil
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Screen-space debug lines carry their own pixel width factor and color (rendering/camera rule 70, ui/debug-overlay 8.2). */
@Test(groups = ["rendering_lines"], dependsOnGroups = ["rendering"])
class ScreenLineMeshBuilderIT {
    private val stride = 9

    fun `line vertices carry width and color`() {
        val builder = ScreenLineMeshBuilder(RenderTestUtil.context)
        val red = RGBAColor(0xFF, 0x00, 0x00, 0xFF)
        builder.addLine(Vec3f(0.0f, 0.0f, 0.0f), Vec3f(0.0f, 2.0f, 0.0f), 4.0f, red)
        assertEquals(builder.data.size, 4 * stride)
        for (vertex in 0 until 4) {
            assertEquals(builder.data[vertex * stride + 4], 1.0f)
            assertEquals(builder.data[vertex * stride + 7], 4.0f)
            assertEquals(builder.data[vertex * stride + 8].toRawBits(), red.rgba.buffer().toRawBits())
        }
        builder.drop()
    }

    fun `box has twelve edges`() {
        val builder = ScreenLineMeshBuilder(RenderTestUtil.context)
        builder.addBox(Vec3f(0.0f, 0.0f, 0.0f), Vec3f(1.0f, 2.0f, 1.0f), 1.0f, RGBAColor(0xFF, 0xFF, 0xFF, 0xFF))
        assertEquals(builder.data.size, 12 * 4 * stride)
        builder.drop()
    }

    fun `point has four numbered corners without direction`() {
        val builder = ScreenLineMeshBuilder(RenderTestUtil.context)
        builder.addPoint(Vec3f(1.0f, 2.0f, 3.0f), 0.8f, RGBAColor(0xFF, 0xFF, 0xFF, 0xFF))
        assertEquals(builder.data.size, 4 * stride)
        for (vertex in 0 until 4) {
            assertEquals((0 until 6).map { builder.data[vertex * stride + it] }, listOf(1.0f, 2.0f, 3.0f, 0.0f, 0.0f, 0.0f))
            assertEquals(builder.data[vertex * stride + 6], vertex.toFloat())
            assertEquals(builder.data[vertex * stride + 7], 0.8f)
        }
        builder.drop()
    }

    fun `zero length line adds nothing`() {
        val builder = ScreenLineMeshBuilder(RenderTestUtil.context)
        builder.addLine(Vec3f(1.0f, 1.0f, 1.0f), Vec3f(1.0f, 1.0f, 1.0f), 1.0f, RGBAColor(0xFF, 0xFF, 0xFF, 0xFF))
        assertEquals(builder.data.size, 0)
        builder.drop()
    }
}
