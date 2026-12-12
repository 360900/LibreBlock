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

package org.libreblock.data.world.chunk.light.engine

import org.libreblock.data.world.chunk.light.engine.LightQueue.Companion.ALL
import org.libreblock.data.world.chunk.light.engine.LightQueue.Companion.entry
import org.libreblock.data.world.chunk.light.engine.LightQueue.Companion.except
import java.util.concurrent.ConcurrentHashMap

/** Storage and propagation of one light kind, spec `light/engine` sections 2 to 4, 9 and 12. */
abstract class LightStorage(protected val engine: LightEngine) {
    val layers = HashMap<Long, LightLayer>()
    val pending = HashMap<Long, LightLayer>()
    private val removing = HashSet<Long>()
    private val nonEmpty = HashSet<Long>()
    private val counts = HashMap<Long, Int>()
    private var changed = false
    private val written = HashSet<Long>()
    private val marks = HashSet<Long>()
    private val checks = CheckSet()
    val darkening = LightQueue()
    val brightening = LightQueue()

    val published = ConcurrentHashMap<Long, LightLayer>()

    /** Sections marked for re-mesh at the last publish. */
    var issued: Set<Long> = emptySet()
        private set

    private var cachedKey = Long.MIN_VALUE
    private var cachedLayer: LightLayer? = null

    open fun reset() {
        layers.clear(); pending.clear(); removing.clear(); nonEmpty.clear(); counts.clear()
        changed = false
        written.clear(); marks.clear(); checks.clear()
        darkening.clear(); brightening.clear()
        published.clear()
        issued = emptySet()
        invalidate()
    }

    protected fun invalidate() {
        cachedKey = Long.MIN_VALUE
        cachedLayer = null
    }

    fun layer(key: Long): LightLayer? {
        if (key == cachedKey) return cachedLayer
        val layer = layers[key]
        cachedKey = key
        cachedLayer = layer
        return layer
    }

    fun layerAt(x: Int, y: Int, z: Int) = layer(key(x shr 4, y shr 4, z shr 4))

    fun stored(key: Long) = key in layers && key !in removing

    fun nonEmpty(key: Long) = key in nonEmpty
    fun count(key: Long) = counts[key] ?: 0

    fun handoff(key: Long, layer: LightLayer) {
        pending[key] = layer
        changed = true
    }

    fun forget(key: Long) {
        pending.remove(key)
    }

    fun queue(x: Int, y: Int, z: Int) = checks.add(CheckSet.pack(x, y, z))

    /** Section status call, 3.1 and 3.2. */
    fun setEmpty(sx: Int, sy: Int, sz: Int, empty: Boolean) {
        val key = key(sx, sy, sz)
        if (empty == (key !in nonEmpty)) return
        if (empty) nonEmpty -= key else nonEmpty += key
        evaluate(key, sx, sy, sz)
        val delta = if (empty) -1 else 1
        for (dx in -1..1) for (dy in -1..1) for (dz in -1..1) {
            if (dx == 0 && dy == 0 && dz == 0) continue
            val neighbour = key(sx + dx, sy + dy, sz + dz)
            val count = (counts[neighbour] ?: 0) + delta
            if (count == 0) counts.remove(neighbour) else counts[neighbour] = count
            evaluate(neighbour, sx + dx, sy + dy, sz + dz)
        }
    }

    private fun evaluate(key: Long, sx: Int, sy: Int, sz: Int) {
        val should = key in nonEmpty || (counts[key] ?: 0) > 0
        if (should == stored(key)) return
        if (!should) {
            removing += key
            changed = true
            return
        }
        if (removing.remove(key)) return
        layers[key] = pending[key] ?: create(sx, sy, sz)
        invalidate()
        changed = true
        written += key
        for (dx in -1..1) for (dy in -1..1) for (dz in -1..1) marks += key(sx + dx, sy + dy, sz + dz)
        onStored(sx, sy, sz)
    }

    protected abstract fun create(sx: Int, sy: Int, sz: Int): LightLayer
    protected open fun onStored(sx: Int, sy: Int, sz: Int) = Unit
    protected open fun onRemoved(sx: Int, sy: Int, sz: Int) = Unit
    protected open fun onRemovals() = Unit
    protected open fun onPublish() = Unit

    protected abstract fun check(x: Int, y: Int, z: Int)
    protected abstract fun darkened(fx: Int, fy: Int, fz: Int, tx: Int, ty: Int, tz: Int, direction: Int, level: Int)
    protected open fun brightened(fx: Int, fy: Int, fz: Int, tx: Int, ty: Int, tz: Int, direction: Int, level: Int) = Unit

    /** One run, 2.2; returns the sections to re-mesh. */
    fun run(): Set<Long> {
        runChecks()
        while (!darkening.empty) {
            val position = darkening.position
            val entry = darkening.entry
            darkening.poll()
            darken(position, entry)
        }
        while (!brightening.empty) {
            val position = brightening.position
            val entry = brightening.entry
            brightening.poll()
            brighten(position, entry)
        }
        if (changed) apply()
        return publish()
    }

    /** Evaluates every queued check, 2.2.1. */
    fun runChecks() {
        for (key in checks.toArray()) check(CheckSet.x(key), CheckSet.y(key), CheckSet.z(key))
        checks.clear()
    }

    /** Apply step, section 4. */
    private fun apply() {
        for (key in removing) {
            layers.remove(key)
            pending.remove(key)
            written += key
            onRemoved(x(key), y(key), z(key))
        }
        removing.clear()
        onRemovals()
        val iterator = pending.iterator()
        while (iterator.hasNext()) {
            val (key, layer) = iterator.next()
            val current = layers[key] ?: continue
            if (current !== layer) {
                layers[key] = layer
                written += key
            }
            iterator.remove()
        }
        invalidate()
        changed = false
    }

    private fun publish(): Set<Long> {
        for (key in written) {
            val layer = layers[key]
            if (layer == null) published.remove(key) else published[key] = layer.copy()
        }
        written.clear()
        onPublish()
        issued = if (marks.isEmpty()) emptySet() else HashSet(marks)
        marks.clear()
        return issued
    }

    fun level(x: Int, y: Int, z: Int) = layerAt(x, y, z)?.get(index(x, y, z)) ?: 0

    protected fun markWritten(key: Long) {
        written += key
    }

    /** Writes a level into a stored section and gathers re-mesh marks, 12.1. */
    fun write(x: Int, y: Int, z: Int, level: Int) {
        val key = key(x shr 4, y shr 4, z shr 4)
        val layer = layer(key) ?: return
        layer[index(x, y, z)] = level
        written += key
        for (sx in ((x - 1) shr 4)..((x + 1) shr 4)) for (sy in ((y - 1) shr 4)..((y + 1) shr 4)) for (sz in ((z - 1) shr 4)..((z + 1) shr 4)) {
            marks += key(sx, sy, sz)
        }
    }

    /** Darkening entry, 9.1. */
    fun darken(position: Long, entry: Int) {
        val x = CheckSet.x(position)
        val y = CheckSet.y(position)
        val z = CheckSet.z(position)
        val level = LightQueue.level(entry)
        val directions = LightQueue.directions(entry)
        for (direction in 0 until 6) {
            if (directions and (1 shl direction) == 0) continue
            val tx = x + DX[direction]
            val ty = y + DY[direction]
            val tz = z + DZ[direction]
            val layer = layerAt(tx, ty, tz) ?: continue
            val current = layer[index(tx, ty, tz)]
            if (current == 0) continue
            if (current < level) {
                write(tx, ty, tz, 0)
                darkened(x, y, z, tx, ty, tz, direction, current)
            } else {
                brightening.add(CheckSet.pack(tx, ty, tz), entry(current, 1 shl (direction xor 1)))
            }
        }
    }

    /** Brightening entry, 9.2. */
    fun brighten(position: Long, entry: Int) {
        val x = CheckSet.x(position)
        val y = CheckSet.y(position)
        val z = CheckSet.z(position)
        val level = LightQueue.level(entry)
        val layer = layerAt(x, y, z) ?: return
        if (LightQueue.emission(entry) && layer[index(x, y, z)] < level) write(x, y, z, level)
        if (layer[index(x, y, z)] != level) return
        val directions = LightQueue.directions(entry)
        val shapeless = LightQueue.shapeless(entry)
        var source: Any? = null
        var resolved = shapeless
        for (direction in 0 until 6) {
            if (directions and (1 shl direction) == 0) continue
            val tx = x + DX[direction]
            val ty = y + DY[direction]
            val tz = z + DZ[direction]
            val target = layerAt(tx, ty, tz) ?: continue
            val state = engine.state(tx, ty, tz)
            val next = level - LightRules.cost(state)
            if (next <= target[index(tx, ty, tz)]) continue
            if (!resolved) {
                source = engine.state(x, y, z)
                resolved = true
            }
            if (LightRules.blocked(source, state, direction)) continue
            write(tx, ty, tz, next)
            if (next > 1) brightening.add(CheckSet.pack(tx, ty, tz), entry(next, except(direction xor 1), shapeless = LightRules.shapeless(state)))
            brightened(x, y, z, tx, ty, tz, direction, next)
        }
    }

    protected fun pullIn(x: Int, y: Int, z: Int) = darkening.add(CheckSet.pack(x, y, z), entry(1, ALL))

    companion object {
        val DX = intArrayOf(0, 0, 0, 0, -1, 1)
        val DY = intArrayOf(-1, 1, 0, 0, 0, 0)
        val DZ = intArrayOf(0, 0, -1, 1, 0, 0)

        fun key(sx: Int, sy: Int, sz: Int): Long = ((sx.toLong() and 0x3FFFFF) shl 42) or ((sz.toLong() and 0x3FFFFF) shl 20) or (sy.toLong() and 0xFFFFF)
        fun x(key: Long) = (key shr 42).toInt()
        fun y(key: Long) = (key shl 44 shr 44).toInt()
        fun z(key: Long) = (key shl 22 shr 42).toInt()

        fun column(sx: Int, sz: Int): Long = (sx.toLong() shl 32) or (sz.toLong() and 0xFFFFFFFFL)

        fun index(x: Int, y: Int, z: Int) = ((y and 0x0F) shl 8) or ((z and 0x0F) shl 4) or (x and 0x0F)
    }
}
