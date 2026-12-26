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
package org.libreblock.gui.rendering.textures

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.synced.SyncedSchemas
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.RenderLoader.reloadTextures
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.renderer.beam.BeamDrawer
import org.libreblock.gui.rendering.chunk.entities.renderer.end.EndCubeRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.feature.shadow.ShadowRegister
import org.libreblock.gui.rendering.font.renderer.component.DummyComponentConsumer
import org.libreblock.gui.rendering.font.renderer.component.DummyComponentConsumer.RenderedQuad
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerSprites
import org.libreblock.gui.rendering.gui.gui.screen.container.Draw
import org.libreblock.gui.rendering.gui.gui.screen.container.LoomScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.DummyGuiVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.base.texture.TextureSampler
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.data.TextureData
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.texture.DummyStaticTextureArray
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.gui.rendering.textures.TextureTestUtil.Pack
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** rendering/textures rule 2: a texture dropped as oversized leaves the loaded state, so state-checking consumers skip it. */
@Test(groups = ["textures"])
class DroppedTextureTest {
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()
    private val oversized = DummyStaticTextureArray.MAX_RESOLUTION + 16

    /** A worker loads a texture while the render thread waits for its state. */
    @Test(timeOut = 60_000)
    fun `a texture that says it is loaded is complete`() {
        val data = TextureData(RGBA8Buffer(Vec2i(1, 1)))
        val sampler = TextureSampler.STANDALONE
        val snapshot = Texture.Snapshot(TextureStates.LOADED, Vec2i(1, 1), null, null, null, sampler, TextureTransparencies.OPAQUE, data, null)
        val textures = Array(200_000) { Texture(MemoryLoader { RGBA8Buffer(Vec2i(1, 1)) }) }
        val seen = AtomicInteger(-1)
        val worker = thread {
            for ((index, texture) in textures.withIndex()) {
                while (seen.get() < index - 1) Thread.onSpinWait()
                texture.restore(snapshot)
            }
        }
        var torn = 0
        for ((index, texture) in textures.withIndex()) {
            while (texture.state != TextureStates.LOADED) Thread.onSpinWait()
            val loaded: TextureData? = texture.data
            if (loaded !== data || texture.sampler !== sampler) torn++
            seen.set(index)
        }
        worker.join()
        assertEquals(torn, 0)
    }

    /** rendering/entity-light-shadows B11: no shadow is drawn while its texture is dropped. */
    fun `dropped shadow is skipped until a reload restores it`() {
        val entities = EntityRendererTestUtil.create()
        val context = entities.context
        val upper = mutableMapOf<ResourceLocation, ByteArray>()
        context.prepare(mapOf(ShadowRegister.TEXTURE to png(8, 16, red, blue)), upper)
        val base = context.textures.static.uploaded().toSet()
        entities.features.shadow.init()
        context.upload()
        val shadow = (context.textures.static.uploaded() - base).single()
        assertTrue(shadow.uploaded)
        upper[ShadowRegister.TEXTURE] = png(8, oversized, red)
        context.reloadTextures()
        assertTrue(shadow.state != TextureStates.LOADED)
        assertFalse(shadow.uploaded)
        assertFalse(entities.features.shadow.use())

        upper.remove(ShadowRegister.TEXTURE)
        context.reloadTextures()
        assertTrue(shadow.state == TextureStates.LOADED)
        assertTrue(shadow.uploaded)
    }

    fun `dropped beam texture is skipped by BeamDrawer`() {
        val context = EntityRendererTestUtil.createContext()
        val upper = mutableMapOf<ResourceLocation, ByteArray>(BeamDrawer.BEACON to png(16, 16, red))
        context.prepare(mapOf(), upper)
        BeamDrawer.register(context)
        context.upload()
        val beam = context.textures.static[BeamDrawer.BEACON]!!
        assertTrue(beam.uploaded)

        upper[BeamDrawer.BEACON] = png(16, oversized, red)
        context.reloadTextures()
        assertTrue(beam.state != TextureStates.LOADED)
        assertFalse(beam.uploaded)
        val system = BlockEntityRenderSystem.of(context)
        try {
            BeamDrawer.draw(system, BlockPosition.EMPTY, BeamDrawer.BEACON, 0.0f, 1.0f, 1.0f, 0.5f, 0.5f, 0xFFFFFFFF.toInt(), 0.0f)
        } finally {
            BlockEntityRenderSystem.unload(context)
        }
    }

    fun `dropped end portal texture is skipped by EndCubeRenderer`() {
        val context = EntityRendererTestUtil.createContext()
        val upper = mutableMapOf<ResourceLocation, ByteArray>(
            EndCubeRenderer.SKY to png(16, 16, red),
            EndCubeRenderer.PORTAL to png(16, 16, blue),
        )
        context.prepare(mapOf(), upper)
        EndCubeRenderer.register(context)
        context.upload()
        val portal = context.textures.static[EndCubeRenderer.PORTAL]!!
        assertTrue(portal.uploaded)

        upper[EndCubeRenderer.PORTAL] = png(16, oversized, blue)
        context.reloadTextures()
        assertTrue(portal.state != TextureStates.LOADED)
        assertFalse(portal.uploaded)
        val system = BlockEntityRenderSystem.of(context)
        val mesh = EndCubeRenderer.cube(context, Directions.VALUES.toSet())!!.apply { load() }
        try {
            EndCubeRenderer.draw(system, mesh, Mat4f(), false)
        } finally {
            mesh.unload()
            BlockEntityRenderSystem.unload(context)
        }
    }

    private fun guiContext(): Pair<GUIRenderer, MutableMap<ResourceLocation, ByteArray>> {
        val gui = GuiRenderTestUtil.create()
        val context = gui.context
        context::textures.forceSet(DummyTextureManager(context))
        val upper = mutableMapOf<ResourceLocation, ByteArray>()
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(0))).apply { this += Pack(upper) }
        context::queue.forceSet(Queue(runner = Runnable::run))
        context.environment = RenderEnvironment(createProfiles(), assets, null)
        context.profile = context.environment.profiles.rendering
        context.textures.loadDefaultTextures()
        context.textures.static.load(null)
        context.textures.static.upload(null)
        context.textures.atlases = TextureAtlasRegistry.build(context.environment.assets, 4, TextureFiltering.NONE, 2, 16384)
        return gui to upper
    }

    private class RecordingConsumer : DummyGuiVertexConsumer() {
        var quads = 0
        var texture: ShaderTexture? = null

        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            quads++
            this.texture = texture
        }
    }

    fun `custom tooltip sprites are resolved from the gui atlas`() {
        val gui = GuiRenderTestUtil.create()
        val context = gui.context
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(0)))
        assets += MemoryAssetsManager().apply {
            push(minecraft("textures/gui/sprites/tooltip/custom_background.png"), png(8, 8, red))
            push(minecraft("textures/gui/sprites/tooltip/custom_frame.png"), png(8, 8, blue))
            push(minecraft("atlases/gui.json"), """{"sources":[{"type":"single","resource":"gui/sprites/tooltip/custom_background","sprite":"tooltip/custom_background"},{"type":"single","resource":"gui/sprites/tooltip/custom_frame","sprite":"tooltip/custom_frame"}]}""")
        }
        context::queue.forceSet(Queue(runner = Runnable::run))
        context.environment = RenderEnvironment(createProfiles(), assets, null)
        context.profile = context.environment.profiles.rendering
        context.textures.loadDefaultTextures()
        context.textures.static.load(null)
        context.textures.static.upload(null)
        context.textures.atlases = TextureAtlasRegistry.build(context.environment.assets, 4, TextureFiltering.NONE, 2, 16384)
        val sprite = ContainerSprites[gui, "tooltip/custom_background"]
        assertNotNull(sprite)
        assertSame(sprite, ContainerSprites[gui, "tooltip/custom_background"])
        context.queue.work()
        assertTrue(sprite!!.texture.uploaded)
        val consumer = DummyComponentConsumer()
        ContainerSprites.Canvas(HudCanvas(gui, Vec2f.EMPTY, consumer, null)).sprite("tooltip/custom_background", 10, 10, 20, 20)
        assertEquals(consumer.quads, listOf(RenderedQuad(Vec2f(10, 10), Vec2f(30, 30))))
    }

    fun `the loom icon of an unreadable pattern is the missing texture`() {
        val (gui, _) = guiContext()
        val consumer = RecordingConsumer()
        val canvas = ContainerSprites.Canvas(HudCanvas(gui, Vec2f.EMPTY, consumer, null))
        for (draw in LoomScreen.patternIcon(SyncedSchemas.UNREADABLE, 0, 0)) canvas.draw(draw)
        assertSame(consumer.texture, gui.context.textures.debugTexture)
    }

    fun `dropped container texture is skipped by the container canvas`() {
        val (gui, upper) = guiContext()
        val context = gui.context
        val file = minecraft("textures/gui/icon.png")
        upper[file] = png(16, 16, red)
        context.textures.static.create(file)
        context.upload()
        val texture = context.textures.static[file]!!
        assertTrue(texture.uploaded)

        upper[file] = png(16, oversized, red)
        context.reloadTextures()
        assertTrue(texture.state != TextureStates.LOADED)
        assertFalse(texture.uploaded)
        val consumer = RecordingConsumer()
        val canvas = ContainerSprites.Canvas(HudCanvas(gui, Vec2f.EMPTY, consumer, null))
        canvas.draw(Draw.Texture(file, 0, 0, 16, 16, 0.0f, 0.0f, 1.0f, 1.0f))
        assertEquals(consumer.quads, 0)
    }
}
