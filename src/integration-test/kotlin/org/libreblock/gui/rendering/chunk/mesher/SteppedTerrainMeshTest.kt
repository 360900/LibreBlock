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

package org.libreblock.gui.rendering.chunk.mesher

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.chunk.mesh.ChunkMesh
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshesBuilder
import org.libreblock.gui.rendering.chunk.mesh.TerrainPacking
import org.libreblock.gui.rendering.chunk.mesh.cache.ChunkMeshCache
import org.libreblock.gui.rendering.chunk.mesh.details.ChunkMeshDetails
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypes
import org.libreblock.gui.rendering.models.ModelTestUtil.bake
import org.libreblock.gui.rendering.models.baked.BakedModelTestUtil.createTextureManager
import org.libreblock.gui.rendering.models.block.BlockModel
import org.libreblock.gui.rendering.models.block.element.ModelElement
import org.libreblock.gui.rendering.models.block.element.face.ModelFace
import org.libreblock.gui.rendering.models.block.state.apply.SingleBlockStateApply
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyTexelBuffer
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.modding.event.master.EventMaster
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.versions.TestVersions
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** rendering/terrain rules 21, 26, 38 and 78 and block/shapes (face culling): every face of stepped full blocks that is not culled is drawn as the two triangles (0, 1, 2) and (2, 3, 0) of its full square */
@Test(groups = ["mesher"], dependsOnGroups = ["rendering", "block"])
class SteppedTerrainMeshTest {

    private fun states(): Array<BlockState> {
        val textures = createTextureManager("block/test")
        val faces = Directions.associateWith { ModelFace("#test", null, 0, cull = it) }
        val model = BlockModel(elements = listOf(ModelElement(Vec3f(0.0f), Vec3f(1.0f), faces)), textures = mapOf("test" to minecraft("block/test").texture()))
        val block = object : Block(libreblock("stepped"), BlockSettings(TestVersions.TEST, null)) {}
        return Array(4) { y -> BlockState(block, emptyMap(), BlockStateFlags.of(block) + BlockStateFlags.FULL_OPAQUE).apply { this.model = SingleBlockStateApply(model, y = y).bake(textures) } }
    }

    private fun mesh(blocks: Set<BlockPosition>): ChunkMesh {
        val states = states()
        val session = SessionTestUtil.createSession(worldSize = 2)
        for (position in blocks) session.world[position] = states[(position.x * 3 + position.y + position.z * 7) and 0x03]
        val context = RenderContext::class.java.allocate()
        context::events.forceSet(EventMaster())
        context::session.forceSet(session)
        context::system.forceSet(DummyRenderSystem(context))
        context::camera.forceSet(Camera(context))
        context::tints.forceSet(TintManager(context))

        val chunk = session.world.chunks[0, 0]!!
        val section = chunk.sections[0]!!
        val builder = ChunkMeshesBuilder(context, section, ChunkMeshDetails.ALL)
        SolidSectionMesher(context).mesh(section, ChunkMeshCache(context), chunk.neighbours, section.neighbours, builder)
        return builder.build(SectionPosition.of(chunk.position, 0))!!.meshes[ChunkMeshTypes.OPAQUE]!!
    }

    private fun unpack(packed: Int) = ((packed and 0xFF) - 7) / 15.0f

    /** The corners of every face as the shader decodes them (rendering/shaders-core, Packed texel buffer layouts), 12 floats each */
    private fun ChunkMesh.corners(): List<FloatArray> {
        val buffer = buffer as DummyTexelBuffer
        return List(faces) { face ->
            val record = buffer.texel(face * TerrainPacking.FACE_TEXELS)[0]
            val quad = buffer.texel(face * TerrainPacking.FACE_TEXELS + 1)[1]
            FloatArray(12) {
                val position = buffer.texel(quads + quad * TerrainPacking.QUAD_TEXELS + it / 3 * 2)
                unpack(record shr (it % 3 * 8)) + Float.fromBits(position[it % 3])
            }
        }
    }

    /** The normal (c − b) × (a − b) of the triangle of [corners] [a], [b] and [c], as in rendering/terrain rule 26 */
    private fun normal(corners: FloatArray, a: Int, b: Int, c: Int): FloatArray {
        val first = FloatArray(3) { corners[a * 3 + it] - corners[b * 3 + it] }
        val second = FloatArray(3) { corners[c * 3 + it] - corners[b * 3 + it] }
        return FloatArray(3) { second[(it + 1) % 3] * first[(it + 2) % 3] - second[(it + 2) % 3] * first[(it + 1) % 3] }
    }

    private fun same(first: FloatArray, second: FloatArray) = (0 until 3).all { first[it] == second[it] }

    /** The block and direction of a face whose triangles (0, 1, 2) and (2, 3, 0) both cover half of its full square facing outwards, else null */
    private fun square(corners: FloatArray): Pair<BlockPosition, Directions>? {
        val first = normal(corners, 0, 1, 2)
        if (!same(first, normal(corners, 2, 3, 0))) return null
        val direction = Directions.VALUES.firstOrNull { same(first, floatArrayOf(it.vector.x.toFloat(), it.vector.y.toFloat(), it.vector.z.toFloat())) } ?: return null
        for (corner in 0 until 4) {
            val next = (corner + 1) % 4
            if ((0 until 3).sumOf { val edge = corners[next * 3 + it] - corners[corner * 3 + it]; (edge * edge).toDouble() } != 1.0) return null
        }
        val min = IntArray(3) { axis -> (0 until 4).minOf { corners[it * 3 + axis] }.toInt() }
        return Pair(BlockPosition(min[0] - maxOf(direction.vector.x, 0), min[1] - maxOf(direction.vector.y, 0), min[2] - maxOf(direction.vector.z, 0)), direction)
    }

    private fun expected(blocks: Set<BlockPosition>) = blocks.filter { it.x in 0 until 16 && it.y in 0 until 16 && it.z in 0 until 16 }.flatMap { block -> Directions.VALUES.filter { BlockPosition(block.x + it.vector.x, block.y + it.vector.y, block.z + it.vector.z) !in blocks }.map { Pair(block, it) } }.toSet()

    private fun assertSquares(blocks: Set<BlockPosition>) {
        val squares = mesh(blocks).corners().map { square(it) ?: throw AssertionError("Not a full square: ${it.contentToString()}") }
        assertEquals(squares.size, squares.toSet().size)
        assertEquals(squares.toSet(), expected(blocks))
    }

    fun `stepped columns`() {
        val blocks = HashSet<BlockPosition>()
        for (x in 0 until 8) for (z in 0 until 8) for (y in 0 until 2 + (x + z) / 2) blocks += BlockPosition(x, y, z)
        assertSquares(blocks)
    }

    fun `steps across section and chunk borders`() {
        val blocks = HashSet<BlockPosition>()
        for (x in 10 until 22) for (z in 0 until 8) for (y in 8 until 24 - x + 10 - z / 3) blocks += BlockPosition(x, y, z)
        assertSquares(blocks)
    }
}
