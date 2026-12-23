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

package org.libreblock.gui.rendering.chunk

import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import java.util.concurrent.atomic.AtomicInteger
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.ReportedException
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.state.TestBlockStates
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.entity.BlockWithEntity
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.WorldTestUtil.initialize
import org.libreblock.data.world.biome.source.DummyBiomeSource
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderingStates
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshesBuilder
import org.libreblock.gui.rendering.chunk.mesh.cache.ChunkMeshCache
import org.libreblock.gui.rendering.chunk.mesh.details.ChunkMeshDetails
import org.libreblock.gui.rendering.chunk.mesher.SolidSectionMesher
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.WATER
import org.libreblock.gui.rendering.chunk.sections.SectionMeshManager
import org.libreblock.gui.rendering.chunk.transparency.ImprovedTransparency
import org.libreblock.gui.rendering.light.RenderLight
import org.libreblock.gui.rendering.models.baked.BakedModelTestUtil
import org.libreblock.gui.rendering.models.fluid.FluidModel
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureLoader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.gui.rendering.tint.TintProvider
import org.libreblock.gui.rendering.tint.sampler.BoxTintSampler
import org.libreblock.gui.rendering.tint.tints.fluid.WaterTintProvider
import org.libreblock.modding.event.master.EventMaster
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.versions.TestVersions
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Section builds own their caches and samplers only while current (data/resource-packs 38, world/biome-blending 5.4). */
@Test(groups = ["rendering"], singleThreaded = true)
class WorkerCacheOwnershipTest {
    private val section = SectionPosition(0, 0, 0)
    private val block = BlockPosition(1, 2, 1)

    private fun context(session: PlaySession) = RenderContext::class.java.allocate().apply {
        this::events.forceSet(EventMaster())
        this::queue.forceSet(Queue())
        this::session.forceSet(session)
        this::system.forceSet(DummyRenderSystem(this))
        this::textures.forceSet(DummyTextureManager(this))
        this::light.forceSet(RenderLight(this))
        this::camera.forceSet(Camera(this))
        this::state.forceSet(DataObserver(RenderingStates.RUNNING))
        this::tints.forceSet(TintManager(this))
        this::transparency.forceSet(ImprovedTransparency(this))
    }

    private class TrackedRenderer(override val entity: BlockEntity) : BlockEntityRenderer {
        @Volatile
        var state = "created"
        var onUpdate: () -> Unit = {}
        val unloaded = CountDownLatch(1)

        override fun load() {
            state = "loaded"
        }

        override fun unload() {
            state = "unloaded"
            unloaded.countDown()
        }

        override fun drop() {
            state = "dropped"
        }

        override fun update(light: LightLevel) = onUpdate()
        override fun draw() = error("draw")
    }

    private class TrackedEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
        val renderer = TrackedRenderer(this)
        override fun createRenderer(context: RenderContext): BlockEntityRenderer = renderer
    }

    private fun entityState(factory: (PlaySession, BlockPosition, BlockState) -> BlockEntity): BlockState {
        val block = object : Block(libreblock("worker_cache_entity"), BlockSettings(TestVersions.TEST, null)), BlockWithEntity<BlockEntity> {
            override fun createBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) = factory(session, position, state)
        }
        return BlockState(block, emptyMap(), BlockStateFlags.of(block))
    }

    fun `a build reset while meshing never replaces the cache of the next build`() {
        val session = SessionTestUtil.createSession(worldSize = 1, light = true)
        val context = context(session)
        val renderer = ChunkRenderer(session, context)
        val meshing = CountDownLatch(1)
        val resume = CountDownLatch(1)
        lateinit var stale: TrackedEntity
        session.world[block] = entityState { session, position, state ->
            TrackedEntity(session, position, state).apply {
                this.renderer.onUpdate = { meshing.countDown(); resume.await() }
                stale = this
            }
        }
        val manager = SectionMeshManager(renderer)
        manager.queue.add(section, true, 0L)
        manager.work()
        assertTrue(meshing.await(30, TimeUnit.SECONDS))

        // A pack reload resets at the next frame extraction.
        manager.requestReset()
        manager.extract()
        val fresh = ChunkMeshCache(context, renderer.cache.references)
        val entity = TrackedEntity(session, BlockPosition(1, 2, 3), TestBlockStates.ENTITY1)
        fresh.createEntity(InSectionPosition(1, 2, 3), entity)
        renderer.cache[section] = fresh
        resume.countDown()

        // The cancelled build releases its own cache through the render queue, the last thing it does.
        val drainer = Thread { runCatching { context.queue.workBlocking() } }.apply { start() }
        assertTrue(stale.renderer.unloaded.await(30, TimeUnit.SECONDS))
        drainer.interrupt()
        drainer.join()
        assertEquals(entity.renderer.state, "created")
        assertEquals(stale.renderer.state, "unloaded")
        assertSame(renderer.cache[section], fresh)
    }

    fun `a failing section build is recorded as a batching sections crash`() {
        val session = SessionTestUtil.createSession(worldSize = 1, light = true)
        val renderer = ChunkRenderer(session, context(session))
        val error = IllegalStateException("broken mesh")
        session.world[block] = entityState { session, position, state -> TrackedEntity(session, position, state).apply { this.renderer.onUpdate = { throw error } } }
        val manager = SectionMeshManager(renderer)
        ClientCrashes.enabled = true
        try {
            manager.queue.add(section, true, 0L)
            manager.work()
            val end = System.nanoTime() + 30_000_000_000
            var thrown: Throwable? = null
            while (thrown == null && System.nanoTime() < end) {
                Thread.sleep(5)
                thrown = runCatching { ClientCrashes.check() }.exceptionOrNull()
            }
            val report = (thrown as ReportedException).report
            assertEquals(report.title, "Batching sections")
            assertSame(report.error, error)
        } finally {
            ClientCrashes.enabled = false
            ClientCrashes.clear()
        }
    }

    /** Leaving takes the camera and textures away while a worker still builds: what the build then fails on is no crash. */
    fun `a section build that fails because the world was left is not a crash`() {
        val session = SessionTestUtil.createSession(worldSize = 1, light = true)
        val renderer = ChunkRenderer(session, context(session))
        val manager = SectionMeshManager(renderer)
        val failed = CountDownLatch(1)
        session.world[block] = entityState { session, position, state ->
            TrackedEntity(session, position, state).apply { this.renderer.onUpdate = { manager.close(); failed.countDown(); throw IllegalStateException("no camera") } }
        }
        ClientCrashes.enabled = true
        try {
            manager.queue.add(section, true, 0L)
            manager.work()
            assertTrue(failed.await(30, TimeUnit.SECONDS))
            val workers = SectionMeshManager::class.java.getDeclaredField("workers").apply { isAccessible = true }.get(manager) as AtomicInteger
            while (workers.get() > 0) Thread.sleep(5)
            ClientCrashes.check()
        } finally {
            ClientCrashes.enabled = false
            ClientCrashes.clear()
        }
    }

    fun `a build of a detached world samples its own tint cache`() {
        fun session(water: Int) = SessionTestUtil.createSession(worldSize = 0, light = true).apply {
            world.initialize(1) { DummyBiomeSource(Biome(minecraft("probe"), 0.5f, 0.5f, waterColor = RGBColor(water))) }
        }
        val a = session(0xFF112233.toInt())
        val b = session(0xFF445566.toInt())
        a.world[block] = WATER
        val fluid = a.registries.fluid[WaterFluid]!!
        val previous = fluid.model
        val texture = BakedModelTestUtil.createTextureManager("block/test").static.create(minecraft("block/test")).apply {
            this::loader.forceSet(DummyTextureLoader)
            load(RenderContext::class.java.allocate())
            renderData = DummyTextureRenderData
            transparency = TextureTransparencies.OPAQUE
        }
        fluid.model = object : FluidModel {
            override val tint: TintProvider = WaterTintProvider
            override val still = texture
            override val flowing = texture
            override val overlay = texture
            override fun load(context: RenderContext) = Unit
        }
        try {
            // The renderer already draws b while a build of a still runs.
            val context = context(b)
            val chunk = a.world.chunks[0, 0]!!
            val section = chunk.sections[0]!!
            val builder = ChunkMeshesBuilder(context, section, ChunkMeshDetails.ALL)
            SolidSectionMesher(context).mesh(section, ChunkMeshCache(context), section.chunk.neighbours, section.neighbours, builder)
            builder.drop()

            val sample = BoxTintSampler(2, b.world.biomes.tints).getFluidTint(b.world.chunks[0, 0]!!, block, WaterTintProvider).rgb
            assertEquals(sample, 0xFF445566.toInt())
            assertEquals(context.tints.getFluidTint(chunk, fluid, block).rgb, 0xFF112233.toInt())
        } finally {
            fluid.model = previous
        }
    }
}
