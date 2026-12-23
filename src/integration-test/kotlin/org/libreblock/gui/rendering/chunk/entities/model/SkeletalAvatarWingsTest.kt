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
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.Wings
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerMeshes
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerRenderer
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

/** The elytra wings drawn through the skeletal pipeline, alone and on the player avatar: rendering/entity-models behavior 33. */
@Test(groups = ["block_entity_rendering"])
class SkeletalAvatarWingsTest {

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

    private val models = listOf(PlayerMeshes.ELYTRA, PlayerRenderer.AVATAR_WIDE, PlayerRenderer.AVATAR_SLIM)

    private class State(val angles: Vec3f, val crouching: Boolean = false)

    private val states = listOf(State(Vec3f(0.2617994f, 0.0f, -0.2617994f)), State(Vec3f(0.6981317f, 0.08726646f, -0.7853982f), true), State(Vec3f(0.3182136f, 0.0f, -1.108045f)), State(Vec3f(0.34906584f, 0.0f, -1.5707964f)))

    private fun pose(avatar: BlockEntityModel, state: State) = ModelPose(avatar).apply {
        Wings.pose(this, state.angles, state.crouching)
    }

    private fun skeletal(avatar: BlockEntityModel, pose: ModelPose): List<Face> {
        val model = SkeletalModelBuilder.build(avatar)
        val id = AtomicInteger(1)
        val transform = BakedSkeletalTransform(0, Vec3f.EMPTY, model.transforms.mapValues { it.value.bake(id) }).instance()
        val instance = SkeletalInstance(RenderContext::class.java.allocate(), BakedSkeletalModel::class.java.allocate(), transform)
        instance.matrix.clearAssign()
        instance.updateModel(avatar, pose.poses())
        val faces = ArrayList<Face>()
        for ((name, element) in model.elements) faces(element, name, Vec3f.EMPTY, transform, faces)
        return faces
    }

    private fun vertex(face: Face, vertex: Int) = CodeModelEmitter.transform(face.node.matrix.unsafe, face.positions[vertex * 3], face.positions[vertex * 3 + 1], face.positions[vertex * 3 + 2])

    private fun assertVertex(expected: Vec3f, actual: Vec3f) {
        assertTrue(abs(expected.x - actual.x) < 1.0E-5f && abs(expected.y - actual.y) < 1.0E-5f && abs(expected.z - actual.z) < 1.0E-5f, "expected $expected, got $actual")
    }

    fun `skeletal wings match the emitted wings`() {
        for (avatar in models) for (state in states) {
            val pose = pose(avatar, state)
            val expected = CodeModelEmitter.quads(avatar, MMat4f().unsafe, pose.poses())
            val actual = skeletal(avatar, pose)
            for (quad in expected.filter { it.part.endsWith("_wing") }) {
                val face = actual.first { it.path == "${quad.part}.cube0" && it.direction == quad.direction }
                for (vertex in 0 until 4) assertVertex(Vec3f(quad.positions[vertex * 3], quad.positions[vertex * 3 + 1], quad.positions[vertex * 3 + 2]), vertex(face, vertex))
            }
        }
    }

    fun `right wing mirrors the left wing`() {
        for (avatar in models) for (state in states) {
            val faces = skeletal(avatar, pose(avatar, state))
            val left = faces.filter { it.path == "root.left_wing.cube0" }.flatMap { face -> (0 until 4).map { vertex(face, it) } }
            val right = faces.filter { it.path == "root.right_wing.cube0" }.flatMap { face -> (0 until 4).map { vertex(face, it) } }
            for (point in left) assertTrue(right.any { abs(it.x + point.x) < 1.0E-3f && abs(it.y - point.y) < 1.0E-3f && abs(it.z - point.z) < 1.0E-3f }, "no mirror of $point")
        }
    }
}
