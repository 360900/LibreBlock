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

package org.libreblock.gui.rendering.chunk.entities.model

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.models.block.element.ModelElement.Companion.BLOCK_SIZE
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalTransform
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.skeletal.instance.TransformInstance
import org.libreblock.gui.rendering.skeletal.model.elements.SkeletalElement
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/** The open chest lid drawn through the skeletal pipeline: rendering/block-entity-models behaviors 7, 11, 12 and 14. */
@Test(groups = ["block_entity_rendering"])
class SkeletalChestLidTest {

    private class Face(val path: String, val direction: Directions, val node: TransformInstance, val positions: FloatArray)

    private fun faces(element: SkeletalElement, path: String, offset: Vec3f, node: TransformInstance, output: MutableList<Face>) {
        val offset = offset + element.offset / BLOCK_SIZE
        val node = element.transform?.let { node.children[it]!! } ?: node
        for ((direction, face) in element.faces) {
            val positions = face.customPositions!!.copyOf()
            for (index in positions.indices step 3) {
                positions[index] = positions[index] / BLOCK_SIZE + offset.x
                positions[index + 1] = positions[index + 1] / BLOCK_SIZE + offset.y
                positions[index + 2] = positions[index + 2] / BLOCK_SIZE + offset.z
            }
            output += Face(path, direction, node, positions)
        }
        for ((name, child) in element.children) faces(child, "$path.$name", offset, node, output)
    }

    private fun skeletal(facing: Directions, openness: Float): List<Face> {
        val model = SkeletalModelBuilder.build(BlockEntityModels.CHEST_SINGLE)
        val id = AtomicInteger(1)
        val transform = BakedSkeletalTransform(0, Vec3f.EMPTY, model.transforms.mapValues { it.value.bake(id) }).instance()
        val instance = SkeletalInstance(RenderContext::class.java.allocate(), BakedSkeletalModel::class.java.allocate(), transform)
        instance.matrix.apply { chestMatrix(this, facing) }
        instance.updateModel(BlockEntityModels.CHEST_SINGLE, mapOf("lid" to CodeModelRenderer.PartPose(rotation = Vec3f(BlockEntityRenderLogic.chestAngle(openness, true), 0.0f, 0.0f))))
        val faces = ArrayList<Face>()
        for ((name, element) in model.elements) faces(element, name, Vec3f.EMPTY, transform, faces)
        return faces
    }

    private fun chestMatrix(matrix: MMat4f, facing: Directions) {
        matrix.translateAssign(Vec3f(0.5f, 0.0f, 0.5f))
        matrix.rotateYAssign(Math.toRadians(-BlockEntityRenderLogic.chestFacingY(facing).toDouble()).toFloat())
        matrix.translateAssign(Vec3f(-0.5f, 0.0f, -0.5f))
    }

    private fun vertex(face: Face, vertex: Int) = CodeModelEmitter.transform(face.node.matrix.unsafe, face.positions[vertex * 3], face.positions[vertex * 3 + 1], face.positions[vertex * 3 + 2])

    private fun assertVertex(expected: Vec3f, actual: Vec3f) {
        assertTrue(abs(expected.x - actual.x) < 1.0E-5f && abs(expected.y - actual.y) < 1.0E-5f && abs(expected.z - actual.z) < 1.0E-5f, "expected $expected, got $actual")
    }

    fun `open lid swings on the back edge`() {
        val lid = skeletal(Directions.SOUTH, 1.0f).first { it.path == "lid.cube0" && it.direction == Directions.NORTH }
        assertVertex(Vec3f(0.9375f, 0.5625f, -0.25f), vertex(lid, 3))
    }

    fun `skeletal lid matches the emitted lid for every facing and openness`() {
        for (facing in Directions.SIDES) {
            for (openness in floatArrayOf(0.0f, 0.5f, 1.0f)) {
                val matrix = MMat4f().apply { chestMatrix(this, facing) }
                val angle = BlockEntityRenderLogic.chestAngle(openness, true)
                val expected = CodeModelEmitter.quads(BlockEntityModels.CHEST_SINGLE, matrix.unsafe, mapOf("lid" to CodeModelRenderer.PartPose(rotation = Vec3f(angle, 0.0f, 0.0f))))
                val actual = skeletal(facing, openness)
                for (quad in expected) {
                    val path = if (quad.part == "lid.lock") "lid.lock.cube0" else "${quad.part}.cube0"
                    val face = actual.first { it.path == path && it.direction == quad.direction }
                    for (vertex in 0 until 4) assertVertex(Vec3f(quad.positions[vertex * 3], quad.positions[vertex * 3 + 1], quad.positions[vertex * 3 + 2]), vertex(face, vertex))
                }
            }
        }
    }
}
