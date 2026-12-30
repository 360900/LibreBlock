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

package org.libreblock.gui.rendering.shader.pack.model

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.shader.pack.PackTexture
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.shader.TextureSurface
import java.lang.reflect.Proxy
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PackItemVerticesTest {
    private val square = floatArrayOf(0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f)
    private val texture = Proxy.newProxyInstance(PackItemVerticesTest::class.java.classLoader, arrayOf(ShaderTexture::class.java)) { _, _, _ -> null } as ShaderTexture

    private fun build(reversed: Boolean, count: Int = 1): PackItemVertices {
        val builder = PackItemVertices.Builder()
        repeat(count) { builder.add(square, Vec3f(it.toFloat(), 0.0f, 0.0f), { corner -> corner / 4.0f }, { corner -> -corner / 4.0f }, texture, 0x11223344, 7, null, reversed, model = false) }
        return builder.build(null)
    }

    @Test
    fun `corners, colour and the normal of a quad`() {
        val vertices = build(reversed = false)
        val quad = vertices.quad(0)
        assertEquals(2.0f, quad.normal.z)
        assertEquals(0.0f, abs(quad.normal.x) + abs(quad.normal.y))
        assertEquals(7, quad.emission)
        assertEquals(TextureSurface.DEFAULT, quad.surface)
        assertEquals(listOf(1.0f, 0.0f, 0.0f, 0.25f, -0.25f), vertices.data.slice(PackItemVertices.FLOATS until PackItemVertices.FLOATS + 5))
        assertEquals(0x11223344, vertices.data[PackItemVertices.COLOR].toRawBits())
    }

    @Test
    fun `a clockwise quad is turned with its first corner kept`() {
        val vertices = build(reversed = true)
        assertEquals(-2.0f, vertices.quad(0).normal.z)
        assertEquals(listOf(0.0f, 0.75f, 0.5f, 0.25f), List(4) { vertices.data[it * PackItemVertices.FLOATS + 3] })
    }

    @Test
    fun `many quads`() {
        val vertices = build(reversed = false, count = 40)
        assertEquals(40, vertices.quads)
        assertEquals(39.0f, vertices.data[vertices.quad(39).start])
        assertNull(vertices.overlay)
    }

    @Test
    fun `a place in an atlas`() {
        val place = PackPlace(PackTexture(0), 0.25f, 0.5f, 0.125f, 0.25f)
        assertEquals(0.3125f, place.u(0.5f))
        assertEquals(0.75f, place.v(1.0f))
        val matrix = place.scroll(Vec2f(0.5f, 1.0f))
        assertEquals(0.0625f, matrix[0, 3])
        assertEquals(0.25f, matrix[1, 3])
        assertEquals(1.0f, matrix[0, 0])
    }
}
