/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.debug

import de.bixilon.kmath.vec.vec3.f.Vec3f
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import org.libreblock.data.direction.Directions
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.chunk.sections.SectionGraph
import org.libreblock.gui.rendering.chunk.sections.SectionGraph.Companion.bit
import org.libreblock.gui.rendering.chunk.sections.VisibleSectionTree

/** Line segments of the terrain occlusion graph, visible section and octree debug visualizers. */
object SectionDebugGeometry {

    const val PATH_COLOR = 0xFF00FFFF.toInt()
    const val NODE_COLOR = 0xFFFFFF00.toInt()
    const val VISIBLE_COLOR = 0xFF00FF00.toInt()
    const val OCTREE_COLOR = 0xFFFF00FF.toInt()

    class PathNode(val position: SectionPosition, val entry: Int)
    class OctreeBox(val x: Int, val y: Int, val z: Int, val length: Int)

    /** Copies the changing graph data before the worker reads it. */
    fun paths(graph: SectionGraph): List<PathNode> = buildList(graph.nodes.size) {
        graph.nodes.forEach { add(PathNode(it.position, it.entry)) }
    }

    fun boxes(tree: VisibleSectionTree): List<OctreeBox> = buildList {
        tree.forEachBox { x, y, z, length -> add(OctreeBox(x, y, z, length)) }
    }

    private fun point(at: Vec3f, emit: (Vec3f, Vec3f, Int) -> Unit) {
        emit(Vec3f(at.x - 0.5f, at.y, at.z), Vec3f(at.x + 0.5f, at.y, at.z), NODE_COLOR)
        emit(Vec3f(at.x, at.y - 0.5f, at.z), Vec3f(at.x, at.y + 0.5f, at.z), NODE_COLOR)
        emit(Vec3f(at.x, at.y, at.z - 0.5f), Vec3f(at.x, at.y, at.z + 0.5f), NODE_COLOR)
    }

    private fun boxLines(x: Float, y: Float, z: Float, length: Int, color: Int, emit: (Vec3f, Vec3f, Int) -> Unit) {
        val east = x + length
        val top = y + length
        val south = z + length
        val bottomNW = Vec3f(x, y, z)
        val bottomNE = Vec3f(east, y, z)
        val bottomSE = Vec3f(east, y, south)
        val bottomSW = Vec3f(x, y, south)
        val topNW = Vec3f(x, top, z)
        val topNE = Vec3f(east, top, z)
        val topSE = Vec3f(east, top, south)
        val topSW = Vec3f(x, top, south)
        emit(bottomNW, bottomNE, color)
        emit(bottomNE, bottomSE, color)
        emit(bottomSE, bottomSW, color)
        emit(bottomSW, bottomNW, color)
        emit(topNW, topNE, color)
        emit(topNE, topSE, color)
        emit(topSE, topSW, color)
        emit(topSW, topNW, color)
        emit(bottomNW, topNW, color)
        emit(bottomNE, topNE, color)
        emit(bottomSE, topSE, color)
        emit(bottomSW, topSW, color)
    }

    private fun center(position: SectionPosition, offset: BlockPosition) = Vec3f(
        (position.x * 16 + 8 - offset.x).toFloat(),
        (position.y * 16 + 8 - offset.y).toFloat(),
        (position.z * 16 + 8 - offset.z).toFloat(),
    )

    /** BFS entry edges and node markers, relative to [offset]. */
    fun graphLines(nodes: List<PathNode>, offset: BlockPosition, emit: (Vec3f, Vec3f, Int) -> Unit) {
        val positions = LongOpenHashSet(nodes.size)
        for (node in nodes) positions.add(node.position.raw)
        for (node in nodes) {
            val position = node.position
            val at = center(position, offset)
            point(at, emit)
            val entry = node.entry
            for (direction in Directions.VALUES) {
                if (entry and direction.bit == 0) continue
                val parent = SectionPosition(position.x - direction.x, position.y - direction.y, position.z - direction.z)
                if (parent.raw !in positions) continue
                emit(at, center(parent, offset), PATH_COLOR)
            }
        }
    }

    /** Outlines of the sections in the frustum-visible list, relative to [offset]. */
    fun visibleLines(visible: List<SectionPosition>, offset: BlockPosition, emit: (Vec3f, Vec3f, Int) -> Unit) {
        for (position in visible) {
            boxLines((position.x * 16 - offset.x).toFloat(), (position.y * 16 - offset.y).toFloat(), (position.z * 16 - offset.z).toFloat(), 16, VISIBLE_COLOR, emit)
        }
    }

    /** Outlines of the occupied octree boxes, relative to [offset]. */
    fun octreeLines(boxes: List<OctreeBox>, offset: BlockPosition, emit: (Vec3f, Vec3f, Int) -> Unit) {
        for (box in boxes) {
            boxLines((box.x - offset.x).toFloat(), (box.y - offset.y).toFloat(), (box.z - offset.z).toFloat(), box.length, OCTREE_COLOR, emit)
        }
    }
}
