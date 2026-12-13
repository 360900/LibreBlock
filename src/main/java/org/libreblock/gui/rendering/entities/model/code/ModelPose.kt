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
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelRenderer.PartPose
import org.libreblock.gui.rendering.chunk.entities.model.ModelPart
import org.libreblock.gui.rendering.chunk.entities.model.PoseMap

/** The mutable pose of a code-built entity mesh: offsets in pixels (Y down), angles in radians, keyed by part name. */
class ModelPose(val model: BlockEntityModel) {
    private val parts = LinkedHashMap<String, Part>()

    init {
        for ((name, part) in model.parts) add(name, name, part)
    }

    private fun add(name: String, path: String, part: ModelPart) {
        parts[name] = Part(path.intern(), part)
        for ((child, value) in part.children) add(child, "$path.$child", value)
    }

    operator fun get(name: String): Part = parts[name] ?: throw IllegalArgumentException("No part $name")
    fun getOrNull(name: String) = parts[name]
    operator fun contains(name: String) = name in parts
    val names: Set<String> get() = parts.keys

    fun reset() {
        for (part in parts.values) part.reset()
    }

    fun poses(): PoseMap {
        val poses = HashMap<String, PartPose>(parts.size)
        for (part in parts.values) poses[part.path] = part.pose()
        return poses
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

        fun pose() = PartPose(
            rotation = Vec3f(pitch, yaw, roll),
            scale = if (visible) Vec3f(sx, sy, sz) else Vec3f.EMPTY,
            translation = Vec3f(x - rest.pivot.x, y - rest.pivot.y, z - rest.pivot.z),
        )
    }
}
