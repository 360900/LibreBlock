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
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.gui.rendering.models.block.element.ModelElement.Companion.BLOCK_SIZE
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.skeletal.instance.TransformInstance
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

typealias PoseMap = Map<String, CodeModelRenderer.PartPose>

fun SkeletalInstance.updateModel(definition: BlockEntityModel, poses: PoseMap = emptyMap(), time: ValueTimeMark = now()) {
    update(time) {
        for ((name, part) in definition.parts) {
            val node = it.children[name] ?: continue
            configureModel(node, part, name, poses)
        }
    }
}

private fun configureModel(node: TransformInstance, part: ModelPart, path: String, poses: PoseMap) {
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
        val childNode = node.children[name] ?: continue
        configureModel(childNode, child, if (path.isEmpty()) name else "$path.$name", poses)
    }
}

fun SkeletalInstance.place(matrix: de.bixilon.kmath.mat.mat4.f.MMat4f) {
    this.matrix.set(matrix.unsafe)
}

fun Vec3f.cameraRelative(position: org.libreblock.data.world.positions.BlockPosition, offset: Vec3f): Vec3f =
    Vec3f(position.x - offset.x, position.y - offset.y, position.z - offset.z)

fun de.bixilon.kmath.mat.mat4.f.MMat4f.rotateAxisAssign(axis: Vec3f, angle: Float) {
    val length = kotlin.math.sqrt(axis.x * axis.x + axis.y * axis.y + axis.z * axis.z)
    if (length == 0.0f) return
    val x = axis.x / length
    val y = axis.y / length
    val z = axis.z / length
    val cos = kotlin.math.cos(angle)
    val sin = kotlin.math.sin(angle)
    val t = 1.0f - cos
    val rotation = de.bixilon.kmath.mat.mat4.f.MMat4f()
    rotation[0, 0] = t * x * x + cos
    rotation[0, 1] = t * x * y - sin * z
    rotation[0, 2] = t * x * z + sin * y
    rotation[1, 0] = t * x * y + sin * z
    rotation[1, 1] = t * y * y + cos
    rotation[1, 2] = t * y * z - sin * x
    rotation[2, 0] = t * x * z - sin * y
    rotation[2, 1] = t * y * z + sin * x
    rotation[2, 2] = t * z * z + cos
    this *= rotation
}
