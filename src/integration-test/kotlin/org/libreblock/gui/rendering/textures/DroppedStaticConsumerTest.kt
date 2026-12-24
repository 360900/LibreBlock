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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.biomes.BiomePrecipitation
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.WorldTestUtil.initialize
import org.libreblock.data.world.biome.source.DummyBiomeSource
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.weather.WorldWeather
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.RenderLoader.reloadTextures
import org.libreblock.gui.rendering.chunk.breaking.BlockBreakRenderer
import org.libreblock.gui.rendering.chunk.breaking.BreakAnimation
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshesBuilder
import org.libreblock.gui.rendering.chunk.mesh.cache.ChunkMeshCache
import org.libreblock.gui.rendering.chunk.mesh.details.ChunkMeshDetails
import org.libreblock.gui.rendering.chunk.mesher.SolidSectionMesher
import org.libreblock.gui.rendering.chunk.transparency.ImprovedTransparency
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.framebuffer.FramebufferManager
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.FireOverlay
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.SimpleOverlay
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.SpyglassOverlay
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.WaterOverlay
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.models.block.state.baked.TestBlockModels
import org.libreblock.gui.rendering.models.fluid.FluidModel
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.sky.weather.WeatherRenderer
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyStaticTextureArray
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.KUtil.startInit
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** rendering/textures rule 2: consumers skip a texture dropped as oversized and draw it again once a reload restores it. */
@Test(groups = ["textures"])
class DroppedStaticConsumerTest {
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()
    private val oversized = DummyStaticTextureArray.MAX_RESOLUTION + 16

    private class TestSimpleOverlay(context: RenderContext, override val texture: Texture) : SimpleOverlay(context) {
        override val render = true
    }

    private fun countDraws(context: RenderContext, block: () -> Unit): Int {
        val system = context.system as DummyRenderSystem
        var draws = 0
        system.onDraw = { draws++ }
        try {
            block()
        } finally {
            system.onDraw = null
        }
        return draws
    }

    private fun guiRenderer(context: RenderContext): GUIRenderer {
        context::window.forceSet(DummyWindow().apply { size = Vec2i(1920, 1080) })
        context.environment = RenderEnvironment.from(context.requireSession())
        context::framebuffer.forceSet(FramebufferManager::class.java.allocate())
        context::renderer.forceSet(RendererManager(context))
        return context.renderer.register(GUIRenderer)!!
    }

    fun `dropped weather sheets are skipped and recover on reload`() {
        val context = EntityRendererTestUtil.createContext()
        val session = context.requireSession()
        val rainy = Biome(libreblock("rainy"), temperature = 0.8f, downfall = 0.4f, precipitation = BiomePrecipitation.RAIN)
        session.world.initialize(1) { DummyBiomeSource(rainy) }
        session.world.weather = WorldWeather.SUNNY.withRain(1.0f)
        val rain = minecraft("textures/environment/rain.png")
        val snow = minecraft("textures/environment/snow.png")
        val upper = mutableMapOf(rain to png(16, 16, red), snow to png(16, 16, blue))
        context.prepare(mapOf(), upper)
        val renderer = WeatherRenderer(session, context)
        renderer.init(SimpleLatch(0))
        context.upload()
        renderer.registerLayers()
        val draw = renderer.layers.elements.single().renderer
        try {
            renderer.prepareDrawAsync()
            renderer.postPrepareDraw()
            assertTrue(countDraws(context, draw) > 0)

            upper[rain] = png(16, oversized, red)
            upper[snow] = png(16, oversized, blue)
            context.reloadTextures()
            assertFalse(context.textures.static[rain]!!.uploaded)
            assertFalse(context.textures.static[snow]!!.uploaded)
            renderer.prepareDrawAsync()
            renderer.postPrepareDraw()
            assertEquals(countDraws(context, draw), 0)

            upper[rain] = png(16, 16, red)
            upper[snow] = png(16, 16, blue)
            context.reloadTextures()
            renderer.prepareDrawAsync()
            renderer.postPrepareDraw()
            assertTrue(countDraws(context, draw) > 0)
        } finally {
            renderer.unload()
        }
    }

    fun `dropped spyglass scope is skipped and recovers on reload`() {
        val context = EntityRendererTestUtil.createContext()
        context::tints.forceSet(TintManager(context))
        val file = minecraft("textures/misc/spyglass_scope.png")
        val upper = mutableMapOf(file to png(64, 64, red))
        context.prepare(mapOf(), upper)
        guiRenderer(context)
        val overlay = SpyglassOverlay(context)
        context.upload()
        val texture = context.textures.static[file]!!
        try {
            assertTrue(texture.uploaded)
            assertTrue(countDraws(context) { overlay.draw() } > 0)

            upper[file] = png(16, oversized, red)
            context.reloadTextures()
            assertFalse(texture.uploaded)
            assertEquals(countDraws(context) { overlay.draw() }, 0)

            upper[file] = png(64, 64, red)
            context.reloadTextures()
            assertTrue(texture.uploaded)
            assertTrue(countDraws(context) { overlay.draw() } > 0)
        } finally {
            overlay.unload()
        }
    }

    fun `dropped simple overlay is skipped and recovers on reload`() {
        val context = EntityRendererTestUtil.createContext()
        context::tints.forceSet(TintManager(context))
        val file = minecraft("textures/misc/simple_overlay.png")
        val upper = mutableMapOf(file to png(16, 16, red))
        context.prepare(mapOf(), upper)
        val texture = context.textures.static.create(file)
        context.upload()
        val overlay = TestSimpleOverlay(context, texture)
        try {
            assertTrue(texture.uploaded)
            assertTrue(countDraws(context) { overlay.draw() } > 0)

            upper[file] = png(16, oversized, red)
            context.reloadTextures()
            assertFalse(texture.uploaded)
            assertEquals(countDraws(context) { overlay.draw() }, 0)

            upper[file] = png(16, 16, red)
            context.reloadTextures()
            assertTrue(texture.uploaded)
            assertTrue(countDraws(context) { overlay.draw() } > 0)
        } finally {
            overlay.unload()
        }
    }

    fun `water overlay uses the hand perspective`() {
        val context = EntityRendererTestUtil.createContext()
        context::window.forceSet(DummyWindow().apply { size = Vec2i(1920, 1080) })
        context.requireSession().player.startInit()
        context::tints.forceSet(TintManager(context))
        context.prepare(mapOf(), mapOf(minecraft("textures/misc/underwater.png") to png(16, 16, blue)))
        val overlay = WaterOverlay(context)
        context.upload()
        try {
            val matrix = context.camera.matrix
            matrix::fov.forceSet(120.0f)
            overlay.draw()
            val field = WaterOverlay::class.java.getDeclaredField("projection").apply { isAccessible = true }
            val hand = matrix.perspective(matrix.handFov, Vec2f(1920.0f, 1080.0f))._0
            assertEquals(field[overlay], hand)
            assertNotEquals(field[overlay], matrix.perspective(matrix.fov)._0)

            matrix::fov.forceSet(30.0f)
            overlay.draw()
            assertEquals(field[overlay], hand)
        } finally {
            overlay.unload()
        }
    }

    fun `dropped water overlay is skipped and recovers on reload`() {
        val context = EntityRendererTestUtil.createContext()
        context::window.forceSet(DummyWindow().apply { size = Vec2i(1920, 1080) })
        context.requireSession().player.startInit()
        context::tints.forceSet(TintManager(context))
        val file = minecraft("textures/misc/underwater.png")
        val upper = mutableMapOf(file to png(16, 16, blue))
        context.prepare(mapOf(), upper)
        val overlay = WaterOverlay(context)
        context.upload()
        val texture = context.textures.static[file]!!
        try {
            assertTrue(texture.uploaded)
            assertTrue(countDraws(context) { overlay.draw() } > 0)

            upper[file] = png(16, oversized, blue)
            context.reloadTextures()
            assertFalse(texture.uploaded)
            assertEquals(countDraws(context) { overlay.draw() }, 0)

            upper[file] = png(16, 16, blue)
            context.reloadTextures()
            assertTrue(texture.uploaded)
            assertTrue(countDraws(context) { overlay.draw() } > 0)
        } finally {
            overlay.unload()
        }
    }

    fun `dropped fire overlay is skipped and recovers on reload`() {
        val context = EntityRendererTestUtil.createContext()
        context::window.forceSet(DummyWindow().apply { size = Vec2i(1920, 1080) })
        context::tints.forceSet(TintManager(context))
        val file = minecraft("textures/block/fire_1.png")
        val upper = mutableMapOf(file to png(16, 16, red))
        context.prepare(mapOf(), upper)
        val overlay = FireOverlay(context)
        context.upload()
        val texture = context.textures.static[file]!!
        try {
            assertTrue(texture.uploaded)
            assertTrue(countDraws(context) { overlay.draw() } > 0)

            upper[file] = png(16, oversized, red)
            context.reloadTextures()
            assertFalse(texture.uploaded)
            assertEquals(countDraws(context) { overlay.draw() }, 0)

            upper[file] = png(16, 16, red)
            context.reloadTextures()
            assertTrue(texture.uploaded)
            assertTrue(countDraws(context) { overlay.draw() } > 0)
        } finally {
            overlay.unload()
        }
    }

    private class TestFluidModel(override val still: Texture, override val flowing: Texture, override val overlay: Texture?) : FluidModel {
        override fun load(context: RenderContext) = Unit
    }

    private fun waterSession(context: RenderContext): PlaySession {
        val session = context.requireSession()
        session.world.initialize(1) { DummyBiomeSource(null) }
        val water = session.registries.block[minecraft("water")]!!.states.default
        for (x in 0 until 16) for (z in 0 until 16) for (y in 1 until 6) session.world[BlockPosition(x, y, z)] = water
        return session
    }

    private fun meshQuads(context: RenderContext, session: PlaySession): Int {
        val section = session.world.chunks[0, 0]!!.sections[0]!!
        val builder = ChunkMeshesBuilder(context, section, ChunkMeshDetails.ALL)
        try {
            SolidSectionMesher(context).mesh(section, ChunkMeshCache(context), section.chunk.neighbours, section.neighbours, builder)
            return builder.opaque.size + builder.opaque.unique
        } finally {
            builder.drop()
        }
    }

    fun `dropped fluid textures are skipped and recover on reload`() {
        val context = EntityRendererTestUtil.createContext()
        context::tints.forceSet(TintManager(context))
        val stillFile = minecraft("textures/block/water_still.png")
        val flowFile = minecraft("textures/block/water_flow.png")
        val overlayFile = minecraft("textures/block/water_overlay.png")
        val upper = mutableMapOf(
            stillFile to png(16, 16, red),
            flowFile to png(16, 16, red),
            overlayFile to png(16, 16, red),
        )
        context.prepare(mapOf(), upper)
        val session = waterSession(context)
        val still = context.textures.static.create(stillFile)
        val flowing = context.textures.static.create(flowFile)
        val overlay = context.textures.static.create(overlayFile)
        context.upload()
        val fluid = session.registries.fluid[WaterFluid.Companion]!!
        val previous = fluid.model
        fluid.model = TestFluidModel(still, flowing, overlay)
        try {
            assertTrue(still.uploaded && flowing.uploaded && overlay.uploaded)
            assertTrue(meshQuads(context, session) > 0)

            upper[stillFile] = png(16, oversized, red)
            upper[flowFile] = png(16, oversized, red)
            upper[overlayFile] = png(16, oversized, red)
            context.reloadTextures()
            assertFalse(still.uploaded)
            assertFalse(flowing.uploaded)
            assertFalse(overlay.uploaded)
            assertEquals(meshQuads(context, session), 0)

            upper[stillFile] = png(16, 16, red)
            upper[flowFile] = png(16, 16, red)
            upper[overlayFile] = png(16, 16, red)
            context.reloadTextures()
            assertTrue(still.uploaded && flowing.uploaded && overlay.uploaded)
            assertTrue(meshQuads(context, session) > 0)
        } finally {
            fluid.model = previous
        }
    }

    fun `dropped block breaking overlay is skipped and recovers on reload`() {
        val context = EntityRendererTestUtil.createContext()
        context::tints.forceSet(TintManager(context))
        context::transparency.forceSet(ImprovedTransparency(context))
        context::thread.forceSet(Thread.currentThread())
        context::framebuffer.forceSet(FramebufferManager::class.java.allocate())
        context::renderer.forceSet(RendererManager(context))
        val session = context.requireSession()
        session.world.initialize(1) { DummyBiomeSource(null) }
        val stone = session.registries.block[minecraft("stone")]!!.states.default
        val model = stone.model
        stone.model = TestBlockModels.TEST1 // the registries have models only after another test loaded some
        session.world[BlockPosition(0, 0, 0)] = stone
        session.world.breaking.update(1, BlockPosition(0, 0, 0), 0, 0L)
        val stage0 = minecraft("textures/block/destroy_stage_0.png")
        val upper = mutableMapOf(stage0 to png(16, 16, red))
        context.prepare(mapOf(), upper)
        val animation = BreakAnimation.load(context.textures)
        context.upload()
        val renderer = BlockBreakRenderer(context, animation)
        val texture = animation[0]!!
        renderer.registerLayers()
        val draw = renderer.layers.elements.first().renderer
        try {
            assertTrue(texture.uploaded)
            renderer.prepareDrawAsync()
            renderer.postPrepareDraw()
            assertTrue(countDraws(context) { draw() } > 0)

            upper[stage0] = png(16, oversized, red)
            context.reloadTextures()
            assertFalse(texture.uploaded)
            assertEquals(countDraws(context) { draw() }, 0)

            upper[stage0] = png(16, 16, red)
            context.reloadTextures()
            assertTrue(texture.uploaded)
            assertTrue(countDraws(context) { draw() } > 0)
        } finally {
            renderer.unload()
            stone.model = model
        }
    }
}
