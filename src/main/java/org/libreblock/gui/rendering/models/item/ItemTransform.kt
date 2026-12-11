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

package org.libreblock.gui.rendering.models.item

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.chunk.entities.model.rotateAxisAssign
import org.libreblock.gui.rendering.models.raw.display.ModelDisplay
import kotlin.math.sqrt

class ItemDefinitionParseException(message: String) : IllegalArgumentException(message)

object ItemTransform {
    val IDENTITY: Mat4f = MMat4f().unsafe
    val CENTERING: Mat4f = MMat4f().apply { translateAssign(-0.5f, -0.5f, -0.5f) }.unsafe

    const val TRANSLATION_LIMIT = 5.0f
    const val SCALE_LIMIT = 4.0f

    fun parseTransformation(data: Any?): Mat4f {
        if (data == null) return IDENTITY
        val m = MMat4f()
        when (data) {
            is List<*> -> {
                if (data.size != 16) throw ItemDefinitionParseException("Transformation matrix requires 16 floats, got ${data.size}")
                for (i in 0 until 16) {
                    val v = (data[i] as? Number)?.toFloat() ?: throw ItemDefinitionParseException("Non-numeric matrix entry at $i")
                    m[i / 4, i % 4] = v
                }
            }

            is Map<*, *> -> {
                parseVec3(data["translation"], "translation")?.let { m.translateAssign(it) }
                parseRotation(data["left_rotation"], "left_rotation")?.let { m *= it }
                parseVec3(data["scale"], "scale")?.let { m.scaleAssign(it) }
                parseRotation(data["right_rotation"], "right_rotation")?.let { m *= it }
            }

            else -> throw ItemDefinitionParseException("Invalid transformation: $data")
        }
        return m.unsafe
    }

    fun parseRotation(data: Any?, field: String = "rotation"): Mat4f? {
        if (data == null) return null
        val m = MMat4f()
        when (data) {
            is List<*> -> {
                if (data.size != 4) throw ItemDefinitionParseException("Quaternion $field requires 4 floats, got ${data.size}")
                val rx = (data[0] as? Number)?.toFloat() ?: throw ItemDefinitionParseException("Invalid quaternion $field")
                val ry = (data[1] as? Number)?.toFloat() ?: throw ItemDefinitionParseException("Invalid quaternion $field")
                val rz = (data[2] as? Number)?.toFloat() ?: throw ItemDefinitionParseException("Invalid quaternion $field")
                val rw = (data[3] as? Number)?.toFloat() ?: throw ItemDefinitionParseException("Invalid quaternion $field")
                val len = sqrt(rx * rx + ry * ry + rz * rz + rw * rw)
                if (len > 0.0f) {
                    val x = rx / len
                    val y = ry / len
                    val z = rz / len
                    val w = rw / len
                    m[0, 0] = 1.0f - 2.0f * (y * y + z * z)
                    m[0, 1] = 2.0f * (x * y - z * w)
                    m[0, 2] = 2.0f * (x * z + y * w)
                    m[1, 0] = 2.0f * (x * y + z * w)
                    m[1, 1] = 1.0f - 2.0f * (x * x + z * z)
                    m[1, 2] = 2.0f * (y * z - x * w)
                    m[2, 0] = 2.0f * (x * z - y * w)
                    m[2, 1] = 2.0f * (y * z + x * w)
                    m[2, 2] = 1.0f - 2.0f * (x * x + y * y)
                }
            }

            is Map<*, *> -> {
                val axis = parseVec3(data["axis"], "$field.axis") ?: throw ItemDefinitionParseException("Missing $field.axis")
                val angle = (data["angle"] as? Number)?.toFloat() ?: throw ItemDefinitionParseException("Missing $field.angle")
                m.rotateAxisAssign(axis, angle)
            }

            else -> throw ItemDefinitionParseException("Invalid rotation $field: $data")
        }
        return m.unsafe
    }

    private fun parseVec3(data: Any?, field: String): Vec3f? {
        if (data == null) return null
        val list = data as? List<*> ?: throw ItemDefinitionParseException("Invalid vec3 $field")
        if (list.size != 3) throw ItemDefinitionParseException("Vec3 $field requires 3 floats, got ${list.size}")
        return Vec3f(
            (list[0] as? Number)?.toFloat() ?: throw ItemDefinitionParseException("Invalid $field[0]"),
            (list[1] as? Number)?.toFloat() ?: throw ItemDefinitionParseException("Invalid $field[1]"),
            (list[2] as? Number)?.toFloat() ?: throw ItemDefinitionParseException("Invalid $field[2]"),
        )
    }

    fun compose(parent: Mat4f, own: Mat4f): Mat4f {
        if (parent._0 === IDENTITY._0) return own
        if (own._0 === IDENTITY._0) return parent
        return (MMat4f(parent).apply { this *= own }).unsafe
    }

    fun displayMatrix(display: ModelDisplay?, context: DisplayContext): Mat4f {
        if (context == DisplayContext.NONE || display == null) return CENTERING
        val sign = if (context.leftHanded) -1.0f else 1.0f
        val tx = display.translation.x.coerceIn(-TRANSLATION_LIMIT, TRANSLATION_LIMIT) * sign
        val ty = display.translation.y.coerceIn(-TRANSLATION_LIMIT, TRANSLATION_LIMIT)
        val tz = display.translation.z.coerceIn(-TRANSLATION_LIMIT, TRANSLATION_LIMIT)
        val rx = display.rotation.x
        val ry = display.rotation.y * sign
        val rz = display.rotation.z * sign
        val sx = display.scale.x.coerceIn(-SCALE_LIMIT, SCALE_LIMIT)
        val sy = display.scale.y.coerceIn(-SCALE_LIMIT, SCALE_LIMIT)
        val sz = display.scale.z.coerceIn(-SCALE_LIMIT, SCALE_LIMIT)

        return MMat4f().apply {
            translateAssign(tx, ty, tz)
            rotateXAssign(rx)
            rotateYAssign(ry)
            rotateZAssign(rz)
            scaleAssign(sx, sy, sz)
            translateAssign(-0.5f, -0.5f, -0.5f)
        }.unsafe
    }

    fun transformPoint(m: Mat4f, x: Float, y: Float, z: Float) = Vec3f(
        m[0, 0] * x + m[0, 1] * y + m[0, 2] * z + m[0, 3],
        m[1, 0] * x + m[1, 1] * y + m[1, 2] * z + m[1, 3],
        m[2, 0] * x + m[2, 1] * y + m[2, 2] * z + m[2, 3],
    )
}
