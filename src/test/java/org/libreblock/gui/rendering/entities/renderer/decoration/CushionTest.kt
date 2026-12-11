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

package org.libreblock.gui.rendering.entities.renderer.decoration

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.colors.DyeColors
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import kotlin.test.Test
import kotlin.test.assertEquals

/** The cushion of rendering/entity-models behavior 126. */
class CushionTest {

    @Test
    fun meshAndTextures() {
        val part = CushionRenderer.MESH.find("cushion")!!
        assertEquals(Vec3f(23.0f, 4.0f, -7.0f), part.pivot)
        val cube = part.cubes.single()
        assertEquals(Vec3f(-31.0f, -4.0f, -1.0f), cube.from)
        assertEquals(Vec3f(16.0f, 4.0f, 16.0f), cube.size)
        assertEquals(-0.005f, cube.inflate)
        assertEquals("cushion/light_blue_cushion", CushionRenderer.MODELS.getValue(DyeColors.LIGHT_BLUE).texture)
        assertEquals("cushion/white_cushion", CushionRenderer.MODELS.getValue(DyeColors.WHITE).texture)
        assertEquals(0.0f, CushionRenderer.SHADOW)
    }

    @Test
    fun directionYaw() {
        assertEquals(0.0f, CushionRenderer.directionYaw(44.0f))
        assertEquals(90.0f, CushionRenderer.directionYaw(46.0f))
        assertEquals(180.0f, CushionRenderer.directionYaw(-180.0f))
        assertEquals(270.0f, CushionRenderer.directionYaw(-90.0f))
        assertEquals(0.0f, CushionRenderer.directionYaw(359.0f))
    }

    @Test
    fun transformSitsOnTheFloor() {
        val matrix = MMat4f().apply { CushionRenderer.transform(this, 10.0f) }.unsafe
        // the mesh spans 0 to 4 pixels down the model Y axis: its underside lands on the floor and its top 0.25 blocks above
        val bottom = matrix * Vec3f(0.5f, 0.25f, 0.5f)
        assertEquals(0.0f, bottom.y, 1e-6f)
        assertEquals(-0.5f, bottom.x, 1e-6f)
        assertEquals(0.5f, bottom.z, 1e-6f)
        assertEquals(0.25f, (matrix * Vec3f(0.0f, 0.0f, 0.0f)).y, 1e-6f)
    }
}
