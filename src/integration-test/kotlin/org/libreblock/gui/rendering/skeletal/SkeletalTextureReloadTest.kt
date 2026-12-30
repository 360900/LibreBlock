/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package org.libreblock.gui.rendering.skeletal

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.RenderLoader.reloadTextures
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.chunk.entities.model.ModelCube
import org.libreblock.gui.rendering.chunk.entities.model.ModelPart
import org.libreblock.gui.rendering.chunk.entities.model.SkeletalModelBuilder
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.shader.pack.model.ModelVertices
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.skeletal.mesh.SkeletalMesh.SkeletalMeshStruct
import org.libreblock.gui.rendering.skeletal.shader.InstancedSkeletalShader
import org.libreblock.gui.rendering.skeletal.shader.LightmapSkeletalShader
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds.CLAMP
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds.LINEAR
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds.WRAP
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureData
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.util.collections.MemoryOptions
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.FloatBuffer
import java.nio.IntBuffer
import javax.imageio.ImageIO

/** A retained skeletal mesh samples the current standalone textures after a resource reload (rendering/textures 52 and 53). */
@Test(groups = ["skeletal", "textures"])
class SkeletalTextureReloadTest {
    private val modelId = libreblock("checker_model")
    private val checker = libreblock("entity/checker")
    private val trim = libreblock("entity/trim")

    private fun png(size: Int): ByteArray {
        val image = BufferedImage(size, size, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until size) for (x in 0 until size) image.setRGB(x, y, if ((x + y) % 2 == 0) 0 else 0xFFFFFF)
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    private fun part(id: ResourceLocation, size: Int) = ModelPart(cubes = listOf(
        ModelCube(id, Vec2i(size, size), Vec2i.EMPTY, Vec3f.EMPTY, Vec3f(4.0f), faces = setOf(Directions.NORTH)),
    ))

    /** Tracks the uploads and releases the dummy ignores. */
    private class Buffers(private val system: DummyRenderSystem) : RenderSystem by system {
        override var softwareRasterizer = false
        val live = HashSet<VertexBuffer>()
        var created = 0
        var dropped = 0
        var failInit = false

        override fun createVertexBuffer(struct: MeshStruct, data: FloatBuffer, primitive: PrimitiveTypes, index: IntBuffer?, reused: Boolean): VertexBuffer {
            val buffer = system.createVertexBuffer(struct, data, primitive, index, reused)
            created++
            return object : VertexBuffer by buffer {
                override fun init() {
                    check(!failInit) { "init" }
                    check(live.add(buffer))
                }

                override fun unload() = check(live.remove(buffer))

                override fun drop() {
                    check(buffer !in live)
                    dropped++
                }
            }
        }
    }

    private inner class Scene(initial: Int = 0, upload: Boolean = true) : AutoCloseable {
        val context = EntityRendererTestUtil.createContext()
        val system = context.system as DummyRenderSystem
        val buffers = Buffers(system)
        val loader = context.models.skeletal
        val static = context.textures.static
        val upper = MemoryAssetsManager()
        val first: Texture
        val second: Texture

        init {
            context::thread.forceSet(Thread.currentThread())
            context::system.forceSet(buffers)
            context.profile = context.environment.profiles.rendering
            val assets = context.environment.assets
            if (initial != 0) metadata(initial)
            assets += upper
            assets += MemoryAssetsManager().apply {
                push(checker.texture(), png(16))
                push(trim.texture(), png(12))
                push(libreblock("textures/entity/trim.png.mcmeta"), """{"texture":{"blur":true,"clamp":false}}""")
            }
            static.load(null)
            static.upload(null)
            loader.register(modelId, SkeletalModelBuilder.build(BlockEntityModel(mapOf("body" to part(checker, 16), "trim" to part(trim, 12)))))
            loader.load(null)
            static.load(null)
            static.place(null)
            first = static[checker.texture()]!!
            second = static[trim.texture()]!!
            place(initial)
            loader.bake(null)
            if (upload) {
                loader.upload()
                loader.cleanup()
            }
        }

        private fun metadata(flags: Int) {
            upper.push(libreblock("textures/entity/checker.png.mcmeta"), """{"texture":{"blur":${flags and LINEAR != 0},"clamp":${flags and CLAMP != 0}}}""")
        }

        /** Stands in for array placement: the dummy gives every texture shader id zero. */
        private fun place(flags: Int, layer: Int = 37) {
            first.renderData = OpenGlTextureData(5, layer, null, first.sampler.flags(16, 16, 16))
            second.renderData = OpenGlTextureData(5, 38, Vec2f(0.75f, 0.75f), second.sampler.flags(12, 12, 16))
            assertEquals(first.shaderId, ShaderTextureIds.of(5, layer, flags))
            assertEquals(second.shaderId, ShaderTextureIds.of(5, 38, LINEAR or WRAP))
        }

        fun reload(flags: Int, layer: Int = 37) {
            metadata(flags)
            context.reloadTextures()
            place(flags, layer)
        }

        fun instance() = loader[modelId]!!.createInstance(context).apply { load() }

        fun draw(render: () -> Unit): DummyVertexBuffer {
            val drawn = ArrayList<DummyVertexBuffer>()
            system.onDraw = { drawn += it as DummyVertexBuffer }
            render()
            val buffer = drawn.single()
            assertEquals(buffers.live, setOf<VertexBuffer>(buffer))
            assertSame(buffer.struct, SkeletalMeshStruct)
            val stride = buffer.struct.floats
            assertEquals(buffer.data.size, 8 * stride)
            for (vertex in 0 until 8) {
                val id = buffer.data[(vertex + 1) * stride - 1].toRawBits()
                assertEquals(id, if (vertex < 4) first.shaderId else second.shaderId, "vertex $vertex")
            }
            return buffer
        }

        override fun close() {
            system.onDraw = null
            loader.unload()
            context.skeletal.unload()
            static.unloadSession()
            MemoryOptions.free(context.skeletal.buffer.data)
            MemoryOptions.free(context.light.map.buffer.buffer.data)
            assertTrue(buffers.live.isEmpty())
        }
    }

    fun `released models keep their buffers until the slices ran`() {
        Scene().use { scene ->
            assertTrue(scene.buffers.live.isNotEmpty())
            val slices = scene.loader.release()
            assertNull(scene.loader[modelId])
            assertTrue(scene.buffers.live.isNotEmpty())
            for (slice in slices) slice()
            assertTrue(scene.buffers.live.isEmpty())
        }
    }

    fun `a texture of another size keeps filling its faces`() {
        Scene().use { scene ->
            val instance = scene.instance()
            val before = scene.draw { instance.draw(ChatColors.WHITE.rgb()) }.data.copyOf()
            val stride = SkeletalMeshStruct.floats
            // the same layer, another layer, another layer that it fills
            for ((layer, end) in listOf(38 to Vec2f(0.5f, 0.25f), 3 to Vec2f(0.25f, 0.875f), 9 to null)) {
                scene.second.renderData = OpenGlTextureData(5, layer, end, scene.second.sampler.flags(12, 12, 16))
                val data = scene.draw { instance.draw(ChatColors.WHITE.rgb()) }.data
                for (vertex in 0 until 8) for (float in 0 until stride - 1) {
                    val scale = if (vertex < 4) 1.0f else when (float) {
                        3 -> (end?.x ?: 1.0f) / 0.75f
                        4 -> (end?.y ?: 1.0f) / 0.75f
                        else -> 1.0f
                    }
                    if (scale == 1.0f) assertEquals(data[vertex * stride + float].toRawBits(), before[vertex * stride + float].toRawBits(), "vertex $vertex, float $float") else
                        assertEquals(data[vertex * stride + float], before[vertex * stride + float] * scale, 0.00001f, "vertex $vertex, float $float")
                }
            }
            scene.second.renderData = OpenGlTextureData(5, 38, Vec2f(0.75f, 0.75f), scene.second.sampler.flags(12, 12, 16))
            assertEquals(scene.draw { instance.draw(ChatColors.WHITE.rgb()) }.data, before)
            instance.unload()
        }
    }

    fun `the shaders of a resource pack get the places of a texture of another size`() {
        Scene().use { scene ->
            val mesh = scene.loader[modelId]!!.mesh as ModelVertices
            val before = mesh.vertices!!.copyOf()
            scene.second.renderData = OpenGlTextureData(5, 9, Vec2f(0.5f, 0.25f), scene.second.sampler.flags(12, 12, 16))
            val after = mesh.vertices!! // before anything draws the buffer
            for (vertex in 0 until 8) for ((axis, scale) in listOf(3 to 0.5f / 0.75f, 4 to 0.25f / 0.75f)) {
                val index = vertex * mesh.floats + axis
                assertEquals(after[index], before[index] * if (vertex < 4) 1.0f else scale, 0.00001f, "vertex $vertex")
            }
        }
    }

    fun `metadata off on off refreshes one shared mesh for outline and normal draws`() {
        Scene().use { scene ->
            val a = scene.instance()
            val b = scene.instance()
            val before = scene.draw { a.draw(ChatColors.WHITE.rgb()) }
            val outline = scene.context.skeletal.outlineShader
            scene.reload(LINEAR or CLAMP)
            val changed = scene.draw { b.draw(outline) }
            assertNotSame(changed, before)
            assertSame(scene.draw { a.draw(LightLevel.MAX) }, changed)
            a.unload()
            scene.reload(0)
            val restored = scene.draw { b.draw(ChatColors.WHITE.rgb()) }
            assertEquals(restored.data, before.data)
            assertSame(scene.draw { b.draw(outline) }, restored)
            b.unload()
            assertEquals(scene.buffers.created, 3)
        }
    }

    fun `initial linear clamp clears on reload and unchanged reloads reuse the buffer`() {
        Scene(LINEAR or CLAMP).use { scene ->
            val instance = scene.instance()
            scene.draw { instance.draw(LightLevel.MAX) }
            scene.reload(0)
            val off = scene.draw { instance.draw(LightLevel.MAX) }
            repeat(2) {
                scene.reload(0)
                assertSame(scene.draw { instance.draw(LightLevel.MAX) }, off)
            }
            assertEquals(scene.buffers.created, 2)
            instance.unload()
        }
    }

    fun `blur and clamp change independently and a draw override does not replace the mesh textures`() {
        Scene().use { scene ->
            val instance = scene.instance()
            val shader = scene.context.skeletal.lightmapShader
            val override = SkeletalInstance.TextureOverride(scene.second, Vec2f(0.75f, 0.75f))
            for (flags in listOf(0, LINEAR, CLAMP)) {
                scene.reload(flags)
                val buffer = scene.draw { instance.draw(LightLevel.MAX, ChatColors.WHITE.rgb(), texture = override) }
                assertEquals(shader.texture, scene.second.shaderId)
                assertSame(scene.draw { instance.draw(LightLevel.MAX, ChatColors.WHITE.rgb()) }, buffer)
                assertEquals(shader.texture, LightmapSkeletalShader.NO_TEXTURE)
            }
            instance.unload()
        }
    }

    fun `relocation changes the layer even when sampler bits are unchanged`() {
        Scene(LINEAR).use { scene ->
            val instance = scene.instance()
            scene.draw { instance.draw(LightLevel.MAX) }
            scene.reload(LINEAR, layer = 73)
            scene.draw { instance.draw(LightLevel.MAX) }
            instance.unload()
        }
    }

    fun `instanced draws specialize one array on software except for glint`() {
        for (software in listOf(false, true)) Scene().use { scene ->
            scene.buffers.softwareRasterizer = software
            val batch = SkeletalBatch(scene.context).apply { load() }
            val instance = scene.instance()
            val tint = ChatColors.WHITE.rgb()
            val material = SkeletalBatch.Material(instance, false, 0, null, false, false, false, true)
            val data = FloatArray((material.transforms + 1) * Mat4f.LENGTH)
            val draw = SkeletalBatch.Instance(instance, LightLevel.MAX, tint, 1.0f, OverlayTexture.NO_OVERLAY, data)

            fun check(material: SkeletalBatch.Material, unit: Int?) {
                val buffer = scene.draw { batch.draw(material, listOf(draw)) }
                assertEquals(buffer.instanced.last(), 1)
                val native = (scene.system.shader.shader as InstancedSkeletalShader).native as DummyNativeShader
                assertEquals("NO_GLINT" in native.defines, unit != null)
                assertEquals(native.samplers["uImage"], unit)
                assertEquals(native.uints["uGlint"] ?: 0, material.glint)
            }

            try {
                check(material, if (software) 5 else null)
                check(material.copy(glint = ItemGlint.STANDARD), null)
                scene.second.renderData = OpenGlTextureData(7, 38, Vec2f(0.75f, 0.75f), LINEAR or WRAP)
                check(material, null)
                val override = material.copy(texture = scene.second, scale = Vec2f.ONE, offset = Vec2f.EMPTY)
                check(override, if (software) 7 else null)
            } finally {
                instance.unload()
                batch.unload()
            }
        }
    }

    fun `cancelled preparation drops the pending buffer without uploading it`() {
        val scene = Scene(upload = false)
        scene.use { it.reload(CLAMP) }
        assertEquals(scene.buffers.created, 1)
        assertEquals(scene.buffers.dropped, 1)
    }

    fun `a failed replacement upload is dropped and retried on the next draw`() {
        Scene().use { scene ->
            val instance = scene.instance()
            val before = scene.draw { instance.draw(LightLevel.MAX) }
            scene.reload(CLAMP)
            scene.buffers.failInit = true
            repeat(2) { assertThrows(IllegalStateException::class.java) { instance.draw(LightLevel.MAX) } }
            assertEquals(scene.buffers.created, 3)
            assertEquals(scene.buffers.dropped, 2)
            assertEquals(scene.buffers.live, setOf<VertexBuffer>(before))
            scene.buffers.failInit = false
            scene.draw { instance.draw(LightLevel.MAX) }
            assertEquals(scene.buffers.created, 4)
            instance.unload()
        }
    }

}
