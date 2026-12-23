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

package org.libreblock.gui.rendering.models.item

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.chunk.entities.model.SpecialModel
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.feature.block.BlockMeshBuilder
import org.libreblock.gui.rendering.gui.mesh.DummyGuiVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.models.raw.light.GUILights
import org.libreblock.gui.rendering.models.util.CuboidUtil
import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.system.base.RenderingCapabilities
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyStaticTextureArray
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.util.mesh.integrated.ScreenLineMeshBuilder
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Item drawing fixes: element light emission, ARGB tints, special foil UVs and separate shield glint pass. */
@Test(groups = ["rendering"])
class ItemRenderFixesTest {
    private object Texture : ShaderTexture {
        override val shaderId: Int = 1
        override val transparency: TextureTransparencies = TextureTransparencies.OPAQUE
        override fun transformUV(uv: Vec2f) = uv
        override fun transformUV(u: Float, v: Float) = PackedUV(u, v)
        override fun transformU(u: Float) = u
        override fun transformV(v: Float) = v
        override fun transformUV(uv: PackedUV) = uv
    }

    private class Capture : BlockVertexConsumer {
        var tint = 0
        var emission = 0
        var glintUV: FloatArray? = null
        override fun ensureSize(primitives: Int) = Unit
        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) = addQuad(offset, positions, uv, texture, light, tint.rgba(), ao, 0, null)
        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBAColor, ao: IntArray, emission: Int, glintUV: FloatArray?) {
            this.tint = tint.argb
            this.emission = emission
            this.glintUV = glintUV
        }
    }

    private val positions = floatArrayOf(1.0f, 1.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f)
    private val uv = PackedUVArray(FloatArray(4) { PackedUV.pack(0.0f, 0.0f) })
    private val stack = ItemStack(object : Item(minecraft("test")) {})
    private val context = EntityRendererTestUtil.createContext()

    private fun state(tint: Int, emission: Int, glint: GlintKind, display: DisplayContext): ItemRenderState {
        val state = ItemRenderState(display)
        state.layers += ItemRenderState.Layer(
            quads = listOf(ItemQuad(positions, FloatArray(8), Directions.SOUTH, 0, emission, Texture)),
            tints = intArrayOf(tint),
            glint = glint,
        )
        return state
    }

    @Test
    fun `world item emission and ARGB tint reach the quad`() {
        val capture = Capture()
        ItemStackDrawer.world(context, state(0x80112233.toInt(), 12, GlintKind.NONE, DisplayContext.GROUND), stack, Vec3f.EMPTY, capture)
        assertEquals(capture.emission, 12)
        assertEquals(capture.tint ushr 24, 0x80)
    }

    fun `world mesh keeps tint alpha independently of emission and glint`() {
        for (glint in listOf(GlintKind.NONE, GlintKind.STANDARD)) {
            val builder = BlockMeshBuilder(context, emission = true)
            val state = state(0x80112233.toInt(), 12, glint, DisplayContext.GROUND)
            ItemStackDrawer.world(context, state, stack, Vec3f.EMPTY, builder, diffuse = true)
            val stride = BlockMeshBuilder.BlockMeshStruct.floats
            for (vertex in 0 until 4) {
                val start = vertex * stride
                assertEquals(builder.data[start + 5].toRawBits(), 0x0C112233)
                assertEquals(builder.data[start + 8], 128.0f / 255.0f)
            }
            builder.drop()
        }
    }

    fun `gui translucent item draws only the front-facing cuboid faces`() {
        val front = 0x80112233.toInt()
        val state = ItemRenderState(DisplayContext.GUI).apply {
            add(ItemRenderState.Layer(
                quads = listOf(Directions.SOUTH, Directions.NORTH).mapIndexed { index, direction ->
                    ItemQuad(CuboidUtil.positions(direction, Vec3f.EMPTY, Vec3f.ONE), FloatArray(8), direction, index, texture = Texture)
                },
                tints = intArrayOf(front, 0x80FF0000.toInt()),
                guiLight = GUILights.FRONT,
                renderType = ItemLayerRenderType.TRANSLUCENT,
            ))
        }
        val colors = ArrayList<Int>()
        val consumer = object : GuiVertexConsumer by DummyGuiVertexConsumer() {
            override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) {
                colors += tint.argb
            }
        }
        ItemStackDrawer.gui(context, state, stack, Vec2f.EMPTY, Vec2f(16.0f), consumer, null)
        assertEquals(colors, listOf(front))
    }

    @Test
    fun `special foil uv is computed from the unposed vertex`() {
        for ((display, expected) in listOf(DisplayContext.GUI to 0.015625f, DisplayContext.FIRST_PERSON_RIGHT_HAND to 0.01041667f, DisplayContext.GROUND to 0.0078125f)) {
            val capture = Capture()
            ItemStackDrawer.world(context, state(-1, 0, GlintKind.SPECIAL, display), stack, Vec3f.EMPTY, capture)
            val uv = capture.glintUV!!
            assertEquals(uv[0], expected, 1.0E-6f, "$display")
            assertEquals(uv[1], -expected, 1.0E-6f, "$display")
        }
    }

    @Test
    fun `screen line builder emits production lines`() {
        val builder = ScreenLineMeshBuilder(context)
        builder.addLine(Vec3f(0.0f, 0.0f, 0.0f), Vec3f(0.0f, 2.0f, 0.0f), 4.0f, ChatColors.WHITE)
        val stride = ScreenLineMeshBuilder.Struct.floats
        assertEquals(builder.data.size, 4 * stride)
        for (vertex in 0 until 4) {
            val index = vertex * stride
            assertEquals(0.0f, builder.data[index + 3])
            assertEquals(1.0f, builder.data[index + 4])
            assertEquals(0.0f, builder.data[index + 5])
            assertEquals(if (vertex == 0 || vertex == 3) 1.0f else -1.0f, builder.data[index + 6])
            assertEquals(4.0f, builder.data[index + 7])
        }
        builder.addLine(Vec3f(1.0f, 1.0f, 1.0f), Vec3f(1.0f, 1.0f, 1.0f), 1.0f, ChatColors.WHITE)
        assertEquals(builder.data.size, 4 * stride)
    }

    @Test
    fun `shield glint overlay is a separate additive pass`() {
        val static = context.textures.static as DummyStaticTextureArray
        for (path in listOf("entity/shield/shield_base", "entity/shield/base")) {
            static.sprite(TextureAtlasType.SHIELD_PATTERNS, minecraft(path), file = SpecialModel.sprite(path)).apply {
                load(context)
                renderData = DummyTextureRenderData
                transparency = TextureTransparencies.OPAQUE
            }
        }
        val components = ItemComponents(
            mapOf(
                ResourceLocation.of("minecraft:enchantment_glint_override") to true,
                ResourceLocation.of("minecraft:base_color") to DyeColors.WHITE.ordinal,
            ),
        )
        val shield = ItemStack(object : Item(minecraft("shield")) {}, components = components)
        val state = ItemRenderState(DisplayContext.GROUND).apply {
            layers += ItemRenderState.Layer(
                special = ResourceLocation.of("minecraft:shield"),
                specialData = emptyMap(),
                glint = GlintKind.STANDARD,
            )
        }
        val builder = BlockMeshBuilder(context)
        ItemStackDrawer.world(context, state, shield, Vec3f.EMPTY, builder)
        val mesh = builder.bake().apply { load() }
        val dummy = context.system as DummyRenderSystem
        dummy.reset(depthTest = true, blending = false, faceCulling = true, depthMask = true, depth = DepthFunctions.GREATER_OR_EQUAL)
        val before = dummy.settings
        val states = mutableListOf<List<Any>>()
        dummy.onDraw = {
            states += listOf(dummy[RenderingCapabilities.BLENDING], dummy.depth, dummy.depthMask, dummy[RenderingCapabilities.FACE_CULLING])
        }
        mesh.draw()
        assertEquals(states.size, 2)
        assertEquals(states[1], listOf(true, DepthFunctions.EQUAL, false, false))
        assertEquals(before, dummy.settings)
        mesh.unload()
    }
}
