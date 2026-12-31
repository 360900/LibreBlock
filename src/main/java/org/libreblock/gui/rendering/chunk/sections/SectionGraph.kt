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
import org.libreblock.data.direction.Directions
import org.libreblock.data.world.container.block.occlusion.FaceVisibility
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

/** Sections reachable from the camera through loaded columns and section face connectivity. */
class SectionGraph(
    var source: Source,
    val center: SectionPosition,
    private val camera: Vec3d,
    val distance: Int,
    val smartCulling: Boolean,
) {
    val tree = VisibleSectionTree(center, distance, source.minSection * 16, source.sections)
    val nodes = Nodes(center, distance, source.minSection, source.sections)
    var version = 0
        private set
    private val queue = ArrayDeque<Node>()
    private val waiting = HashMap<ChunkPosition, ArrayList<Node>>()

    private val maxSection = source.minSection + source.sections - 1
    private val bx = floor(camera.x).toInt()
    private val by = floor(camera.y).toInt()
    private val bz = floor(camera.z).toInt()

    operator fun contains(position: SectionPosition) = position in nodes

    val waitingColumns: Set<ChunkPosition> get() = waiting.keys

    /** Seeds the graph and expands it; [added] gets every section newly added to the visible tree. */
    fun build(added: (SectionPosition) -> Unit = {}) {
        for (seed in seeds()) {
            nodes[seed.position] = seed
            queue += seed
        }
        run(added)
    }

    fun seeds(): List<Node> {
        if (center.y in source.minSection..maxSection) return listOf(Node(center, 0, 0))
        val below = center.y < source.minSection
        val direction = if (below) Directions.UP else Directions.DOWN
        val layer = if (below) source.minSection else maxSection
        val seeds = ArrayList<Node>()
        for (dx in -distance..distance) {
            for (dz in -distance..distance) {
                if (!SectionReach.isHorizontalCandidate(dx, dz, distance)) continue
                var travel = direction.bit
                if (dx > 0) travel = travel or Directions.EAST.bit else if (dx < 0) travel = travel or Directions.WEST.bit
                if (dz > 0) travel = travel or Directions.SOUTH.bit else if (dz < 0) travel = travel or Directions.NORTH.bit
                seeds += Node(SectionPosition(center.x + dx, layer, center.z + dz), direction.bit, travel)
            }
        }
        return seeds.sortedBy { it.position.distance2(bx, by, bz) }
    }

    /** Re-queues [position] if it is in the graph. */
    fun propagate(position: SectionPosition) {
        nodes[position]?.let { queue += it }
    }

    /** Re-queues every section waiting for [column]; returns those sections. */
    fun release(column: ChunkPosition): List<SectionPosition> {
        val nodes = waiting.remove(column) ?: return emptyList()
        queue += nodes
        return nodes.map { it.position }
    }

    fun run(added: (SectionPosition) -> Unit = {}) {
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val column = node.position.chunkPosition
            if (!source.isLoaded(column)) {
                waiting.getOrPut(column) { ArrayList() } += node
                continue
            }
            if (!source.isEmpty(node.position)) {
                if (tree.add(node.position)) added(node.position)
            } else if (source.visibility(node.position).missing) {
                source.setEmptyMesh(node.position)
            }
            for (direction in Directions.VALUES) expand(node, direction)
        }
    }

    fun isCandidate(position: SectionPosition): Boolean {
        if (!SectionReach.isCandidate(position.x - center.x, position.z - center.z, position.y - center.y, distance)) return false
        return source.inGrid(position)
    }

    fun expand(node: Node, direction: Directions) {
        val vector = direction.vector
        val next = SectionPosition(node.position.x + vector.x, node.position.y + vector.y, node.position.z + vector.z)
        if (!isCandidate(next)) return
        if (smartCulling) {
            if (node.travel and direction.inverted.bit != 0) return
            if (node.entry != 0 && !canSee(node, direction)) return
            if (isDistant(node.position) && !rayPasses(node.position, direction)) return
        }
        val existing = nodes[next]
        if (existing != null) {
            val previous = existing.entry
            val entry = previous or direction.bit
            if (entry != previous) {
                existing.entry = entry
                version++
            }
            return
        }
        val created = Node(next, direction.bit, node.travel or direction.bit)
        nodes[next] = created
        version++
        queue += created
    }

    private fun canSee(node: Node, direction: Directions): Boolean {
        val visibility = source.visibility(node.position)
        if (visibility.missing) return false
        for (entry in Directions.VALUES) {
            if (node.entry and entry.bit == 0) continue
            if (visibility.canSee(entry.inverted, direction)) return true
        }
        return false
    }

    private fun isDistant(position: SectionPosition): Boolean {
        return abs(position.x - center.x) > DISTANT || abs(position.y - center.y) > DISTANT || abs(position.z - center.z) > DISTANT
    }

    fun rayPasses(position: SectionPosition, direction: Directions): Boolean {
        val axis = direction.axis.ordinal
        var x = corner(position.x * 16, center.x * 16 + 8, axis == 0).toDouble()
        var y = corner(position.y * 16, center.y * 16 + 8, axis == 1).toDouble()
        var z = corner(position.z * 16, center.z * 16 + 8, axis == 2).toDouble()
        val dx = camera.x - x
        val dy = camera.y - y
        val dz = camera.z - z
        val scale = RAY_STEP / sqrt(dx * dx + dy * dy + dz * dz)
        val minY = source.minSection * 16
        val maxY = (maxSection + 1) * 16 - 1
        while (distance2(x, y, z) > RAY_STOP) {
            x += dx * scale
            y += dy * scale
            z += dz * scale
            if (floor(y) > maxY || y < minY) return true
            val section = SectionPosition(floor(x).toInt() shr 4, floor(y).toInt() shr 4, floor(z).toInt() shr 4)
            if (!source.inGrid(section) || section !in nodes) return false
        }
        return true
    }

    private fun corner(origin: Int, center: Int, axis: Boolean): Int {
        val far = if (axis) center > origin else center < origin
        return if (far) origin + 16 else origin
    }

    private fun distance2(x: Double, y: Double, z: Double): Double {
        val dx = x - camera.x
        val dy = y - camera.y
        val dz = z - camera.z
        return dx * dx + dy * dy + dz * dz
    }

    class Node(val position: SectionPosition, @Volatile var entry: Int, val travel: Int)

    /** The nodes by position, in an array over the sections a graph of [distance] around [center] can reach, so lookups allocate nothing */
    class Nodes(private val center: SectionPosition, private val distance: Int, private val minSection: Int, sections: Int) {
        private val width = 2 * distance + 3
        private val height = sections + 2
        private val dense = arrayOfNulls<Node>(width * width * height)
        private val outside = HashMap<SectionPosition, Node>()
        var size = 0
            private set

        private fun index(position: SectionPosition): Int {
            val x = position.x - center.x + distance + 1
            val y = position.y - minSection + 1
            val z = position.z - center.z + distance + 1
            if (x !in 0 until width || y !in 0 until height || z !in 0 until width) return -1
            return (y * width + z) * width + x
        }

        operator fun get(position: SectionPosition): Node? {
            val index = index(position)
            return if (index < 0) outside[position] else dense[index]
        }

        operator fun set(position: SectionPosition, node: Node) {
            val index = index(position)
            if (index < 0) {
                if (outside.put(position, node) == null) size++
            } else {
                if (dense[index] == null) size++
                dense[index] = node
            }
        }

        operator fun contains(position: SectionPosition) = get(position) != null

        fun forEach(action: (Node) -> Unit) {
            for (node in dense) if (node != null) action(node)
            for (node in outside.values) action(node)
        }

        val keys: Set<SectionPosition> get() = HashSet<SectionPosition>(outside.keys).apply { for (node in dense) if (node != null) add(node.position) }
    }

    interface Source {
        val minSection: Int
        val sections: Int
        fun isLoaded(column: ChunkPosition): Boolean
        fun isEmpty(position: SectionPosition): Boolean
        fun inGrid(position: SectionPosition): Boolean

        /** [FaceVisibility.MISSING] without a mesh; [FaceVisibility.ALL] for the empty mesh. */
        fun visibility(position: SectionPosition): FaceVisibility
        fun setEmptyMesh(position: SectionPosition)
    }

    companion object {
        const val DISTANT = 3
        const val RAY_STEP = 28.0
        const val RAY_STOP = 3600.0

        val Directions.bit get() = 1 shl ordinal

        private fun SectionPosition.distance2(x: Int, y: Int, z: Int): Int {
            val dx = this.x * 16 + 8 - x
            val dy = this.y * 16 + 8 - y
            val dz = this.z * 16 + 8 - z
            return dx * dx + dy * dy + dz * dz
        }
    }
}
