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

package org.libreblock.gui.rendering.chunk.entities.model

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.renderer.end.EndCubeRenderer
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.feature.block.BlockMeshBuilder
import org.libreblock.gui.rendering.gui.GUIShader
import org.libreblock.gui.rendering.gui.mesh.DummyGuiVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.models.item.DisplayContext
import org.libreblock.gui.rendering.models.item.ItemRenderState
import org.libreblock.gui.rendering.models.item.ItemStackDrawer
import org.libreblock.gui.rendering.shader.pack.PackBackendFake
import org.libreblock.gui.rendering.shader.pack.PackBackendFake.Companion.packFrame
import org.libreblock.gui.rendering.shader.pack.PackBatch
import org.libreblock.gui.rendering.shader.pack.PackShaderFamilies
import org.libreblock.gui.rendering.shader.pack.world.PackEffects
import org.libreblock.gui.rendering.system.base.RenderingCapabilities
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.libreblock.gui.rendering.util.mesh.integrated.PositionOnlyMeshStruct
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["block_entity_rendering"])
class EndCubeItemRenderTest {
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()

    private fun renderContext(): RenderContext {
        val context = EntityRendererTestUtil.createContext()
        val upper = mutableMapOf<ResourceLocation, ByteArray>(
            EndCubeRenderer.SKY to png(16, 16, red),
            EndCubeRenderer.PORTAL to png(16, 16, blue),
        )
        context.prepare(mapOf(), upper)
        EndCubeRenderer.register(context)
        context.upload()
        context::thread.forceSet(Thread.currentThread())
        return context
    }

    private fun layer(model: SpecialModel, context: RenderContext, stack: ItemStack): ItemRenderState.Layer {
        val type = ResourceLocation.of("minecraft:end_cube")
        return ItemRenderState.Layer(
            special = type,
            specialData = emptyMap(),
            specialModel = model,
            extents = ItemStackDrawer.specialExtents(context, type, emptyMap(), stack, model),
        )
    }

    private fun state(context: RenderContext, stack: ItemStack, effect: EndCubeEffect): Pair<ItemRenderState, ItemRenderState.Layer> {
        val state = ItemRenderState(DisplayContext.GROUND)
        val layer = layer(SpecialModel.EndCube(effect), context, stack)
        state.layers += layer
        return Pair(state, layer)
    }

    fun `end cube item effects select their own render types and layers`() {
        val context = renderContext()
        try {
            val stack = ItemStack(object : Item(minecraft("test")) {})
            for ((effect, layers) in listOf(EndCubeEffect.PORTAL to 15, EndCubeEffect.GATEWAY to 16)) {
                val (state, layer) = state(context, stack, effect)
                val builder = BlockMeshBuilder(context)
                ItemStackDrawer.world(context, state, stack, Vec3f.EMPTY, builder)
                val pass = builder.endCubes.single()
                assertEquals(pass.effect, effect)
                assertEquals(effect.layers, layers)
                assertEquals(pass.matrix, layer.transform(DisplayContext.GROUND))

                val dummy = context.system as DummyRenderSystem
                val system = BlockEntityRenderSystem.of(context).apply { load() }
                var draws = 0
                dummy.onDraw = { buffer ->
                    draws++
                    assertSame(dummy.shader.shader, system.portal)
                    assertEquals(buffer.struct, PositionOnlyMeshStruct)
                    assertEquals((buffer as DummyVertexBuffer).data.size, 6 * 4 * 3)
                    assertEquals(system.portal.matrix, pass.matrix)
                    assertEquals(system.portal.layers, layers)
                    val native = system.portal.native as DummyNativeShader
                    val sky = context.textures.static[EndCubeRenderer.SKY]!!
                    val portal = context.textures.static[EndCubeRenderer.PORTAL]!!
                    assertTrue(sky.uploaded)
                    assertTrue(portal.uploaded)
                    assertEquals(native.uints["uSkyTexture"], sky.shaderId)
                    assertEquals(native.uints["uPortalTexture"], portal.shaderId)
                }
                EndCubeRenderer.drawItem(context, pass.matrix, effect)
                assertEquals(draws, 1)
                assertTrue(dummy.depthMask)
                assertTrue(dummy[RenderingCapabilities.DEPTH_TEST])
                assertTrue(dummy[RenderingCapabilities.FACE_CULLING])
                assertFalse(dummy[RenderingCapabilities.BLENDING])
                dummy.onDraw = null
            }
        } finally {
            BlockEntityRenderSystem.unload(context)
        }
    }

    fun `end cube item draws a cube in gui slots`() {
        val context = renderContext()
        try {
            val stack = ItemStack(object : Item(minecraft("test")) {})
            val portal = context.textures.static[EndCubeRenderer.PORTAL]!!
            for (effect in EndCubeEffect.entries) {
                val (state, _) = state(context, stack, effect)
                var quads = 0
                val consumer = object : GuiVertexConsumer by DummyGuiVertexConsumer() {
                    override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) {
                        quads++
                        assertEquals(texture.shaderId, portal.shaderId or if (effect.gateway) ShaderTextureIds.END_GATEWAY else ShaderTextureIds.END_PORTAL)
                        assertEquals(ShaderTextureIds.handle(texture.shaderId), ShaderTextureIds.handle(portal.shaderId))
                        assertEquals(tint, ChatColors.WHITE)
                        for (vertex in 0 until 4) {
                            assertTrue(positions[vertex * 2] in 0.0f..16.0f)
                            assertTrue(positions[vertex * 2 + 1] in 0.0f..16.0f)
                        }
                    }
                }
                ItemStackDrawer.gui(context, state, stack, Vec2f.EMPTY, Vec2f(16.0f), consumer, null)
                assertEquals(quads, 6)
            }
        } finally {
            BlockEntityRenderSystem.unload(context)
        }
    }

    fun `gui shader holds the end cube textures`() {
        val context = renderContext()
        val shader = context.system.shader.create(libreblock("gui")) { GUIShader(it) }.apply { load() }
        assertTrue(EndCubeRenderer.setup(context, shader))
        val native = shader.native as DummyNativeShader
        assertEquals(native.uints["uSkyTexture"], context.textures.static[EndCubeRenderer.SKY]!!.shaderId)
        assertEquals(native.uints["uPortalTexture"], context.textures.static[EndCubeRenderer.PORTAL]!!.shaderId)
    }

    fun `end cube portal fallback leaves its faces in the world or hand batch`() {
        val context = renderContext()
        try {
            val backend = PackBackendFake().apply { batch = PackBatch.SCREEN }
            context.packEffects = PackEffects(backend, context.packFrame(backend)) { null }
            val matrix = MMat4f().unsafe
            EndCubeRenderer.drawItem(context, matrix, EndCubeEffect.PORTAL)
            EndCubeRenderer.drawItem(context, matrix, EndCubeEffect.PORTAL, Mat4f())
            val stride = PackShaderFamilies.PLAIN.stride
            assertEquals(backend.skipped, listOf(Triple(PackBatch.WORLD, 24, stride), Triple(PackBatch.HAND, 24, stride)))
        } finally {
            context.packEffects = null
            BlockEntityRenderSystem.unload(context)
        }
    }

    fun `end cube textures wait for their upload`() {
        val context = EntityRendererTestUtil.createContext()
        context.prepare(mapOf(), mapOf(EndCubeRenderer.SKY to png(16, 16, red), EndCubeRenderer.PORTAL to png(16, 16, blue)))
        EndCubeRenderer.register(context)
        context.textures.static.load(null)
        context::thread.forceSet(Thread.currentThread())
        val shader = context.system.shader.create(libreblock("gui")) { GUIShader(it) }.apply { load() }
        assertFalse(EndCubeRenderer.setup(context, shader))
        context.textures.static.upload(null)
        assertTrue(EndCubeRenderer.setup(context, shader))
    }

    private class OutlineCapture : BlockVertexConsumer {
        val positions = ArrayList<FloatArray>()
        val uv = ArrayList<FloatArray>()
        val tints = ArrayList<RGBColor>()
        override fun ensureSize(primitives: Int) = Unit

        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
            assertEquals(offset, Vec3f.EMPTY)
            this.positions += positions.copyOf()
            this.uv += uv.raw.copyOf()
            this.tints += tint
        }
    }

    fun `end cube item outline covers the unit cube at uv zero with the outline color`() {
        val context = renderContext()
        try {
            val white = context.textures.whiteTexture.texture
            val capture = OutlineCapture()
            val matrix = layer(SpecialModel.EndCube(EndCubeEffect.PORTAL), context, ItemStack(object : Item(minecraft("test")) {})).transform(DisplayContext.GROUND)
            EndCubeRenderer.outline(capture, white, matrix)
            assertEquals(capture.positions.size, 6)
            for (quad in 0 until capture.positions.size) {
                for (vertex in 0 until 4) assertEquals(PackedUV(capture.uv[quad][vertex]), PackedUV(0.0f, 0.0f))
                assertEquals(capture.tints[quad], ChatColors.WHITE.rgb())
                val raw = BlockEntityRenderLogic.END_CUBE_FACES.values.elementAt(quad)
                for (vertex in 0 until 4) {
                    val point = CodeModelEmitter.transform(matrix, raw[vertex * 3], raw[vertex * 3 + 1], raw[vertex * 3 + 2])
                    assertEquals(capture.positions[quad][vertex * 3], point.x, 1.0E-5f)
                    assertEquals(capture.positions[quad][vertex * 3 + 1], point.y, 1.0E-5f)
                    assertEquals(capture.positions[quad][vertex * 3 + 2], point.z, 1.0E-5f)
                }
            }
        } finally {
            BlockEntityRenderSystem.unload(context)
        }
    }
}
