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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.world.chunk.light.engine.LongMap
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition

/** Pending section builds and translucency resorts, polled by each worker as it frees: nearest rebuilds first, but at most [QUOTA] in a row ahead of a nearer initial build. */
class SectionCompileQueue<T> {
    private val tasks = ArrayList<Task<T>>()
    /** The live tasks of a section: a far view queues thousands at once, so none of them may search [tasks]. */
    private val builds = LongMap<Task<T>>()
    private val sorts = LongMap<Task<T>>()
    private val commits = Any()
    private var order = 0L
    var quota = QUOTA
        private set

    val size: Int @Synchronized get() = tasks.size

    @Synchronized
    fun hasColumn(position: ChunkPosition) = tasks.any { !it.cancelled && it.position.chunkPosition == position }

    /** Queues a build, cancelling the pending build of the same section. */
    @Synchronized
    fun add(position: SectionPosition, initial: Boolean, payload: T): Task<T> {
        cancel(position)
        return Task(position, initial, payload, order++).also { tasks += it; builds[position.raw] = it }
    }

    /** Queues a translucency resort, taken like a rebuild, unless the section already has one pending. */
    @Synchronized
    fun resort(position: SectionPosition, payload: T, sort: () -> Unit): Task<T>? {
        if (sorts[position.raw]?.cancelled == false) return null
        return Task(position, false, payload, order++, sort).also { tasks += it; sorts[position.raw] = it }
    }

    @Synchronized
    fun cancel(position: SectionPosition) {
        builds.remove(position.raw)?.cancelled = true
        sorts.remove(position.raw)?.cancelled = true
    }

    @Synchronized
    fun cancelIf(predicate: (SectionPosition) -> Boolean) {
        for (task in tasks) if (predicate(task.position)) cancel(task.position)
    }

    @Synchronized
    fun clear() {
        tasks.clear()
        builds.clear()
        sorts.clear()
    }

    @Synchronized
    fun count(predicate: (Task<T>) -> Boolean) = tasks.count { !it.cancelled && predicate(it) }

    /** Takes the next task, of those [accepted] */
    @Synchronized
    fun poll(camera: Vec3d, accepted: (Task<T>) -> Boolean = { true }): Task<T>? {
        tasks.removeIf { it.cancelled }
        var initial: Task<T>? = null
        var initialDistance = 0.0
        var rebuild: Task<T>? = null
        var rebuildDistance = 0.0
        for (task in tasks) {
            if (!accepted(task)) continue
            val distance = task.distance2(camera)
            if (task.initial) {
                if (initial == null || distance < initialDistance) { initial = task; initialDistance = distance }
            } else if (rebuild == null || distance < rebuildDistance) {
                rebuild = task; rebuildDistance = distance
            }
        }
        val taken = if (rebuild != null && (initial == null || (quota > 0 && rebuildDistance < initialDistance))) {
            quota--
            rebuild
        } else {
            quota = QUOTA
            initial
        }
        taken?.let {
            tasks -= it
            (if (it.sort == null) builds else sorts).remove(it.position.raw)
        }
        return taken
    }

    /** Runs [block] with commits held off: a commit in progress finishes first, and one waiting sees the cancellations [block] makes. */
    fun <R> paused(block: () -> R): R = synchronized(commits) { block() }

    /** Runs [commit] unless [task] was cancelled. Commits are serialized, so a build cancelled before its replacement was created never commits after it. */
    fun commit(task: Task<T>, commit: () -> Unit): Boolean = synchronized(commits) {
        if (task.cancelled) return false
        commit()
        return true
    }

    class Task<T>(val position: SectionPosition, val initial: Boolean, val payload: T, val order: Long, val sort: (() -> Unit)? = null) {
        @Volatile
        var cancelled = false

        fun distance2(camera: Vec3d): Double {
            val dx = position.x * 16 + 0.5 - camera.x
            val dy = position.y * 16 + 0.5 - camera.y
            val dz = position.z * 16 + 0.5 - camera.z
            return dx * dx + dy * dy + dz * dz
        }
    }

    companion object {
        const val QUOTA = 2
    }
}
