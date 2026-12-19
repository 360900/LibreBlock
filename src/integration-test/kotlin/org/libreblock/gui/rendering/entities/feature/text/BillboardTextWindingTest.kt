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

package org.libreblock.gui.rendering.entities.feature.text

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Billboard text is laid out with Y down and flipped by the name tag matrix; its front triangles must still face the camera so back-face culling keeps them. */
@Test(groups = ["rendering"])
class BillboardTextWindingTest {

    /** The world-space normals of the front triangle of each quad [emit] adds, under the name tag matrix for [rotation]. */
    private fun normals(rotation: EntityRotation, emit: BillboardTextMeshBuilder.() -> Unit): List<Vec3f> {
        val context = GuiRenderTestUtil.create().context
        val builder = BillboardTextMeshBuilder(context)
        builder.emit()
        val data = builder.data.toArray()
        val index = builder.index.toArray()
        val floats = builder.struct.floats
        val perQuad = if (builder.primitive == PrimitiveTypes.QUAD) 4 else 6
        val matrix = NameTagLogic.matrix(Mat4f(), 0.0f, 0.0f, 0.0f, rotation.yaw, rotation.pitch, -5.0f, 0.0f).unsafe
        fun corner(vertex: Int) = matrix * Vec3f(data[vertex * floats], data[vertex * floats + 1], 0.0f)
        return (0 until index.size / perQuad).map { quad ->
            val a = corner(index[quad * perQuad])
            val b = corner(index[quad * perQuad + 1])
            val c = corner(index[quad * perQuad + 2])
            val u = b - a
            val v = c - a
            Vec3f(u.y * v.z - u.z * v.y, u.z * v.x - u.x * v.z, u.x * v.y - u.y * v.x)
        }
    }

    fun `glyphs and backgrounds face the camera`() {
        val white = GuiRenderTestUtil.create().context.textures.whiteTexture.texture
        for (rotation in listOf(EntityRotation(0.0f, 0.0f), EntityRotation(90.0f, 0.0f), EntityRotation(-135.0f, 30.0f), EntityRotation(180.0f, -60.0f))) {
            val normals = normals(rotation) {
                addQuad(Vec2f(-1.0f, -1.0f), Vec2f(10.0f, 9.0f), ChatColors.BLACK, null)
                addChar(Vec2f.EMPTY, Vec2f(5.0f, 8.0f), white, Vec2f.EMPTY, Vec2f(1.0f, 1.0f), 1.0f, 0.0f, ChatColors.WHITE, null)
            }
            assertEquals(normals.size, 2)
            for (normal in normals) {
                val facing = normal.x * rotation.front.x + normal.y * rotation.front.y + normal.z * rotation.front.z
                assertTrue(facing < 0.0f, "front triangle faces away from the camera at $rotation: $normal")
            }
        }
    }
}
