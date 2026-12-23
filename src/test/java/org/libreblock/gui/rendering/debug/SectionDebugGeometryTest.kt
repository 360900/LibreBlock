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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.world.container.block.occlusion.FaceVisibility
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.chunk.sections.SectionGraph
import org.libreblock.gui.rendering.chunk.sections.VisibleSectionTree
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class SectionDebugGeometryTest {
    private data class Segment(val from: Vec3f, val to: Vec3f, val color: Int)

    private fun graph(): SectionGraph {
        val source = object : SectionGraph.Source {
            override val minSection = 0
            override val sections = 1
            override fun isLoaded(column: ChunkPosition) = true
            override fun isEmpty(position: SectionPosition) = false
            override fun inGrid(position: SectionPosition) = position.y == 0 && abs(position.x) <= 1 && abs(position.z) <= 1
            override fun visibility(position: SectionPosition) = FaceVisibility.ALL
            override fun setEmptyMesh(position: SectionPosition) = Unit
        }
        return SectionGraph(source, SectionPosition(0, 0, 0), Vec3d(8.0, 8.0, 8.0), 1, false).apply { build() }
    }

    @Test
    fun `paths draw a marker per node and edges to the entry parents in the graph`() {
        val graph = graph()
        val nodes = SectionDebugGeometry.paths(graph)
        val segments = buildList {
            SectionDebugGeometry.graphLines(nodes, BlockPosition.EMPTY) { from, to, color -> add(Segment(from, to, color)) }
        }
        assertEquals(graph.nodes.keys.size, graph.nodes.size)
        var edges = 0
        for (position in graph.nodes.keys) {
            val node = graph.nodes[position] ?: continue
            for (direction in Directions.VALUES) {
                if (node.entry and (1 shl direction.ordinal) == 0) continue
                val parent = SectionPosition(position.x - direction.x, position.y - direction.y, position.z - direction.z)
                if (parent in graph.nodes) edges++
            }
        }
        assertEquals(graph.nodes.keys.size * 3 + edges, segments.size)
        assertTrue(edges > 0)
        assertEquals(graph.nodes.size * 3, segments.count { it.color == SectionDebugGeometry.NODE_COLOR })
        assertEquals(edges, segments.count { it.color == SectionDebugGeometry.PATH_COLOR })

        graph.nodes.forEach { it.entry = 0 }
        assertEquals(segments, buildList {
            SectionDebugGeometry.graphLines(nodes, BlockPosition.EMPTY) { from, to, color -> add(Segment(from, to, color)) }
        })
    }

    @Test
    fun `visibility draws one outline box per visible section`() {
        val offset = BlockPosition(16, 0, -16)
        val lines = buildList {
            SectionDebugGeometry.visibleLines(listOf(SectionPosition(0, 0, 0), SectionPosition(1, 0, -1)), offset) { from, to, color ->
                add(Segment(from, to, color))
            }
        }
        assertEquals(24, lines.size)
        assertTrue(lines.all { it.color == SectionDebugGeometry.VISIBLE_COLOR })
        val bounds = lines.flatMap { listOf(it.from, it.to) }
        assertEquals(-16.0f, bounds.minOf { it.x })
        assertEquals(16.0f, bounds.maxOf { it.x })
        assertEquals(0.0f, bounds.minOf { it.z })
        assertEquals(32.0f, bounds.maxOf { it.z })
    }

    @Test
    fun `octree draws a box for every occupied octree node`() {
        val tree = VisibleSectionTree(SectionPosition(0, 0, 0), 1, 0, 1)
        var boxes = 0
        tree.forEachBox { _, _, _, _ -> boxes++ }
        assertEquals(0, boxes)
        assertTrue(tree.add(SectionPosition(0, 0, 0)))
        tree.forEachBox { _, _, _, _ -> boxes++ }
        assertEquals(2, boxes)
        val snapshot = SectionDebugGeometry.boxes(tree)
        assertTrue(tree.add(SectionPosition(1, 0, 1)))
        assertEquals(3, SectionDebugGeometry.boxes(tree).size)
        val lines = buildList {
            SectionDebugGeometry.octreeLines(snapshot, BlockPosition.EMPTY) { from, to, color -> add(Segment(from, to, color)) }
        }
        assertEquals(boxes * 12, lines.size)
        assertTrue(lines.all { it.color == SectionDebugGeometry.OCTREE_COLOR })
    }
}
