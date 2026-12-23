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

package org.libreblock.gui.rendering.chunk.transients

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.registries.blocks.TestBlocks
import org.libreblock.data.registries.blocks.base.BlockBase
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.dimension.effects.minecraft.NetherEffects
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.breaking.BlockBreakRenderer
import org.libreblock.gui.rendering.chunk.breaking.BreakAnimation
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.mesher.TerrainSeeds
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.entities.feature.block.BlockMeshBuilder
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.light.CardinalLights
import org.libreblock.gui.rendering.particle.ParticleRenderer
import org.libreblock.gui.rendering.models.block.state.render.BlockRender
import org.libreblock.gui.rendering.models.block.state.render.WorldRenderProps
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.settings.DefaultSettings
import org.libreblock.gui.rendering.system.base.layer.LayerTransparency
import org.libreblock.gui.rendering.system.base.layer.TranslucentLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.util.MonotonicClock
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** Transient blocks drawn like moving piston blocks: one mesh per position seeded there, the moving block pipeline, no neighbour culling. */
@Test(groups = ["block_entity_rendering"])
class TransientBlockRendererTest {

    /** Records each mesh build: the position seed's first draw and the neighbour lights passed. */
    private class Model(override val translucent: Boolean) : BlockRender {
        val builds = mutableListOf<Long>()
        var light: ByteArray? = ByteArray(0)
        var diffuse: Boolean? = null

        override fun render(consumer: BlockVertexConsumer, state: BlockState, tints: RGBArray?, offset: Vec3f?, light: ByteArray?, random: Random?) {
            builds += random!!.nextLong()
            this.light = light
            diffuse = (consumer as BlockMeshBuilder).diffuse
        }

        override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?) = throw AssertionError()
        override fun render(consumer: BlockVertexConsumer, state: BlockState, tints: RGBArray?, offset: Vec3f?, light: ByteArray?) = throw AssertionError()
        override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) = throw AssertionError()
        override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) = throw AssertionError()
    }

    private class Setup(val context: RenderContext, val dummy: DummyRenderSystem, val settings: MutableList<RenderSettings>, val renderer: TransientBlockRenderer) {
        var draws = 0

        init {
            dummy.onDraw = { draws++ }
        }

        fun draw() {
            TransientBlockRenderer::class.java.getDeclaredMethod("draw").apply { isAccessible = true }.invoke(renderer)
        }

        fun meshes() = (TransientBlockRenderer::class.java.getDeclaredField("meshes").apply { isAccessible = true }.get(renderer) as Map<*, *>).size
    }

    private fun setup(): Setup {
        val context = EntityRendererTestUtil.createContext()
        context::tints.forceSet(TintManager(context))
        context::thread.forceSet(Thread.currentThread())
        val dummy = context.system as DummyRenderSystem
        val applied = mutableListOf<RenderSettings>()
        context::system.forceSet(object : RenderSystem by dummy {
            override fun set(settings: RenderSettings) {
                applied += settings
                dummy.set(settings)
            }
        })
        return Setup(context, dummy, applied, TransientBlockRenderer(context))
    }

    private fun state(name: String, model: Model): BlockState {
        val state = TestBlocks.TestBlock(libreblock(name)).states.default
        state.model = model
        return state
    }

    private fun seed(state: BlockState, position: BlockPosition) = Random(TerrainSeeds.seedPosition(state, position).hash).nextLong()

    fun `each position gets its own mesh seeded at that position`() {
        val setup = setup()
        try {
            val model = Model(translucent = false)
            val state = state("transient_opaque", model)
            val a = BlockPosition(3, 64, 3)
            val b = BlockPosition(-40, 10, 900)
            val blocks = TransientBlocks.of(setup.context)
            blocks.add(a, state, 0L)
            blocks.add(b, state, 0L)
            setup.renderer.prepareDrawAsync()
            setup.draw()

            assertEquals(model.builds, listOf(seed(state, a), seed(state, b)))
            assertNull(model.light)
            assertEquals(setup.draws, 2)
            assertEquals(setup.settings, listOf(DefaultSettings.OPAQUE, DefaultSettings.OPAQUE))
            assertEquals(setup.meshes(), 2)

            setup.draw()
            assertEquals(model.builds.size, 2)
            assertEquals(setup.draws, 4)
        } finally {
            BlockEntityRenderSystem.unload(setup.context)
        }
    }

    fun `a translucent model draws with blending`() {
        val setup = setup()
        try {
            val state = state("transient_translucent", Model(translucent = true))
            TransientBlocks.of(setup.context).add(BlockPosition(1, 2, 3), state, 0L)
            setup.renderer.prepareDrawAsync()
            setup.draw()

            assertEquals(setup.settings, listOf(DefaultSettings.TRANSLUCENT))
            assertTrue(DefaultSettings.TRANSLUCENT.blending)
        } finally {
            BlockEntityRenderSystem.unload(setup.context)
        }
    }

    fun `air variants are not drawn even with a model`() {
        val setup = setup()
        try {
            val model = Model(translucent = false)
            val block = object : TestBlocks.TestBlock(minecraft("cave_air")) {
                override val base get() = AIR_BASE
            }
            val state = block.states.default
            state.model = model
            TransientBlocks.of(setup.context).add(BlockPosition(1, 2, 3), state, 0L)
            setup.renderer.prepareDrawAsync()
            setup.draw()

            assertEquals(model.builds, emptyList<Long>())
            assertEquals(setup.draws, 0)
            assertEquals(setup.meshes(), 0)
        } finally {
            BlockEntityRenderSystem.unload(setup.context)
        }
    }

    fun `expired entries are not drawn and their meshes are freed`() {
        val setup = setup()
        try {
            val state = state("transient_expired", Model(translucent = false))
            val blocks = TransientBlocks.of(setup.context)
            blocks.add(BlockPosition(1, 2, 3), state, 0L)
            setup.renderer.prepareDrawAsync()
            setup.draw()
            assertEquals(setup.meshes(), 1)

            blocks.add(BlockPosition(1, 2, 3), state, 0L)
            blocks.drain(MonotonicClock.millis - TransientBlocks.LIFETIME) { null }
            setup.draw()
            assertEquals(setup.draws, 1)
            assertEquals(setup.meshes(), 0)
        } finally {
            BlockEntityRenderSystem.unload(setup.context)
        }
    }

    fun `transient blocks are diffuse and use the dimension's cardinal lights`() {
        val setup = setup()
        try {
            val model = Model(translucent = false)
            val state = state("transient_lighting", model)
            setup.context.requireSession().world.dimension = DimensionProperties(effects = NetherEffects)
            TransientBlocks.of(setup.context).add(BlockPosition(1, 2, 3), state, 0L)
            setup.renderer.prepareDrawAsync()
            setup.draw()
            assertEquals(model.diffuse, true)
            assertEquals(BlockEntityRenderSystem.of(setup.context).block.lights, CardinalLights.NETHER)
        } finally {
            BlockEntityRenderSystem.unload(setup.context)
        }
    }

    fun `transient blocks draw after breaking overlays and before particles`() {
        val setup = setup()
        setup.renderer.registerLayers()
        val transient = setup.renderer.layers.elements.single().layer
        val breaking = BlockBreakRenderer(setup.context, BreakAnimation(emptyArray())).apply { registerLayers() }
        val overlay = breaking.layers.elements.single { it.layer.transparency == LayerTransparency.TRANSLUCENT }.layer

        assertTrue(EntityLayer.TranslucentBlocks.priority < overlay.priority)
        assertTrue(overlay.priority < transient.priority)
        assertTrue(transient.priority < TranslucentLayer.priority)
        assertTrue(transient.priority < ParticleRenderer.PARTICLE_TRANSLUCENT.priority)
        assertEquals(
            setOf(EntityLayer.TranslucentBelow.priority, EntityLayer.Shadow.priority, EntityLayer.Translucent.priority, EntityLayer.TranslucentBlocks.priority, overlay.priority, transient.priority, TranslucentLayer.priority).size,
            7,
        )
    }

    private companion object {
        val AIR_BASE = BlockBase(air = true)
    }
}
