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

package org.libreblock.gui.rendering.entities.model.code

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelRenderer.PartPose
import org.libreblock.gui.rendering.chunk.entities.model.PoseMap
import org.libreblock.gui.rendering.chunk.entities.model.updateModel
import org.libreblock.gui.rendering.chunk.entities.model.SkeletalModelBuilder
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerRenderer
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalTransform
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.skeletal.instance.TransformInstance
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.annotations.Test
import java.util.Random
import java.util.concurrent.atomic.AtomicInteger

@Test(groups = ["entity_renderer", "rendering"])
class PoseSnapshotTest {
    private val model = PlayerRenderer.AVATAR_WIDE

    private fun pose(random: Random) = ModelPose(model).apply {
        for (name in names) this[name].apply {
            if (random.nextInt(4) == 0) return@apply // at rest
            offset(random.nextFloat() * 8.0f, random.nextFloat() * 8.0f, random.nextFloat() * 8.0f)
            rotation(random.nextFloat(), random.nextFloat(), random.nextFloat())
            if (random.nextBoolean()) sx = random.nextFloat() + 0.5f
            visible = random.nextInt(5) != 0
        }
    }

    private fun matrices(model: BlockEntityModel, poses: PoseMap): List<Float> {
        val built = SkeletalModelBuilder.build(model)
        val transform = BakedSkeletalTransform(0, Vec3f.EMPTY, built.transforms.mapValues { it.value.bake(AtomicInteger(1)) }).instance()
        val instance = SkeletalInstance(RenderContext::class.java.allocate(), BakedSkeletalModel::class.java.allocate(), transform)
        instance.updateModel(model, poses)
        val values = ArrayList<Float>()
        fun collect(node: TransformInstance) {
            values += node.matrix._0.array.toList()
            for (child in node.children.values) collect(child)
        }
        collect(transform)
        return values
    }

    fun `poses the model exactly as a map of its parts does`() {
        val random = Random(3)
        repeat(20) {
            val snapshot = pose(random).poses()
            assertEquals(matrices(model, snapshot), matrices(model, HashMap(snapshot)))
        }
    }

    fun `is a map of the parts at the time it was taken`() {
        val pose = ModelPose(model)
        val name = pose.names.last()
        val path = pose[name].path
        pose[name].apply { rotation(0.1f, 0.2f, 0.3f); offset(rest.pivot.x + 1.0f, rest.pivot.y, rest.pivot.z - 2.0f) }
        val poses = pose.poses()
        pose.reset()
        assertEquals(poses[path], PartPose(rotation = Vec3f(0.1f, 0.2f, 0.3f), scale = pose[name].rest.scale, translation = Vec3f(1.0f, 0.0f, -2.0f)))
        assertNull(poses["nothing"])
        assertEquals(poses.size, pose.names.size)
        pose[name].visible = false
        assertEquals(pose.poses()[path]!!.scale, Vec3f.EMPTY)
    }
}
