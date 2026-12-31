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
import org.libreblock.gui.rendering.chunk.sections.SectionGraph.Companion.bit
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["client-chunks"])
class ClientChunksGraphTest {

    private class Source(val distance: Int, val center: SectionPosition) : SectionGraph.Source {
        override val minSection = -4
        override val sections = 24
        val unloaded = HashSet<ChunkPosition>()
        val solid = HashSet<SectionPosition>()
        val meshes = HashMap<SectionPosition, FaceVisibility>()

        override fun isLoaded(column: ChunkPosition) = column !in unloaded
        override fun isEmpty(position: SectionPosition) = position !in solid
        override fun inGrid(position: SectionPosition): Boolean {
            if (position.y !in minSection until minSection + sections) return false
            return position.x - center.x in -distance..distance && position.z - center.z in -distance..distance
        }

        override fun visibility(position: SectionPosition) = meshes[position] ?: FaceVisibility.MISSING
        override fun setEmptyMesh(position: SectionPosition) {
            meshes[position] = FaceVisibility.ALL
        }
    }

    private val center = SectionPosition(0, 4, 0)
    private val camera = Vec3d(8.0, 72.0, 8.0)

    private fun bits(vararg directions: Directions) = directions.fold(0) { acc, it -> acc or it.bit }

    fun `first expansion from the camera section reaches all six neighbours`() {
        val source = Source(2, center)
        val graph = SectionGraph(source, center, camera, 2, true)
        val seed = graph.seeds().single()
        assertEquals(seed.position, center)
        assertEquals(seed.entry, 0)
        graph.nodes[center] = seed
        source.setEmptyMesh(center)
        for (direction in Directions.VALUES) graph.expand(seed, direction)

        assertEquals(graph.nodes.keys, Directions.VALUES.map { SectionPosition(it.vector.x, 4 + it.vector.y, it.vector.z) }.toSet() + center)
        val east = graph.nodes[SectionPosition(1, 4, 0)]!!
        assertEquals(east.travel, bits(Directions.EAST))
        assertEquals(east.entry, bits(Directions.EAST))
    }

    fun `travel set blocks going back and accumulates directions`() {
        val source = Source(2, center)
        val graph = SectionGraph(source, center, camera, 2, true)
        val node = SectionGraph.Node(SectionPosition(1, 4, 0), bits(Directions.EAST), bits(Directions.EAST))
        graph.nodes[node.position] = node
        source.setEmptyMesh(node.position)

        graph.expand(node, Directions.WEST)
        assertFalse(center in graph)

        graph.expand(node, Directions.UP)
        val up = graph.nodes[SectionPosition(1, 5, 0)]!!
        assertEquals(up.travel, bits(Directions.EAST, Directions.UP))
        assertEquals(up.entry, bits(Directions.UP))
    }

    fun `existing node gains an entry direction and is not queued again`() {
        val source = Source(2, center)
        val graph = SectionGraph(source, center, camera, 2, true)
        val node = SectionGraph.Node(SectionPosition(1, 4, 0), bits(Directions.EAST), bits(Directions.EAST))
        val existing = SectionGraph.Node(SectionPosition(1, 5, 0), bits(Directions.EAST), bits(Directions.EAST))
        graph.nodes[node.position] = node
        graph.nodes[existing.position] = existing
        source.setEmptyMesh(node.position)

        graph.expand(node, Directions.UP)
        assertEquals(graph.nodes[existing.position], existing)
        assertEquals(existing.entry, bits(Directions.EAST, Directions.UP))
        graph.run()
        assertNull(source.meshes[existing.position])
    }

    fun `section without a mesh passes nothing`() {
        val source = Source(2, center)
        val graph = SectionGraph(source, center, camera, 2, true)
        val node = SectionGraph.Node(SectionPosition(1, 4, 0), bits(Directions.EAST), bits(Directions.EAST))
        graph.nodes[node.position] = node
        for (direction in Directions.VALUES) graph.expand(node, direction)
        assertEquals(graph.nodes.keys, setOf(node.position))
    }

    fun `mesh connectivity decides which faces pass`() {
        val source = Source(2, center)
        val graph = SectionGraph(source, center, camera, 2, true)
        val node = SectionGraph.Node(SectionPosition(1, 4, 0), bits(Directions.EAST), bits(Directions.EAST))
        graph.nodes[node.position] = node
        source.meshes[node.position] = FaceVisibility(1L shl (Directions.WEST.ordinal * 6 + Directions.UP.ordinal))
        for (direction in Directions.VALUES) graph.expand(node, direction)
        assertEquals(graph.nodes.keys, setOf(node.position, SectionPosition(1, 5, 0)))
    }

    fun `no ray test within three sections`() {
        val source = Source(10, center)
        val graph = SectionGraph(source, center, camera, 10, true)
        val node = SectionGraph.Node(SectionPosition(3, 4, 0), bits(Directions.EAST), bits(Directions.EAST))
        graph.nodes[node.position] = node
        source.setEmptyMesh(node.position)
        graph.expand(node, Directions.EAST)
        assertTrue(SectionPosition(4, 4, 0) in graph)
    }

    fun `distant section needs its ray back to the camera in the graph`() {
        val source = Source(10, center)
        val graph = SectionGraph(source, center, camera, 10, true)
        val node = SectionGraph.Node(SectionPosition(6, 4, 0), bits(Directions.EAST), bits(Directions.EAST))
        graph.nodes[node.position] = node
        source.setEmptyMesh(node.position)
        graph.expand(node, Directions.EAST)
        assertFalse(SectionPosition(7, 4, 0) in graph)

        for (x in 0..5) graph.nodes[SectionPosition(x, 4, 0)] = SectionGraph.Node(SectionPosition(x, 4, 0), 0, 0)
        graph.expand(node, Directions.EAST)
        assertTrue(SectionPosition(7, 4, 0) in graph)
    }

    fun `smart culling off ignores travel and meshes`() {
        val source = Source(2, center)
        val graph = SectionGraph(source, center, camera, 2, false)
        val node = SectionGraph.Node(SectionPosition(1, 4, 0), bits(Directions.EAST), bits(Directions.EAST))
        graph.nodes[node.position] = node
        graph.expand(node, Directions.WEST)
        assertTrue(center in graph)
    }

    fun `full build reaches every candidate in an open world and waits for unloaded columns`() {
        val source = Source(2, center)
        source.unloaded += ChunkPosition(1, 0)
        source.solid += SectionPosition(0, 3, 0)
        val graph = SectionGraph(source, center, camera, 2, true)
        val added = ArrayList<SectionPosition>()
        graph.build { added += it }

        assertEquals(added, listOf(SectionPosition(0, 3, 0)))
        assertEquals(graph.waitingColumns, setOf(ChunkPosition(1, 0)))
        assertNull(source.meshes[SectionPosition(1, 4, 0)])
        assertTrue(SectionPosition(1, 4, 0) in graph)
        for (y in -4..19) assertTrue(SectionPosition(-2, y, -1) in graph == (y - 4 in -2..2))

        source.unloaded.clear()
        assertTrue(SectionPosition(1, 4, 0) in graph.release(ChunkPosition(1, 0)))
        assertEquals(graph.release(ChunkPosition(1, 0)), emptyList<SectionPosition>())
        graph.run()
        assertEquals(graph.waitingColumns, emptySet<ChunkPosition>())
        assertEquals(source.meshes[SectionPosition(1, 4, 0)], FaceVisibility.ALL)
    }

    fun `camera below the world seeds the bottom layer`() {
        val below = SectionPosition(0, -6, 0)
        val source = Source(2, below)
        val graph = SectionGraph(source, below, Vec3d(8.0, -90.0, 8.0), 2, true)
        val seeds = graph.seeds()
        assertEquals(seeds.size, 25)
        assertTrue(seeds.all { it.position.y == -4 && it.entry == bits(Directions.UP) })
        assertEquals(seeds.first().position, SectionPosition(0, -4, 0))
        val corner = seeds.first { it.position == SectionPosition(-2, -4, 1) }
        assertEquals(corner.travel, bits(Directions.UP, Directions.WEST, Directions.SOUTH))
    }

    fun `nodes are found wherever they are stored`() {
        val nodes = SectionGraph.Nodes(center, 2, -4, 24)
        val positions = listOf(center, SectionPosition(-3, -5, 3), SectionPosition(3, 20, -3), SectionPosition(4, 4, 0), SectionPosition(0, -6, 0), SectionPosition(0, 21, 0), SectionPosition(-100, 4, 7))
        for (position in positions) {
            assertNull(nodes[position])
            nodes[position] = SectionGraph.Node(position, 0, 0)
        }
        for (position in positions) assertEquals(nodes[position]?.position, position)
        assertEquals(nodes.keys, positions.toSet())
        assertFalse(SectionPosition(1, 4, 0) in nodes)
        assertTrue(SectionPosition(-100, 4, 7) in nodes)
    }
}
