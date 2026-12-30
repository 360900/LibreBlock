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

package org.libreblock.gui.rendering.shader.pack

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.skeletal.mesh.SkeletalMeshUtil
import org.libreblock.gui.rendering.system.base.buffer.texel.TexelBuffer
import java.lang.reflect.Proxy
import kotlin.test.assertEquals

class PackVerticesTest {
    @Test
    fun `colours are bytes in the order red, green, blue, alpha`() {
        assertEquals(0x44332211, PackVertices.color(0x11223344))
    }

    @Test
    fun `normals are signed bytes`() {
        assertEquals(0x81007F, PackVertices.normal(1.0f, 0.0f, -1.0f))
        assertEquals(0x00C040, PackVertices.normal(0.5f, -0.5f, 0.0f))
    }

    @Test
    fun `it grows and counts quads`() {
        val vertices = PackVertices(PackShaderFamilies.TEXTURE.stride, 1)
        repeat(3) { quad ->
            vertices.ensure(1)
            repeat(4) {
                vertices.add(quad.toFloat(), 1.0f, 2.0f)
                vertices.add(0.25f)
                vertices.add(0.75f)
            }
        }
        assertEquals(3, vertices.quads)
        assertEquals(2.0f, Float.fromBits(vertices.data[2 * 4 * 5]))
        assertEquals(0.75f, Float.fromBits(vertices.data[3 * 4 * 5 - 1]))
        vertices.clear()
        assertEquals(0, vertices.quads)
    }

    @Test
    fun `sections grow and keep their order of values`() {
        val sections = PackSections()
        repeat(300) { sections.add(NO_TEXELS, it, 16 * it, -16, 32, 0.5f, 100 + it, 200 + it) }
        assertEquals(300, sections.buffers.size)
        assertEquals(listOf(16 * 299, -16, 32, 0.5f.toRawBits(), 399, 499), sections.data.slice(299 * PackSections.INTS until 299 * PackSections.INTS + 6))
        sections.clear()
        assertEquals(0, sections.quads.size)
    }

    /** The parts of a packed mesh normal go from -1 over 0 to 1 */
    @Test
    fun `mesh normals`() {
        assertEquals(-1.0f, SkeletalMeshUtil.decodeNormal(0))
        assertEquals(0.0f, SkeletalMeshUtil.decodeNormal(8))
        assertEquals(1.0f, SkeletalMeshUtil.decodeNormal(0xF5F))
    }

    private companion object {
        val NO_TEXELS = Proxy.newProxyInstance(PackVerticesTest::class.java.classLoader, arrayOf(TexelBuffer::class.java)) { _, _, _ -> null } as TexelBuffer
    }
}
