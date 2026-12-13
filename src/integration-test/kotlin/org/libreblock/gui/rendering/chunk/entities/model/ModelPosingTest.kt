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

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.models.block.element.ModelElement.Companion.BLOCK_SIZE
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalTransform
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.skeletal.instance.TransformInstance
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.TimeSource

/** Code model posing through cached part bindings gives the matrices of the part tree walk, for every transform node. */
@Test(groups = ["block_entity_rendering"])
class ModelPosingTest {
    private val definition = BlockEntityModel(mapOf(
        "body" to ModelPart(Vec3f(1.0f, 2.0f, 3.0f), Vec3f(0.1f, 0.0f, 0.3f), children = mapOf(
            "head" to ModelPart(Vec3f(0.0f, 4.0f, -1.0f), scale = Vec3f(1.1f, 0.9f, 1.0f), children = mapOf(
                "nose" to ModelPart(Vec3f(0.5f, 0.0f, -2.0f), Vec3f(-0.4f, 0.2f, 0.0f)),
            )),
            "tail" to ModelPart(Vec3f(0.0f, 1.0f, 5.0f), Vec3f(0.7f, 0.0f, 0.0f)),
        )),
        "leg" to ModelPart(Vec3f(-2.0f, 12.0f, 0.0f), Vec3f(0.0f, -0.25f, 0.0f)),
        "ghost" to ModelPart(Vec3f(3.0f, 3.0f, 3.0f), Vec3f(0.5f, 0.5f, 0.5f), children = mapOf("child" to ModelPart())),
    ))

    private val poses: PoseMap = mapOf(
        "body" to CodeModelRenderer.PartPose(rotation = Vec3f(0.2f, -0.1f, 0.0f), translation = Vec3f(1.0f, -3.0f, 0.5f)),
        "body.head" to CodeModelRenderer.PartPose(rotation = Vec3f(0.0f, 0.6f, 0.0f), scale = Vec3f(0.5f, 0.5f, 0.5f)),
        "body.head.nose" to CodeModelRenderer.PartPose(translation = Vec3f(0.0f, 0.0f, -1.0f)),
        "leg" to CodeModelRenderer.PartPose(rotation = Vec3f(-0.0f, 0.0f, 1.3f), scale = Vec3f.EMPTY),
    )

    private fun transform(pivot: Vec3f, vararg children: Pair<String, BakedSkeletalTransform>) = BakedSkeletalTransform(ID.getAndIncrement(), pivot, children.toMap())

    /** Nodes for body, head, nose, tail and leg, none for ghost, and an extra node the definition never sets. */
    private fun instance(): SkeletalInstance {
        val root = transform(Vec3f.EMPTY,
            "body" to transform(Vec3f(1.0f, 2.0f, 3.0f) / BLOCK_SIZE,
                "head" to transform(Vec3f(1.0f, 6.0f, 2.0f) / BLOCK_SIZE, "nose" to transform(Vec3f(1.5f, 6.0f, 0.0f) / BLOCK_SIZE)),
                "tail" to transform(Vec3f(1.0f, 3.0f, 8.0f) / BLOCK_SIZE),
            ),
            "leg" to transform(Vec3f(-2.0f, 12.0f, 0.0f) / BLOCK_SIZE),
            "extra" to transform(Vec3f(4.0f, 4.0f, 4.0f) / BLOCK_SIZE, "inner" to transform(Vec3f.EMPTY)),
        )
        return SkeletalInstance(RenderContext::class.java.allocate(), BakedSkeletalModel::class.java.allocate(), root.instance()).apply {
            matrix.translateAssign(0.25f, -1.0f, 3.0f)
            matrix.rotateYAssign(0.8f)
        }
    }

    /** The part tree walk the cached posing replaces. */
    private fun reference(instance: SkeletalInstance, definition: BlockEntityModel, poses: PoseMap) {
        fun configure(node: TransformInstance, part: ModelPart, path: String) {
            val pose = poses[path]
            val translation = pose?.translation
            node.matrix.clearAssign()
            if (translation != null) node.matrix.translateAssign(translation / BLOCK_SIZE)
            node.matrix.translateAssign(node.pivot)
            val rotation = pose?.rotation ?: part.rotation
            node.matrix.rotateZAssign(rotation.z)
            node.matrix.rotateYAssign(rotation.y)
            node.matrix.rotateXAssign(rotation.x)
            node.matrix.scaleAssign(pose?.scale ?: part.scale)
            node.matrix.translateAssign(-node.pivot)
            for ((name, child) in part.children) {
                configure(node.children[name] ?: continue, child, if (path.isEmpty()) name else "$path.$name")
            }
        }
        instance.transform.reset()
        for ((name, part) in definition.parts) configure(instance.transform.children[name] ?: continue, part, name)
        instance.transform.transform(instance.matrix.unsafe)
    }

    private fun nodes(node: TransformInstance): List<TransformInstance> = listOf(node) + node.children.values.flatMap { nodes(it) }

    private fun assertSame(actual: SkeletalInstance, expected: SkeletalInstance) {
        val actualNodes = nodes(actual.transform)
        val expectedNodes = nodes(expected.transform)
        assertEquals(actualNodes.size, expectedNodes.size)
        for ((index, node) in actualNodes.withIndex()) {
            val a = node.matrix._0.array
            val b = expectedNodes[index].matrix._0.array
            for (entry in 0 until 16) assertTrue(a[entry] == b[entry], "node ${node.id} entry $entry: ${a[entry]} != ${b[entry]}")
        }
    }

    private fun check(definition: BlockEntityModel, poses: PoseMap, actual: SkeletalInstance = instance()) {
        val expected = instance()
        reference(expected, definition, poses)
        actual.updateModel(definition, poses, TimeSource.Monotonic.markNow())
        assertSame(actual, expected)
    }

    fun `rest pose`() = check(definition, emptyMap())

    fun `posed parts`() = check(definition, poses)

    fun `a reused instance gives the same matrices every frame`() {
        val instance = instance()
        check(definition, poses, instance)
        check(definition, emptyMap(), instance)
        check(definition, poses, instance)
    }

    fun `another definition rebinds the instance`() {
        val instance = instance()
        check(definition, poses, instance)
        val other = BlockEntityModel(mapOf("extra" to ModelPart(Vec3f(4.0f, 4.0f, 4.0f), Vec3f(0.3f, 0.2f, 0.1f), children = mapOf("inner" to ModelPart(rotation = Vec3f(1.0f, 0.0f, 0.0f))))))
        check(other, mapOf("extra.inner" to CodeModelRenderer.PartPose(translation = Vec3f(2.0f, 0.0f, 0.0f))), instance)
        check(definition, poses, instance)
    }

    fun `flat parts list parents before children with dotted paths`() {
        val flat = definition.flat
        assertEquals(flat.map { it.path }, listOf("body", "body.head", "body.head.nose", "body.tail", "leg", "ghost", "ghost.child"))
        for (part in flat) if (part.parent >= 0) assertTrue(part.path.startsWith(flat[part.parent].path + "."))
    }

    private companion object {
        val ID = AtomicInteger()
    }
}
