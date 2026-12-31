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


package org.libreblock.gui.rendering.chunk.sections

import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.Log
import org.libreblock.gui.rendering.chunk.mesh.TerrainMemoryError
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.pack.TerrainPackError
import org.libreblock.gui.rendering.chunk.transients.TransientBlocks
import org.libreblock.util.MonotonicClock
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.world.chunk.manager.ChunkLoadingRecord
import org.libreblock.data.world.container.block.occlusion.FaceVisibility
import org.libreblock.data.world.container.block.occlusion.SectionOcclusionTracer
import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.light.engine.LongSet
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderConstants
import org.libreblock.gui.rendering.camera.frustum.FrustumCulling
import org.libreblock.gui.rendering.camera.frustum.FrustumResults
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.chunk.mesh.ChunkMesh
import org.libreblock.gui.rendering.chunk.mesh.cache.ChunkMeshCache
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil.blockPosition
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.floor

/** Which sections get meshed in which order (spec world/client-chunks 6): dirty tracker, reachability graph, visible list, selection and compile queue. */
class SectionMeshManager(private val renderer: ChunkRenderer) : SectionGraph.Source {
    private val world = renderer.world
    private val profile get() = renderer.context.environment.profiles.rendering

    override val minSection get() = world.dimension.minSection
    override val sections get() = world.dimension.sections

    var distance = -1
        private set
    var tracker = SectionDirtyTracker(0, 0, 0)
        private set
    private val empty: MutableSet<SectionPosition> = ConcurrentHashMap.newKeySet()
    /** By packed position: a rebuild copies both on the render thread, and a far view has many thousands of empty sections. */
    private val loadedColumns = LongSet()
    private val emptySections = LongSet()
    private var generation = -1
    private val records = ArrayList<ChunkLoadingRecord>()
    private val selection = ArrayList<SelectedSection>()
    private val snapshots = ConcurrentHashMap<SectionPosition, SectionSnapshot>()
    @Volatile private var resetRequested = false
    @Volatile private var closed = false

    /** Builds carry the monotonic ns of their scheduling, the compile start of their mesh. */
    val queue = SectionCompileQueue<Long>()
    private val running = ConcurrentHashMap<SectionPosition, SectionCompileQueue.Task<Long>>()
    private val sorted = ConcurrentLinkedQueue<() -> Unit>()
    private val workers = AtomicInteger()

    /** A section did not fit into the memory next to the others: they are built one after the other, by one worker, until the packs changed. */
    @Volatile private var alone = false

    /** A section does not fit at all: nothing is built until the packs changed. */
    @Volatile private var exhausted = false

    /** The packs the sections are built with, and which state of them. */
    private var packs: PackStackAssetsManager? = null
    @Volatile private var revision: Any? = null
    val maxWorkers = maxOf(minOf(Runtime.getRuntime().availableProcessors() - 1, DefaultThreadPool.threadCount - 1), 1)
    val freeWorkers get() = maxWorkers - workers.get()
    val activeWorkers get() = workers.get()

    var graph: SectionGraph? = null
        private set
    private var epoch = 0
    private var rebuildDue = true
    @Volatile private var rebuilding = false
    @Volatile private var rebuilt: Rebuild? = null
    private var rebuildKey: List<Any>? = null

    private var culling: FrustumCulling.BoxTest? = null
    private var listRequested = true
    private var angles: Long? = null
    var visible: List<SectionPosition> = emptyList()
        private set
    private val propagation = ConcurrentLinkedQueue<SectionPosition>()
    private val deferred = ArrayList<SectionPosition>()
    private val released = ArrayList<ChunkPosition>()
    @Volatile var changed = true

    @Volatile var camera = Vec3d.EMPTY
        private set
    @Volatile var cameraBlock = BlockPosition.EMPTY
        private set

    private data class SelectedSection(val position: SectionPosition, val playerCaused: Boolean, val snapshot: SectionSnapshot)

    fun mark(position: SectionPosition, playerCaused: Boolean) = tracker.mark(position, playerCaused)

    /** Full reset at the next extraction, keeping the loaded and empty sets. */
    fun requestReset() {
        resetRequested = true
    }

    /** Clears builds and meshes now, keeping the terrain records for when meshing resumes. */
    internal fun resetMeshes() = reset(newWorld = false)

    /** Clears every mesh and build; commits wait until it is done, so no build cancelled here publishes into the new epoch. */
    private fun reset(newWorld: Boolean) = queue.paused {
        epoch++
        alone = false
        exhausted = false
        packs = (renderer.context.environmentOrNull?.assets as? SessionAssetsManager)?.packs
        revision = packs?.revision
        tracker = SectionDirtyTracker(distance, minSection, sections)
        queue.clear()
        for (task in running.values) task.cancelled = true
        selection.clear()
        snapshots.clear()
        renderer.clearMeshes()
        empty.clear()
        graph = null
        rebuilt = null
        rebuildDue = true
        rebuildKey = null
        listRequested = true
        propagation.clear()
        deferred.clear()
        released.clear()
        changed = true
        if (newWorld) {
            loadedColumns.clear()
            emptySections.clear()
        }
    }

    /** The renderer is unloaded: no build starts and running builds drop their mesh. */
    fun close() = queue.paused {
        closed = true
        queue.clear()
        for (task in running.values) task.cancelled = true
        selection.clear()
        snapshots.clear()
    }

    /** Drops the columns that left the mesh grid; commits wait until it is done, so none of their cancelled builds publishes after it. A teleport drops all at once: each queue is searched once, not once per column. */
    private fun discard(columns: LongSet) = queue.paused {
        val dropped = { position: SectionPosition -> position.chunkPosition.raw in columns }
        renderer.discard(columns, dropped)
        columns.forEach {
            val column = ChunkPosition(it)
            for (y in minSection until minSection + sections) { // by key: a far view has many thousands of sections
                val position = SectionPosition.of(column, y)
                empty -= position
                snapshots -= position
            }
            if (it !in loadedColumns) forget(column)
        }
        queue.cancelIf(dropped)
        selection.removeIf { dropped(it.position) }
        for ((position, task) in running) if (dropped(position)) task.cancelled = true
        changed = true
    }

    /** Extracts terrain state every frame, even when scheduling meshes is suspended. */
    fun extract(selectMeshes: Boolean = true) {
        val view = renderer.context.camera.view.view
        camera = view.eyePosition
        cameraBlock = camera.blockPosition

        val record = world.chunks.takeLoadingRecord()
        val newWorld = record.generation != generation
        if (newWorld) {
            generation = record.generation
            records.clear()
        }
        val distance = world.view.viewDistance
        // a respawn clears the chunks before it sets the dimension; a frame in between still sees the old height
        val resized = tracker.minSection != minSection || tracker.sections != sections
        if (distance != this.distance || newWorld || resized || resetRequested) {
            this.distance = distance
            resetRequested = false
            reset(newWorld)
        }
        val left = LongSet()
        tracker.recenter(cameraBlock.sectionPosition.chunkPosition) { left += it.raw }
        if (!left.isEmpty()) discard(left)

        if (view.updateFrustum && !renderer.context.camera.frustum.capturing) {
            val rotation = view.rotation
            val angles = (floor(rotation.pitch / ANGLE_STEP).toLong() shl 32) or (floor(rotation.yaw / ANGLE_STEP).toLong() and 0xFFFFFFFFL)
            if (listRequested || angles != this.angles) {
                this.angles = angles
                collect(view.front)
            }
        }
        records += record
        for (position in record.sectionsNonEmpty) renderer.global.touch(position)

        graph?.let { graph -> for (column in graph.waitingColumns) if (world.chunks[column] != null) released += column }

        if (selectMeshes) select()
    }

    private fun collect(front: Vec3f) {
        listRequested = false
        val graph = graph ?: run { visible = emptyList(); changed = true; return }
        val culling = renderer.context.camera.frustum.culling(camera, front)
        this.culling = culling
        val list = ArrayList<SectionPosition>(graph.tree.count)
        graph.tree.collect(culling::test, list)
        visible = list
        changed = true
    }

    fun hasMesh(position: SectionPosition) = position in empty || renderer.loaded[position] != null

    fun neighboursReady(position: SectionPosition) = neighboursReady(world, position)

    private fun select() {
        selection.clear()
        val selected = SectionSelection.select(visible, tracker, this::hasMesh, this::neighboursReady)
        if (selected.isEmpty()) return
        val snapshots = SectionSnapshot.of(world, selected.map { it.position })
        for ((index, item) in selected.withIndex()) {
            selection += SelectedSection(item.position, item.playerCaused, snapshots[index])
        }
    }

    /** The compile step after the frame is drawn. */
    fun compile() {
        if (selection.isEmpty()) return
        val priority = ChunkUpdatePriority.of(profile.performance.chunkUpdatePriority)
        for ((position, playerCaused, snapshot) in selection) {
            val initial = !hasMesh(position)
            val scheduled = MonotonicClock.nanos
            snapshots[position] = snapshot
            // Workers poll and register under the queue lock, so no polled build slips past this.
            synchronized(queue) {
                running.remove(position)?.cancelled = true
                queue.cancel(position)
            }
            if (!priority.buildsNow(position, playerCaused, cameraBlock) || !buildNow(SectionCompileQueue.Task(position, initial, scheduled, -1))) queue.add(position, initial, scheduled)
        }
        selection.clear()
    }

    /** Render thread: builds [task] now, unless it has to wait for its turn. It counts as a worker, so that none takes itself for the only one meanwhile. */
    private fun buildNow(task: SectionCompileQueue.Task<Long>): Boolean {
        workers.incrementAndGet()
        try {
            if (alone) return false
            build(task)
        } catch (error: OutOfMemoryError) {
            exhausted(task, alone = false, error)
        } finally {
            workers.decrementAndGet()
        }
        return true
    }

    /** Queues a resort of [mesh] for a camera at [x], [y], [z] relative to its section; [uploadSorted] writes the sorted records once a worker finished them. */
    fun resort(mesh: ChunkMesh, x: Float, y: Float, z: Float): Boolean {
        val ticket = mesh.sortTicket + 1
        queue.resort(mesh.section, MonotonicClock.nanos) {
            val records = mesh.sort(x, y, z) ?: return@resort
            sorted += { if (mesh.sortTicket == ticket) mesh.upload(records) }
        } ?: return false
        mesh.sortTicket = ticket
        return true
    }

    /** Render thread: uploads every finished resort, skipping those a newer resort of the same mesh superseded. */
    fun uploadSorted() {
        while (true) (sorted.poll() ?: return)()
    }

    private fun isUrgent(task: SectionCompileQueue.Task<Long>) = !renderer.loadingQueue.waits(task.position, task.initial)

    /** Starts workers while builds are queued; each worker polls the queue as it frees. */
    fun work() {
        val loading = renderer.loadingQueue
        var urgent = if (!loading.open && loading.urgentOpen) queue.count(::isUrgent) else 0
        while (true) {
            val count = workers.get()
            if (exhausted || count >= (if (alone) 1 else maxWorkers) || queue.size == 0 || (!loading.open && urgent-- <= 0)) return
            if (!workers.compareAndSet(count, count + 1)) continue
            DefaultThreadPool += ThreadPoolRunnable(forcePool = true, priority = ThreadPool.Priorities.LOW) { poll() }
        }
    }

    private fun poll() {
        try {
            val loading = renderer.loadingQueue
            while (loading.urgentOpen && !exhausted) {
                val alone = alone
                if (alone && workers.get() > 1) break
                val open = loading.open
                val task = synchronized(queue) { queue.poll(camera) { open || isUrgent(it) }?.also { if (it.sort == null) running.put(it.position, it)?.cancelled = true } } ?: break
                try {
                    if (task.sort != null) task.sort.invoke() else build(task)
                } catch (error: OutOfMemoryError) {
                    exhausted(task, alone, error)
                } catch (error: Throwable) {
                    if (!ClientCrashes.enabled) throw error
                    ClientCrashes.record("Batching sections", error)
                    return
                } finally {
                    running.remove(task.position, task)
                }
            }
        } finally {
            workers.decrementAndGet()
        }
    }

    /** [task] ran out of memory: it runs again without others next to it. If it was alone already, the packs are dropped for a section, while a mesh keeps its order. */
    private fun exhausted(task: SectionCompileQueue.Task<Long>, alone: Boolean, error: OutOfMemoryError) {
        var failed: TerrainPackError? = null
        queue.commit(task) { // what was cancelled belongs to other packs or another world
            if (closed) return@commit
            if (!alone) {
                this.alone = true
                if (task.sort == null) queue.add(task.position, task.initial, task.payload) else queue.resort(task.position, task.payload, task.sort)
            } else if (task.sort == null) {
                if (!exhausted) failed = TerrainPackError(packs, revision)
                exhausted = true
            }
        }
        val failure = failed ?: return
        Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not build section ${task.position}: ${error.message}" }
        if (error is TerrainMemoryError) renderer.context.reloadFailed(failure) else ClientCrashes.forward(error) // something else took it all
    }

    private fun build(task: SectionCompileQueue.Task<Long>) {
        if (closed) return
        val position = task.position
        val start = task.payload
        val snapshot = snapshots[position]
        val section = snapshot?.section ?: world.chunks[position.chunkPosition]?.get(position.y)
        if (section == null || section.blocks.isEmpty) {
            if (snapshot != null) snapshots.remove(position, snapshot)
            queue.commit(task) { installEmpty(position) }
            return
        }
        // Caches move only within commits: after a reset, the stored one belongs to a newer build.
        var stored: ChunkMeshCache? = null
        if (!queue.commit(task) { stored = renderer.cache[position] }) return
        val cache = stored ?: ChunkMeshCache(renderer.context, renderer.cache.references)
        val mesh = try {
            renderer.mesher.mesh(cache, section, snapshot)
        } catch (error: Throwable) {
            if (snapshot != null) snapshots.remove(position, snapshot)
            if (!queue.commit(task) { renderer.cache[position] = cache }) cache.unload()
            if (closed) return // the world it read is gone
            throw error
        }
        if (closed) task.cancelled = true
        mesh?.visibility = SectionOcclusionTracer.calculateVisibility(section.blocks)
        mesh?.compileStart = start
        val committed = queue.commit(task) {
            if (cache.isEmpty) cache.drop() else renderer.cache[position] = cache
            if (mesh == null) {
                installEmpty(position)
            } else {
                renderer.loadingQueue -= position
                renderer.loadingQueue += mesh
            }
        }
        if (!committed) {
            mesh?.drop()
            cache.unload()
        }
        if (snapshot != null) snapshots.remove(position, snapshot)
    }

    private fun installEmpty(position: SectionPosition) {
        renderer.loadingQueue -= position
        renderer.loaded -= position
        empty += position
        propagation += position
        changed = true
        TransientBlocks.of(renderer.context).remove(position, 0L)
    }

    /** A compiled mesh replaced the previous one. */
    fun onInstalled(position: SectionPosition) {
        empty -= position
        propagation += position
        changed = true
        TransientBlocks.of(renderer.context).remove(position, compileStart(position))
    }

    /** The compile start of the section's current mesh, 0 when it is empty or not compiled (spec other/gaps-8 statement 34). */
    private fun compileStart(position: SectionPosition) = renderer.loaded[position]?.compileStart ?: 0L

    /** Graph update after the frame's uploads (6.8 step 3). */
    fun update() {
        for (record in records) {
            for (column in record.columnsAdded) loadedColumns += column.raw
            for (column in record.columnsRemoved) loadedColumns -= column.raw
            for (position in record.sectionsEmpty) emptySections += position.raw
            for (position in record.sectionsNonEmpty) if (emptySections.remove(position.raw)) {
                propagation += position
                TransientBlocks.of(renderer.context).remove(position, compileStart(position))
            }
            for (column in record.columnsRemoved) if (column.raw !in loadedColumns && SectionPosition.of(column, minSection) !in tracker) forget(column)
        }
        records.clear()

        val center = cameraBlock.sectionPosition
        val smartCulling = isSmartCulling()
        val key = listOf(floor(camera.x / REBUILD_CELL), floor(camera.y / REBUILD_CELL), floor(camera.z / REBUILD_CELL), center, profile.camera.fov, smartCulling)
        if (key != rebuildKey) {
            rebuildKey = key
            rebuildDue = true
        }
        rebuilt?.let {
            rebuilt = null
            accept(it)
        }
        if (rebuildDue && !rebuilding) rebuild(center, smartCulling)

        val pending = ArrayList<SectionPosition>()
        while (true) pending += propagation.poll() ?: break
        if (rebuilding || rebuilt != null) deferred += pending
        val graph = graph ?: return released.clear()
        for (column in released) for (position in graph.release(column)) TransientBlocks.of(renderer.context).remove(position, compileStart(position))
        released.clear()
        for (position in pending) graph.propagate(position)
        graph.run(this::onAdded)
    }

    /** Drops the empty set entries of a column neither loaded nor in the mesh grid: the graph never reads them, a column that loads again records all its sections, and kept they grew with every column the camera passed. */
    private fun forget(column: ChunkPosition) {
        for (y in minSection until minSection + sections) emptySections -= SectionPosition.of(column, y).raw
    }

    private fun onAdded(position: SectionPosition) {
        if (listRequested) return
        val culling = culling ?: return
        val x = position.x * 16
        val y = position.y * 16
        val z = position.z * 16
        if (culling.test(x, y, z, x + 16, y + 16, z + 16) != FrustumResults.OUTSIDE) listRequested = true
    }

    /** Render thread: takes a graph built off thread if it belongs to this epoch, then the empty meshes it found that are still in the grid and still without a mesh; a stale graph and its findings are dropped. */
    private fun accept(rebuild: Rebuild) {
        if (rebuild.epoch != epoch) return
        val graph = rebuild.graph
        graph.source = this
        rebuild.discovered.forEach {
            val position = SectionPosition(it)
            if (position in tracker && isEmpty(position) && visibility(position).missing) setEmptyMesh(position)
        }
        for (position in deferred) graph.propagate(position)
        deferred.clear()
        this.graph = graph
        listRequested = true
    }

    private fun rebuild(center: SectionPosition, smartCulling: Boolean) {
        rebuildDue = false
        rebuilding = true
        val epoch = epoch
        val source = Snapshot(loadedColumns.copy(), emptySections.copy())
        val camera = camera
        val distance = distance
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true, priority = ThreadPool.Priorities.HIGH) {
            try {
                val graph = SectionGraph(source, center, camera, distance, smartCulling)
                graph.build()
                if (epoch == this.epoch) rebuilt = Rebuild(graph, epoch, source.discovered)
            } finally {
                rebuilding = false
            }
        }
    }

    private fun isSmartCulling(): Boolean {
        if (!RenderConstants.CPU_OCCLUSION_CULLING || !profile.performance.smartCulling) return false
        val player = renderer.session.player
        if (player.gamemode == Gamemodes.SPECTATOR && world[cameraBlock]?.let { BlockStateFlags.FULL_OPAQUE in it.flags } == true) return false
        return true
    }

    override fun isLoaded(column: ChunkPosition) = column.raw in loadedColumns
    override fun isEmpty(position: SectionPosition) = position.raw in emptySections
    override fun inGrid(position: SectionPosition) = position in tracker
    override fun visibility(position: SectionPosition): FaceVisibility {
        if (position in empty) return FaceVisibility.ALL
        val mesh = renderer.loaded[position] ?: return FaceVisibility.MISSING
        return mesh.visibility
    }

    /** The graph found a section without blocks and without a mesh: it gets the empty mesh, which starts its fade. */
    override fun setEmptyMesh(position: SectionPosition) {
        renderer.loaded -= position
        empty += position
        changed = true
    }

    /** A graph built off the render thread for [epoch], with the empty meshes it found staged in [discovered] until [accept]. */
    private class Rebuild(val graph: SectionGraph, val epoch: Int, val discovered: LongSet)

    /** The graph build's view of the loaded and empty sets as of its start; the empty meshes it finds are staged instead of set, the build itself already sees through them. */
    private inner class Snapshot(private val loaded: LongSet, private val empty: LongSet) : SectionGraph.Source by this {
        val discovered = LongSet()

        override fun isLoaded(column: ChunkPosition) = column.raw in loaded
        override fun isEmpty(position: SectionPosition) = position.raw in empty
        override fun visibility(position: SectionPosition) = if (position.raw in discovered) FaceVisibility.ALL else this@SectionMeshManager.visibility(position)
        override fun setEmptyMesh(position: SectionPosition) {
            discovered += position.raw
        }
    }

    companion object {
        const val REBUILD_CELL = 8.0
        const val ANGLE_STEP = 2.0f

        /** A first mesh waits for the 8 horizontally adjacent columns to be stored and lit; the own column is not checked (world/client-chunks 6.5, other/gaps-11 statement 16.3). */
        fun neighboursReady(world: World, position: SectionPosition): Boolean {
            for (x in -1..1) {
                for (z in -1..1) {
                    if (x == 0 && z == 0) continue
                    val chunk = world.chunks[ChunkPosition(position.x + x, position.z + z)] ?: return false
                    if (!chunk.light.enabled) return false
                }
            }
            return true
        }
    }
}
