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

import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.chunk.entities.model.ModelPart
import org.libreblock.gui.rendering.chunk.entities.model.PoseMap

/** The mutable pose of a code-built entity mesh: offsets in pixels (Y down), angles in radians, keyed by part name. */
class ModelPose(val model: BlockEntityModel) {
    private val parts = LinkedHashMap<String, Part>()

    init {
        for ((name, part) in model.parts) add(name, name, part)
    }

    private val array = parts.values.toTypedArray()

    private fun add(name: String, path: String, part: ModelPart) {
        parts[name] = Part(path.intern(), part)
        for ((child, value) in part.children) add(child, "$path.$child", value)
    }

    operator fun get(name: String): Part = parts[name] ?: throw IllegalArgumentException("No part $name")
    fun getOrNull(name: String) = parts[name]
    operator fun contains(name: String) = name in parts
    val names: Set<String> get() = parts.keys

    fun reset() {
        for (part in array) part.reset()
    }

    fun poses(): PoseMap {
        val layout = model.poseLayout ?: PoseSnapshot.Layout(model, Array(array.size) { array[it].path }).also { model.poseLayout = it }
        val values = FloatArray(array.size * PoseSnapshot.SIZE)
        for (index in array.indices) array[index].write(values, index * PoseSnapshot.SIZE)
        return PoseSnapshot(layout, values)
    }

    class Part(val path: String, val rest: ModelPart) {
        var x = 0.0f
        var y = 0.0f
        var z = 0.0f
        var pitch = 0.0f
        var yaw = 0.0f
        var roll = 0.0f
        var sx = 1.0f
        var sy = 1.0f
        var sz = 1.0f
        var visible = true

        init {
            reset()
        }

        fun reset() {
            x = rest.pivot.x; y = rest.pivot.y; z = rest.pivot.z
            pitch = rest.rotation.x; yaw = rest.rotation.y; roll = rest.rotation.z
            sx = rest.scale.x; sy = rest.scale.y; sz = rest.scale.z
            visible = true
        }

        fun rotation(pitch: Float, yaw: Float, roll: Float) {
            this.pitch = pitch; this.yaw = yaw; this.roll = roll
        }

        fun offset(x: Float, y: Float, z: Float) {
            this.x = x; this.y = y; this.z = z
        }

        fun copyFrom(other: Part) {
            x = other.x; y = other.y; z = other.z
            pitch = other.pitch; yaw = other.yaw; roll = other.roll
            sx = other.sx; sy = other.sy; sz = other.sz
            visible = other.visible
        }

        /** Rotation, scale (0 when hidden) and translation from the rest pivot. */
        fun write(values: FloatArray, start: Int) {
            values[start] = pitch; values[start + 1] = yaw; values[start + 2] = roll
            if (visible) {
                values[start + 3] = sx; values[start + 4] = sy; values[start + 5] = sz
            }
            values[start + 6] = x - rest.pivot.x; values[start + 7] = y - rest.pivot.y; values[start + 8] = z - rest.pivot.z
        }
    }
}
