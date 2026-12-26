/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.mesh

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.EndCubeEffect
import org.libreblock.gui.rendering.glint.GlintTexture.Companion.glint
import org.libreblock.gui.rendering.gui.elements.primitive.SelectionHighlight
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.texture.TexturePart
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.loader.TextureLoader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.shader.TextureSurface
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.base.texture.texture.TextureRenderData
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Text selection blending (ui/widgets statement 57 step 10 and statement 66) */
class GuiBlendTest {
    private class Plain(override val shaderId: Int) : ShaderTexture {
        override val transparency = TextureTransparencies.OPAQUE
        override fun transformUV(uv: Vec2f) = uv
        override fun transformUV(u: Float, v: Float) = PackedUV(u, v)
        override fun transformU(u: Float) = u
        override fun transformV(v: Float) = v
        override fun transformUV(uv: PackedUV) = uv
    }

    private val id = ShaderTextureIds.of(5, 9, ShaderTextureIds.CLAMP)

    /** One channel through a blend factor pair, clamped like a normalized framebuffer */
    private fun blend(factor: BlendingFunctions, sourceColor: Float, sourceAlpha: Float, destination: Float) = when (factor) {
        BlendingFunctions.ZERO -> 0.0f
        BlendingFunctions.ONE -> 1.0f
        BlendingFunctions.SOURCE_ALPHA -> sourceAlpha
        BlendingFunctions.ONE_MINUS_SOURCE_ALPHA -> 1.0f - sourceAlpha
        BlendingFunctions.ONE_MINUS_SOURCE_COLOR -> 1.0f - sourceColor
        BlendingFunctions.ONE_MINUS_DESTINATION_COLOR -> 1.0f - destination
        else -> error("unused factor $factor")
    }

    private fun GuiBlend.color(source: Float, alpha: Float, destination: Float) = (source * blend(sourceRGB, source, alpha, destination) + destination * blend(destinationRGB, source, alpha, destination)).coerceIn(0.0f, 1.0f)

    @Test
    fun `invert turns the destination into one minus it`() {
        for (destination in listOf(0.0f, 0.25f, 0.8f, 1.0f)) {
            assertEquals(1.0f - destination, GuiBlend.INVERT.color(1.0f, 1.0f, destination), 1.0e-6f)
        }
        assertEquals(BlendingFunctions.ONE, GuiBlend.INVERT.destinationAlpha)
    }

    @Test
    fun `adding 0xFF0000FF saturates blue and keeps red and green`() {
        val destination = floatArrayOf(0.2f, 0.3f, 0.4f)
        val source = floatArrayOf(0.0f, 0.0f, 1.0f)
        val result = destination.indices.map { GuiBlend.ADD.color(source[it], 1.0f, destination[it]) }
        assertEquals(listOf(0.2f, 0.3f, 1.0f), result)
    }

    @Test
    fun `the blend mode travels in the texture id`() {
        val texture = Plain(id)
        val inverted = GuiBlend.INVERT.texture(texture)
        assertEquals(GuiBlend.INVERT, GuiBlend.of(inverted.shaderId))
        assertEquals(id, inverted.shaderId and ShaderTextureIds.BLEND_MASK.inv())
        assertEquals(GuiBlend.ADD, GuiBlend.of(GuiBlend.ADD.texture(inverted).shaderId))
        assertEquals(GuiBlend.OPAQUE, GuiBlend.of(GuiBlend.OPAQUE.texture(inverted).shaderId))
        assertEquals(1.0f, GuiBlend.OPAQUE.color(1.0f, 0.5f, 0.2f), 1.0e-6f)
        assertEquals(GuiBlend.INVERT, GuiBlend.of(inverted.glint(1).shaderId))
        assertEquals(GuiBlend.NORMAL, GuiBlend.of(id))
        assertTrue(GuiBlend.NORMAL.texture(texture) === texture)
    }

    @Test
    fun `quads are drawn in order by blend and texture array`() {
        val modes = listOf(GuiBlend.NORMAL, GuiBlend.NORMAL, GuiBlend.INVERT, GuiBlend.ADD, GuiBlend.NORMAL)
        val units = listOf(1, 2, 2, 2, 1)
        val runs = GuiMesh.runs(modes.size, 6, splitArrays = true) { (units[it] shl ShaderTextureIds.ARRAY_SHIFT) or (modes[it].ordinal shl ShaderTextureIds.BLEND_SHIFT) }
        assertEquals(listOf(
            GuiMesh.Run(GuiBlend.NORMAL, 1, 0, 6), GuiMesh.Run(GuiBlend.NORMAL, 2, 6, 6), GuiMesh.Run(GuiBlend.INVERT, 2, 12, 6),
            GuiMesh.Run(GuiBlend.ADD, 2, 18, 6), GuiMesh.Run(GuiBlend.NORMAL, 1, 24, 6),
        ), runs)
        assertEquals(listOf(GuiMesh.Run(GuiBlend.INVERT, -1, 0, 8)), GuiMesh.runs(2, 4, splitArrays = false) { GuiBlend.INVERT.ordinal shl ShaderTextureIds.BLEND_SHIFT })
    }

    @Test
    fun `plain meshes draw in one call`() {
        assertEquals(listOf(GuiMesh.Run(GuiBlend.NORMAL, 5, 0, 18)), GuiMesh.runs(3, 6, splitArrays = true) { id })
        assertTrue(GuiMesh.runs(0, 6, splitArrays = false) { error("no quads") }.isEmpty())
    }

    @Test
    fun `software runs retain the order of plain and effect quads`() {
        val ids = listOf(id, id or ShaderTextureIds.GLINT_MASK, id or ShaderTextureIds.END_PORTAL, id)
        assertEquals(listOf(
            GuiMesh.Run(GuiBlend.NORMAL, 5, 0, 6),
            GuiMesh.Run(GuiBlend.NORMAL, 5, 6, 12, special = true),
            GuiMesh.Run(GuiBlend.NORMAL, 5, 18, 6),
        ), GuiMesh.runs(ids.size, 6, splitArrays = true, splitSpecial = true, ids::get))
    }

    private class Recorder : GuiVertexConsumer {
        val quads = ArrayList<Triple<GuiBlend, RGBAColor, List<Float>>>()
        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) = Unit
        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            quads += Triple(GuiBlend.of(texture.shaderId), tint, listOf(startX, startY, endX, endY))
        }

        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = Unit
        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) = Unit
    }

    private val white = object : TexturePart {
        override val texture = Texture(object : TextureLoader {
            override fun load(context: RenderContext) = error("not loaded")
        }).apply {
            renderData = object : TextureRenderData {
                override val shaderTextureId = id
                override fun transformUV(uv: Vec2f) = uv
                override fun transformUV(u: Float, v: Float) = PackedUV(u, v)
                override fun transformU(u: Float) = u
                override fun transformV(v: Float) = v
                override fun transformUV(uv: PackedUV) = uv
            }
        }
        override val uvStart = Vec2f(0.0f, 0.0f)
        override val uvEnd = Vec2f(0.001f, 0.001f)
        override val size = Vec2i(16, 16)
    }

    private fun highlight(size: Vec2f, invert: Boolean = true) = Recorder().apply { SelectionHighlight.render(white, Vec2f(3, 5), size, this, null, invert) }.quads

    @Test
    fun `a selection is inverted, then blue is added`() {
        val quads = highlight(Vec2f(65, 11))
        assertEquals(listOf(GuiBlend.INVERT, GuiBlend.ADD), quads.map { it.first })
        assertEquals(listOf(RGBAColor(255, 255, 255, 255), RGBAColor(0, 0, 255, 255)), quads.map { it.second })
        for (quad in quads) assertEquals(listOf(3.0f, 5.0f, 68.0f, 16.0f), quad.third)
    }

    @Test
    fun `a box with inversion off only adds blue`() {
        assertEquals(listOf(GuiBlend.ADD), highlight(Vec2f(10, 11), invert = false).map { it.first })
    }

    @Test
    fun `an empty selection draws nothing`() {
        assertEquals(0, highlight(Vec2f(0, 11)).size)
    }

    /** rendering/items 30 and 36: a GUI item layer discards texels with alpha below 0.1 before its tint and glint, keeping its array and layer */
    @Test
    fun `item layers are cut out at alpha 0 point 1`() {
        val cutout = GuiBlend.ADD.texture(GuiBlend.Cutout(Plain(ShaderTextureIds.of(5, ShaderTextureIds.MAX_LAYERS - 1, ShaderTextureIds.CLAMP)))).shaderId
        assertEquals(5, ShaderTextureIds.array(cutout))
        assertEquals(ShaderTextureIds.MAX_LAYERS - 1, ShaderTextureIds.layer(cutout))
        assertEquals(ShaderTextureIds.CUTOUT or ShaderTextureIds.CLAMP or 5, ShaderTextureIds.handle(cutout))
        assertEquals(GuiBlend.ADD, GuiBlend.of(cutout))
        fun source(path: String) = GuiBlendTest::class.java.getResourceAsStream("/assets/libreblock/rendering/shader/includes/$path")!!.use { it.readAllBytes().decodeToString() }
        assertTrue("#define TEXTURE_CUTOUT ${ShaderTextureIds.CUTOUT}u" in source("texture.glsl"))
        val texel = source("animation.glsl").substringAfter("void applyTexel() {").substringBefore("\n}\n")
        val discard = texel.indexOf("if ((finTextureArray & TEXTURE_CUTOUT) != 0u && texel.a < 0.1f) discard;")
        assertTrue(discard in 0 until texel.indexOf("foutColor *= texel;"), texel)
    }

    @Test
    fun `surfaces reach the shaders`() {
        val id = ShaderTextureIds.of(ShaderTextureIds.MAX_ARRAYS - 1, ShaderTextureIds.MAX_LAYERS - 1, ShaderTextureIds.CLAMP)
        fun source(path: String) = GuiBlendTest::class.java.getResourceAsStream("/assets/libreblock/rendering/shader/$path")!!.use { it.readAllBytes().decodeToString() }
        assertTrue("#define TEXTURE_UNCUT ${ShaderTextureIds.UNCUT}u" in source("includes/texture.glsl"))
        assertTrue("(animation & ${ShaderTextureIds.UNCUT}u)" in source("includes/animation.glsl"))
        for (path in listOf("includes/animation.glsl", "entities/features/block/block.fsh", "entities/features/block/flashing/flashing.fsh")) assertTrue("texel = texture_surface(finTextureArray, getTexture(" in source(path), path)
        assertEquals(id, TextureSurface.DEFAULT.texture(Plain(id)).shaderId)
        for ((surface, flags) in listOf(TextureSurface.BLENDED to ShaderTextureIds.UNCUT, TextureSurface.OPAQUE to (ShaderTextureIds.UNCUT or ShaderTextureIds.CUTOUT))) {
            val drawn = surface.texture(Plain(id)).glint(31).shaderId
            assertEquals(id or flags or 31, drawn)
            assertEquals(ShaderTextureIds.layer(id), ShaderTextureIds.layer(drawn))
            assertTrue(Float.fromBits(drawn).isFinite())
        }
    }

    @Test
    fun `end cube effects keep the texture and reach the gui shader`() {
        val id = ShaderTextureIds.of(ShaderTextureIds.MAX_ARRAYS - 1, ShaderTextureIds.MAX_LAYERS - 1, ShaderTextureIds.HANDLE_MASK)
        fun source(name: String) = GuiBlendTest::class.java.getResourceAsStream("/assets/libreblock/rendering/shader/gui/$name")!!.use { it.readAllBytes().decodeToString() }
        assertTrue("finEndCube = (texture >> 24u) & 3u;" in source("gui.vsh"))
        assertTrue("finEndCube == 2u ? 16 : 15" in source("gui.fsh"))
        for ((effect, value) in listOf(EndCubeEffect.PORTAL to 1, EndCubeEffect.GATEWAY to 2)) {
            val cube = GuiBlend.EndCube(Plain(id), effect).shaderId
            assertEquals(value, (cube ushr 24) and 3)
            assertEquals(ShaderTextureIds.handle(id), ShaderTextureIds.handle(cube))
            assertEquals(ShaderTextureIds.layer(id), ShaderTextureIds.layer(cube))
            assertTrue(Float.fromBits(cube).isFinite())
        }
    }
}
