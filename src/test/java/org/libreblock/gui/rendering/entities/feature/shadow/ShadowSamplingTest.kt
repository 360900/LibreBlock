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

package org.libreblock.gui.rendering.entities.feature.shadow

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.gui.rendering.entities.feature.shadow.ShadowRegister.Sampling
import org.libreblock.gui.rendering.system.base.texture.TextureSampler
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureData
import org.libreblock.gui.rendering.textures.atlas.TextureMetadataParser
import org.libreblock.gui.rendering.textures.atlas.TextureSectionMeta
import kotlin.reflect.full.primaryConstructor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** rendering/entity-light-shadows B11: the shadow shader samples the shadow texture's own array, layer and sampler */
class ShadowSamplingTest {
    private val sampler = TextureSampler.of(TextureMetadataParser.parseTextureOnly("""{"texture":{"blur":false,"clamp":true}}""".toByteArray()))

    private fun id(array: Int, layer: Int, sampler: TextureSampler = this.sampler) = OpenGlTextureData(array, layer, Vec2f(0.5f, 0.5f), sampler.flags).shaderTextureId

    @Test
    fun `shadow metadata gives nearest filtering and clamp to edge`() {
        assertEquals(TextureSampler(linear = false, addressing = TextureSampler.Addressing.CLAMP), sampler)
    }

    @Test
    fun `handle and layer decode to the texture's array and layer`() {
        for ((array, layer) in listOf(0 to 0, 1 to 0, 3 to 1234, 6 to 7, 17 to 1, ShaderTextureIds.MAX_ARRAYS - 1 to ShaderTextureIds.MAX_LAYERS - 1)) {
            assertEquals(Sampling(array or ShaderTextureIds.CLAMP, layer), Sampling.of(id(array, layer)), "array $array, layer $layer")
        }
    }

    @Test
    fun `blur of a resource pack reaches the shader`() {
        val blurred = TextureSampler.of(TextureSectionMeta(blur = true, clamp = true))
        assertEquals(Sampling(5 or ShaderTextureIds.LINEAR or ShaderTextureIds.CLAMP, 9), Sampling.of(id(5, 9, blurred)))
        assertEquals(Sampling(5 or ShaderTextureIds.LINEAR, 9), Sampling.of(id(5, 9, TextureSampler.of(TextureSectionMeta(blur = true)))))
    }

    @Test
    fun `blend and glint bits stay out of the handle`() {
        assertEquals(Sampling(9 or ShaderTextureIds.CLAMP, 300), Sampling.of(id(9, 300) or ShaderTextureIds.BLEND_MASK or 0x1F))
    }

    @Test
    fun `shadow uses the entity color`() {
        assertEquals(listOf("position", "color", "uv"), ShadowFeature.ShadowMeshStruct::class.primaryConstructor!!.parameters.map { it.name })
        fun source(path: String) = javaClass.getResourceAsStream("/assets/libreblock/rendering/shader/entities/shadow/$path")!!.use { it.readAllBytes().decodeToString() }
        val vertex = source("shadow.vsh")
        assertTrue("layout (location = 1) in float vinColor;" in vertex && "layout (location = 2) in vec2 vinUV;" in vertex)
        assertTrue("getRGBAColor(floatBitsToUint(vinColor))" in vertex)
        assertTrue("* finColor;" in source("shadow.fsh"))
    }
}
