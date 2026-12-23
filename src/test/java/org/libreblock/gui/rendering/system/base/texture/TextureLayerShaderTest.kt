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

import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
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
        val texels = texture.substring(texture.indexOf("lowp vec4 texture_texels(")).substringBefore("\n}\n")
        assertTrue("int layer = texture_layer_index(uv.z);" in texels, texels)
        for (function in listOf("lowp vec4 getTexture(uint handle, vec3 uv, uint mipmapLevel) {", "lowp vec4 getTexture(uint handle, vec3 uv) {")) {
            val body = texture.substring(texture.indexOf(function)).substringBefore("\n}\n")
            assertTrue("if ((handle & (TEXTURE_LINEAR | TEXTURE_WRAP)) != 0u) return texture_texels(handle, uv);" in body, function)
        }
        assertTrue("return int(floor(layer + 0.5f));" in texture.substring(texture.indexOf("int texture_layer_index(")).substringBefore("\n}\n"))
    }

    /** rendering/textures rule 52: a single-level texture samples level 0 everywhere, its flag kept in the vertex handle. */
    @Test
    fun `single-level textures sample level zero`() {
        val texture = source("includes/texture.glsl")
        assertTrue("#define TEXTURE_SINGLE_LEVEL ${ShaderTextureIds.SINGLE_LEVEL}u" in texture)
        assertTrue("animation & ${ShaderTextureIds.HANDLE_MASK}u" in source("includes/animation.glsl"))
        val implicit = texture.substring(texture.indexOf("lowp vec4 getTexture(uint handle, vec3 uv) {")).substringBefore("\n}\n")
        assertTrue("(handle & TEXTURE_SINGLE_LEVEL) != 0u ? texture_lod(array, clamped, 0.0f) : texture_sample(array, clamped)" in implicit, implicit)
        // a nested getTexture inlines every sampler switch again, doubling llvmpipe's shader compile time
        assertFalse("getTexture(" in implicit.substringAfter("#else"), implicit)
        val terrain = texture.substring(texture.indexOf("lowp vec4 texture_terrain(")).substringBefore("\n}\n")
        assertTrue("single ? texture_lod(array, snapped, 0.0f) : texture_grad(array, snapped, du, dv)" in terrain, terrain)
        assertTrue("float lod = single ? 0.0f : max(" in terrain, terrain)
    }
}
