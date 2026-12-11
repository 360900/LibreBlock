/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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

import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import de.bixilon.kutil.time.TimeUtil.sleep
import org.libreblock.assets.minecraft.MinecraftPackFormat.packFormat
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.camera.SessionCamera
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.accounts.types.test.TestAccount
import org.libreblock.data.registries.blocks.state.TestBlockStates
import org.libreblock.data.registries.effects.attributes.EntityAttributes
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.ChunkSection
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.chunk.update.WorldUpdateEvent
import org.libreblock.data.world.chunk.update.block.SingleBlockUpdate
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.RenderingStates
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.camera.occlusion.OcclusionGraph
import org.libreblock.gui.rendering.camera.occlusion.SectionPositionSet
import org.libreblock.gui.rendering.camera.occlusion.WorldOcclusionManager
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshes
import org.libreblock.gui.rendering.chunk.queue.culled.CulledQueue
import org.libreblock.gui.rendering.chunk.queue.loading.MeshLoadingQueue
import org.libreblock.gui.rendering.chunk.queue.loading.MeshUnloadingQueue
import org.libreblock.gui.rendering.chunk.queue.meshing.ChunkMeshingQueue
import org.libreblock.gui.rendering.chunk.queue.meshing.MeshQueueItem
import org.libreblock.gui.rendering.chunk.util.ChunkRendererChangeListener
import org.libreblock.gui.rendering.light.RenderLight
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.modding.event.master.EventMaster
import org.libreblock.physics.entities.living.player.PlayerPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.test.IT
import org.libreblock.test.ITUtil.allocate
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.milliseconds

@Test(groups = ["chunk_renderer"])
class ChunkRendererTest {
    private val VIEW_DISTANCE = CulledQueue::class.java.getFieldOrNull("viewDistance")!!.field
    private val CULLED = CulledQueue::class.java.getFieldOrNull("culled")!!.field
    private val MESHING_QUEUE = ChunkMeshingQueue::class.java.getFieldOrNull("queue")!!.field
    private val LOADING_QUEUE = MeshLoadingQueue::class.java.getFieldOrNull("meshes")!!.field
    private val LOADED = LoadedMeshes::class.java.getFieldOrNull("meshes")!!.field
    private val UNLOADING_QUEUE = MeshUnloadingQueue::class.java.getFieldOrNull("meshes")!!.field


    private val OCCLUSION = WorldOcclusionManager::class.java.getFieldOrNull("graph")!!.field

    private fun ChunkRenderer.create(position: ChunkPosition, visible: Boolean, neighbours: Boolean): Chunk {
        val chunk = world.chunks.update(position, ChunkData(), true)

        if (neighbours) {
            for (x in position.x - 1..position.x + 1) {
                for (z in position.x - 1..position.x + 1) {
                    if (x == position.x && z == position.z) continue
                    world.chunks.update(ChunkPosition(x, z), ChunkData(), false)
                }
            }
        }
        if (!visible) {
            OCCLUSION[context.camera.occlusion] = SectionPositionSet(ChunkPosition(0, 0), 5, 0, 10)
        }

        return chunk
    }

    private fun ChunkRenderer.isOutOfViewDistance(chunk: Chunk): Boolean {
        return chunk in VIEW_DISTANCE.get<HashSet<Chunk>>(culledQueue)
    }

    private fun ChunkRenderer.isCulled(section: ChunkSection): Boolean {
        val map = CULLED.get<HashMap<ChunkPosition, HashSet<ChunkSection>>>(culledQueue)

        return map[section.chunk.position]?.contains(section) ?: false
    }

    private fun ChunkRenderer.isMeshing(section: ChunkSection): Boolean {
        val items = MESHING_QUEUE.get<List<MeshQueueItem>>(meshingQueue)

        return items.find { it.section == section } != null
    }

    private fun ChunkRenderer.isLoading(section: ChunkSection): Boolean {
        val queue = LOADING_QUEUE.get<ArrayDeque<ChunkMeshes>>(loadingQueue)

        return queue.find { it.section == section } != null
    }

    private fun ChunkRenderer.isLoaded(section: ChunkSection): Boolean {
        val map = LOADED.get<MutableMap<ChunkPosition, Int2ObjectOpenHashMap<ChunkMeshes>>>(loaded)

        return map[section.chunk.position]?.get(section.height) != null
    }

    private fun ChunkRenderer.isUnloading(section: ChunkSection): Boolean {
        val meshes = UNLOADING_QUEUE.get<ArrayDeque<ChunkMeshes>>(unloadingQueue)

        return meshes.find { it.section == section } != null
    }

    private fun create(): ChunkRenderer {
        val player = LocalPlayerEntity::class.java.allocate()

        val session = PlaySession::class.java.allocate()
        session::player.forceSet(player)
        session::profiles.forceSet(createProfiles())
        session::assets.forceSet(SessionAssetsManager(AssetsManagerProperties(PackProperties(IT.VERSION.packFormat))))
        session::account.forceSet(TestAccount)
        session::events.forceSet(EventMaster())
        session::world.forceSet(World((session)).apply { view.viewDistance = 10 })
        session::state.forceSet(DataObserver(PlaySessionStates.PLAYING))
        session::registries.forceSet(Registries(version = IT.VERSION).apply { parent = IT.REGISTRIES })

        player::session.forceSet(session)
        player::attributes.forceSet(EntityAttributes())
        player::class.java.getFieldOrNull("physics")!!.field[player] = PlayerPhysics(player)


        session::camera.forceSet(SessionCamera(session))
        session.camera::entity.forceSet(DataObserver(player))

        val context = RenderContext::class.java.allocate()
        context::events.forceSet(EventMaster())
        context::session.forceSet(session)
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))
        context::light.forceSet(RenderLight(context))
        context::camera.forceSet(Camera(context))
        context::state.forceSet(DataObserver(RenderingStates.RUNNING))
        context::tints.forceSet(TintManager(context))


        return ChunkRenderer(session, context)
    }

    fun `directly add to out of view distance`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(100, 100), true, true)

        renderer.invalidate(chunk)
        assert(renderer.isOutOfViewDistance(chunk))
    }
    // TODO: work on out of view distance

    fun `directly add to culled queue if invisible`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(2, 2), false, true)
        val section = chunk.sections.create(1)!!.apply { this.blocks[1, 2, 3] = TestBlockStates.MODEL1 }

        renderer.invalidate(section)

        assert(renderer.isCulled(section))
        assert(!renderer.isMeshing(section))
    }
    // TODO: work on culled queue

    fun `directly add to meshing queue if visible`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(2, 2), true, true)
        val section = chunk.sections.create(1)!!.apply { this.blocks[1, 2, 3] = TestBlockStates.MODEL1 }

        renderer.invalidate(section)

        assert(!renderer.isCulled(section))
        assert(renderer.isMeshing(section))
    }

    fun `marked block entity remeshes its section`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(2, 2), true, true)
        val section = chunk.sections.create(1)!!.apply { this.blocks[1, 2, 3] = TestBlockStates.MODEL1 }

        renderer.world.invalidate(BlockPosition(2 * 16 + 1, 16 + 2, 2 * 16 + 3))
        renderer.invalidateMarked()

        assert(renderer.isMeshing(section))
        assert(renderer.world.invalidated.isEmpty())
    }

    fun `meshing queue mesh it`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(2, 2), true, true)
        val section = chunk.sections.create(1)!!.apply { this.blocks[1, 2, 3] = TestBlockStates.MODEL1 }

        renderer.invalidate(section)

        renderer.meshingQueue.work()
        assert(!renderer.isMeshing(section))
        for (i in 0 until 100) {
            sleep(10.milliseconds)
            if (renderer.isLoading(section)) break
        }
        assert(renderer.isLoading(section))
    }

    fun `section invalidated before last neighbour arrives meshes once it arrives`() {
        val renderer = create()
        val position = ChunkPosition(2, 2)
        val chunk = renderer.world.chunks.update(position, ChunkData(), false)
        val last = ChunkPosition(3, 3)
        for (x in position.x - 1..position.x + 1) {
            for (z in position.z - 1..position.z + 1) {
                if (x == position.x && z == position.z) continue
                if (x == last.x && z == last.z) continue
                renderer.world.chunks.update(ChunkPosition(x, z), ChunkData(), false)
            }
        }
        val section = chunk.sections.create(1)!!.apply { this.blocks[1, 2, 3] = TestBlockStates.MODEL1 }

        renderer.invalidate(section)

        assert(!chunk.neighbours.complete)
        assert(renderer.isCulled(section))
        assert(!renderer.isMeshing(section))
        assert(!renderer.isLoading(section))
        assert(!renderer.isLoaded(section))

        renderer.world.chunks.update(last, ChunkData(), false)

        assert(chunk.neighbours.complete)
        renderer.culledQueue.enqueue()
        assert(renderer.isMeshing(section))

        renderer.meshingQueue.work()
        for (i in 0 until 100) {
            sleep(10.milliseconds)
            if (renderer.isLoading(section)) break
        }
        assert(renderer.isLoading(section))
    }

    fun `chunks loaded before the renderer attaches are queued`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(2, 2), true, true)
        val section = chunk.sections.create(1)!!.apply { this.blocks[1, 2, 3] = TestBlockStates.MODEL1 }

        ChunkRendererChangeListener.register(renderer)

        assert(renderer.isMeshing(section))
    }

    fun `placing or removing a block entity without a block model remeshes its section`() {
        val renderer = create()
        ChunkRendererChangeListener.register(renderer)
        val chunk = renderer.create(ChunkPosition(2, 2), true, true)
        val section = chunk.sections.create(1)!!.apply { this.blocks[5, 5, 5] = TestBlockStates.MODEL1 }
        val chest = IT.REGISTRIES.block["minecraft:chest"]!!.states.default
        val position = BlockPosition(2 * 16 + 1, 16 + 2, 2 * 16 + 3)

        for ((previous, state) in listOf(null to chest, chest to null)) {
            renderer.meshingQueue.clear()
            section.blocks[1, 2, 3] = state
            renderer.context.events.fire(WorldUpdateEvent(renderer.session, SingleBlockUpdate(chunk, position, previous, state)))
            assert(renderer.isMeshing(section)) { "$previous -> $state" }
        }
    }

    fun `loading queue load it`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(2, 2), true, true)
        val section = chunk.sections.create(1)!!.apply { this.blocks[1, 2, 3] = TestBlockStates.MODEL1 }

        renderer.invalidate(section)

        renderer.meshingQueue.work()
        for (i in 0 until 100) {
            sleep(10.milliseconds)
            if (renderer.isLoading(section)) break
        }
        renderer.loadingQueue.work()
        assert(!renderer.isLoading(section))
        assert(renderer.isLoaded(section))
    }

    // TODO: all the short paths, interrupting, visible meshes, level of detail
    // TODO: is unloading
    // TODO: remove if empty
}
