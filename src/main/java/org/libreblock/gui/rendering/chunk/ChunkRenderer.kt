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

package org.libreblock.gui.rendering.chunk

import de.bixilon.kutil.concurrent.lock.LockUtil.acquired
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import de.bixilon.kutil.profiler.stack.StackedProfiler.Companion.invoke
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.ChunkSection
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.positions.SectionHeight
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderingStates
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.mesh.ChunkMesh
import org.libreblock.gui.rendering.chunk.mesh.cache.ChunkCacheManager
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypes
import org.libreblock.gui.rendering.chunk.mesher.ChunkMesher
import org.libreblock.gui.rendering.chunk.queue.culled.CulledQueue
import org.libreblock.gui.rendering.chunk.queue.loading.MeshLoadingQueue
import org.libreblock.gui.rendering.chunk.queue.loading.MeshUnloadingQueue
import org.libreblock.gui.rendering.chunk.queue.meshing.ChunkMeshingQueue
import org.libreblock.gui.rendering.chunk.shader.ChunkShader
import org.libreblock.gui.rendering.chunk.util.ChunkRendererChangeListener
import org.libreblock.gui.rendering.chunk.visible.ChunkVisibilityManager
import org.libreblock.gui.rendering.chunk.visible.VisibilityGraphInvalidReason
import org.libreblock.gui.rendering.events.VisibilityGraphChangeEvent
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.system.base.layer.OpaqueLayer
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.layer.TranslucentLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession

class ChunkRenderer(
    val session: PlaySession,
    override val context: RenderContext,
) : WorldRenderer, AsyncRenderer, ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    override val layers = LayerSettings()
    private val profile = context.environment.profiles.block
    private val shader = context.system.shader.create(libreblock("chunk")) { ChunkShader(it) }
    private val textShader = context.system.shader.create(libreblock("chunk")) { ChunkShader(it) }
    val world = session.world
    val visibility = ChunkVisibilityManager(this)

    val culledQueue = CulledQueue(this)
    val meshingQueue = ChunkMeshingQueue(this)
    val loadingQueue = MeshLoadingQueue(this)
    val unloadingQueue = MeshUnloadingQueue(this)

    val mesher = ChunkMesher(this)
    val loaded = LoadedMeshes(this)
    val cache = ChunkCacheManager(this)


    var limitChunkTransferTime = true

    private fun registerMeshLayer(layer: RenderLayer, shader: ChunkShader, type: ChunkMeshTypes) {
        layers.register(layer, shader, {
            val meshes = visibility.meshes
            meshes.lock.locked { meshes.meshes[type.ordinal].forEach(ChunkMesh::draw) }
        }) { visibility.meshes.meshes[type.ordinal].isEmpty() }
    }

    override fun registerLayers() {
        registerMeshLayer(OpaqueLayer, shader, ChunkMeshTypes.OPAQUE)
        registerMeshLayer(TranslucentLayer, shader, ChunkMeshTypes.TRANSLUCENT)
        registerMeshLayer(TextLayer, textShader, ChunkMeshTypes.TEXT)
        layers.register(BlockEntitiesLayer, shader, this::drawBlockEntities) { visibility.meshes.entities.isEmpty() }
    }

    override fun postInit(latch: AbstractLatch) {
        shader.load()
        textShader.native.defines["DISABLE_MIPMAPS"] = ""
        textShader.load()


        context.events.listen<VisibilityGraphChangeEvent> { visibility.invalidate(VisibilityGraphInvalidReason.VISIBILITY_GRAPH) }

        ChunkRendererChangeListener.register(this)

        var paused = false
        context::state.observe(this) {
            if (it == RenderingStates.PAUSED) {
                unload(world)
                paused = true
            } else if (paused) {
                invalidate(world)
                paused = false
            }
        }
        context.camera.offset::offset.observe(this) { unload(world); invalidate(world) }

        context.input.bindings.register(libreblock("clear_chunk_cache"), KeyBinding(
            KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3),
            KeyActions.PRESS to setOf(KeyCodes.KEY_A),
        )) {
            if (context.debugShortcuts?.crashSuppressing() == true) return@register
            unload(world); invalidate(world)
            session.util.sendDebugMessage("Chunk cache invalidated!")
        }

        profile.rendering::antiMoirePattern.observe(this) { invalidate(world) }

        val profile = context.environment.profiles.rendering
        profile.light::ambientOcclusion.observe(this) { invalidate(world) }
        profile.performance::limitChunkTransferTime.observe(this) { this.limitChunkTransferTime = it }
    }

    fun unload(world: World) {
        culledQueue.clear()
        meshingQueue.clear()
        loadingQueue.clear()
        loaded.clear()
        cache.clear()
        meshingQueue.tasks.interrupt(false)

        context.queue += { unloadingQueue.work() }
        visibility.invalidate(VisibilityGraphInvalidReason.MESH_UPDATE)
    }

    fun unload(chunk: Chunk) {
        culledQueue -= chunk
        meshingQueue -= chunk.position
        meshingQueue.tasks.interrupt(chunk.position)

        loadingQueue -= chunk.position

        loaded -= chunk.position
    }

    fun unload(section: ChunkSection) {
        val position = SectionPosition.of(section.chunk.position, section.height)
        culledQueue -= section
        meshingQueue -= position
        meshingQueue.tasks.interrupt(position)

        loadingQueue -= position

        loaded -= position

        // TODO: potential race condition (what if section is between two stages?)
    }

    fun invalidate(world: World) = world.lock.acquired {
        for (chunk in world.chunks.chunks.unsafe.values) {
            if (world.chunks[chunk.position] !== chunk) {
                unload(chunk)
                continue
            }
            invalidate(chunk)
        }
    }

    fun invalidate(chunk: Chunk) {
        if (!chunk.neighbours.complete) {
            unload(chunk)
            return
        }
        if (chunk.position in visibility) {
            chunk.sections.forEach { invalidate(it) }
            // no need to unload any other sections, sections can only be created but never deleted
            return
        }
        unload(chunk) // TODO: don't remove from culled queue
        culledQueue += chunk
    }

    fun invalidate(section: ChunkSection) {
        val position = SectionPosition.of(section)
        if (context.state == RenderingStates.PAUSED || context.state == RenderingStates.STOPPED || context.state == RenderingStates.QUITTING) return
        if (section.blocks.isEmpty) return unload(section)
        if (!section.chunk.neighbours.complete) {
            // keep the section pending until the missing neighbours arrive
            meshingQueue.tasks.interrupt(position)
            meshingQueue -= position
            loadingQueue -= position
            culledQueue += section
            return
        }

        meshingQueue.tasks.interrupt(position)

        if (section in visibility) {
            meshingQueue += section
        } else {
            unload(section) // TODO: don't remove from culled queue
            culledQueue += section
        }
    }

    fun requeue(section: ChunkSection) {
        if (section.blocks.isEmpty) return unload(section)
        if (!section.chunk.neighbours.complete) {
            culledQueue += section
            return
        }
        invalidate(section)
    }

    fun invalidate(chunk: Chunk?, height: SectionHeight) {
        val section = chunk?.get(height) ?: return
        invalidate(section)
    }

    /** Remeshes the sections of block entities marked by [World.invalidate], so a created or changed entity gets drawn. */
    fun invalidateMarked() {
        val marked = world.invalidated
        if (marked.isEmpty()) return
        val positions = synchronized(marked) { marked.toList().also { marked.clear() } }
        for (position in positions) invalidate(world.chunks[position.chunkPosition], position.sectionHeight)
    }

    override fun prepareDrawAsync() {
        invalidateMarked()
        visibility.update()
        meshingQueue.work()
    }

    override fun postPrepareDraw() {
        context.profiler("unloading") { unloadingQueue.work() }
        context.profiler("loading") { loadingQueue.work() }
    }


    override fun postDraw() {
        val meshes = visibility.meshes
        meshes.lock.locked { meshes.meshes[ChunkMeshTypes.OPAQUE.ordinal].firstOrNull() }?.updateOcclusion() // don't lock all meshes, updateOcclusion is a blocking operation

        meshes.lock.locked {
            for (type in ChunkMeshTypes) {
                meshes.meshes[type.ordinal].removeIf { it.updateOcclusion(); it.occlusion == ChunkMesh.OcclusionStates.INVISIBLE }
            }
        }
    }

    private fun drawBlockEntities() {
        val session = context.requireSession()
        val camera = session.camera.entity.renderInfo.position
        val distance = session.world.view.viewDistance
        visibility.meshes.apply {
            lock.locked {
                entities.forEach { renderer ->
                    if (org.libreblock.data.entities.block.BlockEntityRenderGate.passes(renderer.entity, camera, distance)) renderer.draw()
                }
            }
        }
    }

    override fun unload() {
        culledQueue.clear()
        meshingQueue.clear()
        meshingQueue.tasks.interrupt(false)
        loadingQueue.clear()
    }

    private object TextLayer : RenderLayer {
        override val settings = RenderSettings(blending = true, depth = DepthFunctions.LESS_OR_EQUAL, polygonOffset = true, polygonOffsetFactor = -2.5f, polygonOffsetUnit = -2.5f)
        override val priority: Int get() = 1500
    }

    private object BlockEntitiesLayer : RenderLayer {
        override val settings = RenderSettings(depth = DepthFunctions.LESS_OR_EQUAL) // TODO: blending?
        override val priority: Int get() = 500
    }

    companion object : RendererBuilder<ChunkRenderer> {

        override fun build(context: RenderContext) = ChunkRenderer(context.requireSession(), context)
    }
}
