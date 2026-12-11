/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.models.raw.display

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.json.JsonObject
import org.libreblock.gui.rendering.models.block.element.ModelElement.Companion.BLOCK_SIZE
import org.libreblock.gui.rendering.util.vec.vec3.Vec3fUtil.rad
import org.libreblock.gui.rendering.util.vec.vec3.Vec3fUtil.toVec3f

data class ModelDisplay(
    val rotation: Vec3f = Vec3f.EMPTY,
    val translation: Vec3f = Vec3f.EMPTY,
    val scale: Vec3f = Vec3f.ONE,
) {
    val matrix = MMat4f().apply {
        scaleAssign(scale)
        translateAssign(translation)
        translateAssign(CENTER)
        rotateRadAssign(rotation)
        translateAssign(N_CENTER)
    }.unsafe

    companion object {
        val CENTER = Vec3f(0.5f)
        val N_CENTER = -CENTER
        val DEFAULT = ModelDisplay()

        fun deserialize(data: JsonObject): ModelDisplay {
            return ModelDisplay(
                rotation = data["rotation"]?.toVec3f()?.rad ?: Vec3f.EMPTY,
                translation = data["translation"]?.toVec3f()?.let { Vec3f((it.x / BLOCK_SIZE).coerceIn(-5.0f, 5.0f), (it.y / BLOCK_SIZE).coerceIn(-5.0f, 5.0f), (it.z / BLOCK_SIZE).coerceIn(-5.0f, 5.0f)) } ?: Vec3f.EMPTY,
                scale = data["scale"]?.toVec3f()?.let { Vec3f(it.x.coerceIn(-4.0f, 4.0f), it.y.coerceIn(-4.0f, 4.0f), it.z.coerceIn(-4.0f, 4.0f)) } ?: Vec3f.ONE,
            )
        }
    }
}
