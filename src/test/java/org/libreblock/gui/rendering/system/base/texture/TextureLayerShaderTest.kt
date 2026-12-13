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


package org.libreblock.gui.rendering.system.base.texture

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The texture layer reaches the fragment shaders unchanged, so the manual wrapping and filtering of a texture smaller than its layer (rule 53) stays on its own layer. */
class TextureLayerShaderTest {
    private fun source(path: String) = TextureLayerShaderTest::class.java.getResourceAsStream("/assets/libreblock/rendering/shader/$path")!!.use { it.readAllBytes().decodeToString() }

    private fun declarations(source: String, name: String) = source.lines().map { it.trim() }.filter { it.endsWith(" $name;") && (" in " in " $it" || " out " in " $it") }

    @Test
    fun `layer varyings are flat`() {
        val animation = declarations(source("includes/animation.glsl"), "finTextureLayer")
        assertEquals(3, animation.size)
        for (declaration in animation) assertTrue(declaration.startsWith("flat "), declaration)
        for (path in listOf("skeletal/lightmap/lightmap.vsh", "skeletal/lightmap/lightmap.fsh")) {
            val dissolve = declarations(source(path), "finDissolveLayer")
            assertEquals(1, dissolve.size, path)
            assertTrue(dissolve.single().startsWith("flat "), path)
        }
    }

    @Test
    fun `manual wrapping and filtering round the layer`() {
        val texture = source("includes/texture.glsl")
        assertFalse("int(uv.z)" in texture)
        for (function in listOf("lowp vec4 texture_wrapped(", "lowp vec4 texture_linear(")) {
            val body = texture.substring(texture.indexOf(function)).substringBefore("\n}\n")
            assertTrue("int layer = texture_layer_index(uv.z);" in body, function)
        }
        assertTrue("return int(floor(layer + 0.5f));" in texture.substring(texture.indexOf("int texture_layer_index(")).substringBefore("\n}\n"))
    }
}
