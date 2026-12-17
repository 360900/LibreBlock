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

package org.libreblock.gui.rendering

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.chunk.breaking.mesh.BreakingMeshBuilder
import org.libreblock.gui.rendering.chunk.entities.renderer.end.EndCubeRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.models.util.CuboidUtil
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.util.mesh.integrated.PositionOnlyMeshStruct
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["rendering"])
class RenderingFormatsTest {

    fun `end portal mesh is position only`() {
        val context = EntityRendererTestUtil.createContext()
        val mesh = EndCubeRenderer.cube(context, Directions.VALUES.toSet())!!
        val buffer = mesh.buffer as DummyVertexBuffer
        assertSame(PositionOnlyMeshStruct, buffer.struct)
        assertEquals(6 * 4 * 3, buffer.data.size)
        val shader = javaClass.getResourceAsStream("/assets/libreblock/rendering/shader/block_entities/end_portal/end_portal.vsh")!!.use { it.readAllBytes().decodeToString() }
        assertTrue("vinColor" !in shader)
    }

    fun `crumbling mesh stores white block colours`() {
        val context = EntityRendererTestUtil.createContext()
        val builder = BreakingMeshBuilder(context)
        val positions = CuboidUtil.positions(Directions.UP, Vec3f(0.0f), Vec3f(1.0f))
        builder.addQuad(Vec3f.EMPTY, positions, PackedUVArray(), Texture::class.java.allocate(), 0, RGBColor(255, 0, 0), IntArray(4))
        val buffer = builder.bake().buffer as DummyVertexBuffer
        assertEquals(6, builder.struct.floats)
        assertEquals(4 * 6, buffer.data.size)
        for (vertex in 0 until 4) {
            assertEquals(-1, buffer.data[vertex * 6 + 3].toRawBits())
        }
    }
}
