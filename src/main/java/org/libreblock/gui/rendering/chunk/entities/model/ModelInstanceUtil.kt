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
import org.libreblock.gui.rendering.entities.model.code.PoseSnapshot
import org.libreblock.gui.rendering.models.block.element.ModelElement.Companion.BLOCK_SIZE
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.skeletal.instance.TransformInstance
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

typealias PoseMap = Map<String, CodeModelRenderer.PartPose>

fun SkeletalInstance.updateModel(definition: BlockEntityModel, poses: PoseMap = emptyMap(), time: ValueTimeMark = now()) {
    val binding = bind(definition)
    val nodes = binding.nodes
    val parts = definition.flat
    if (animation.active) return update(time) {
        for (index in parts.indices) {
            configureModel(nodes[index] ?: continue, parts[index], index, definition, poses)
        }
    }
    animation.draw(time)
    for (node in binding.unbound) node.matrix.clearAssign() // bound nodes are fully set below
    for (index in parts.indices) {
        configureModel(nodes[index] ?: continue, parts[index], index, definition, poses)
    }
    transform.transform(matrix.unsafe)
}

/** The transform node of every part of [BlockEntityModel.flat] (null where the model or a parent has none) and the other nodes; cached for the last definition. */
private fun SkeletalInstance.bind(definition: BlockEntityModel): SkeletalInstance.Binding {
    binding?.takeIf { it.definition === definition }?.let { return it }
    val parts = definition.flat
    val nodes = arrayOfNulls<TransformInstance>(parts.size)
    for ((index, part) in parts.withIndex()) {
        nodes[index] = (if (part.parent < 0) transform else nodes[part.parent])?.children?.get(part.name)
    }
    val bound = Collections.newSetFromMap(IdentityHashMap<TransformInstance, Boolean>()).apply { for (node in nodes) if (node != null) add(node) }
    val unbound = ArrayList<TransformInstance>()
    fun collect(node: TransformInstance) {
        if (node !in bound) unbound += node
        for (child in node.children.values) collect(child)
    }
    collect(transform)
    return SkeletalInstance.Binding(definition, nodes, unbound.toTypedArray()).also { binding = it }
}

private fun configureModel(node: TransformInstance, flat: BlockEntityModel.FlatPart, index: Int, definition: BlockEntityModel, poses: PoseMap) {
    if (poses is PoseSnapshot && poses.layout.model === definition) {
        val start = poses.layout.flat[index]
        if (start >= 0) return configureModel(node, poses.data, start)
    }
    val part = flat.part
    val pose = if (poses.isEmpty()) null else poses[flat.path]
    val translation = pose?.translation
    val matrix = node.matrix
    matrix.clearAssign()
    if (translation != null) matrix.translateAssign(translation.x / BLOCK_SIZE, translation.y / BLOCK_SIZE, translation.z / BLOCK_SIZE)
    matrix.translateAssign(node.pivot)
    val rotation = pose?.rotation ?: part.rotation
    if (rotation.z != 0.0f) matrix.rotateZAssign(rotation.z)
    if (rotation.y != 0.0f) matrix.rotateYAssign(rotation.y)
    if (rotation.x != 0.0f) matrix.rotateXAssign(rotation.x)
    matrix.scaleAssign(pose?.scale ?: part.scale)
    matrix.translateAssign(node.nPivot)
}

/** As above, from the data of a [PoseSnapshot]. */
private fun configureModel(node: TransformInstance, values: FloatArray, start: Int) {
    val matrix = node.matrix
    matrix.clearAssign()
    matrix.translateAssign(values[start + 6] / BLOCK_SIZE, values[start + 7] / BLOCK_SIZE, values[start + 8] / BLOCK_SIZE)
    matrix.translateAssign(node.pivot)
    if (values[start + 2] != 0.0f) matrix.rotateZAssign(values[start + 2])
    if (values[start + 1] != 0.0f) matrix.rotateYAssign(values[start + 1])
    if (values[start] != 0.0f) matrix.rotateXAssign(values[start])
    if (values[start + 3] != 1.0f || values[start + 4] != 1.0f || values[start + 5] != 1.0f) matrix.scaleAssign(Vec3f(values[start + 3], values[start + 4], values[start + 5]))
    matrix.translateAssign(node.nPivot)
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
