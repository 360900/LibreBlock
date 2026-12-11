/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.models.block.element

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import de.bixilon.kutil.primitive.BooleanUtil.toBoolean
import de.bixilon.kutil.primitive.IntUtil.toInt
import org.libreblock.data.direction.Directions
import org.libreblock.gui.rendering.models.block.BlockModel
import org.libreblock.gui.rendering.models.block.element.face.ModelFace
import org.libreblock.gui.rendering.system.base.texture.TextureManager
import org.libreblock.gui.rendering.util.vec.vec3.Vec3fUtil.toVec3f

data class ModelElement(
    val from: Vec3f,
    val to: Vec3f,
    val faces: Map<Directions, ModelFace>,
    val shade: Boolean = true,
    val rotation: ElementRotation? = null,
    val shadeDirection: Directions? = null,
    val lightEmission: Int = 0,
) {

    fun load(model: BlockModel, textures: TextureManager) {
        for ((_, face) in faces) {
            face.load(model, textures)
        }
    }

    companion object {
        const val BLOCK_SIZE = 16.0f
        const val MIN = -16.0f
        const val MAX = 32.0f

        private fun position(data: Any?): Vec3f {
            val vec = data.toVec3f()
            if (vec.x !in MIN..MAX || vec.y !in MIN..MAX || vec.z !in MIN..MAX) throw IllegalArgumentException("Element position out of range: $vec")
            return vec / BLOCK_SIZE
        }

        fun deserialize(data: JsonObject): ModelElement? {
            val faces = ModelFace.deserialize(data["faces"].unsafeCast()) ?: return null
            val from = position(data["from"])
            val to = position(data["to"])

            val shade = data["shade"]?.toBoolean() ?: true
            val rotation = data["rotation"]?.toJsonObject()?.let { ElementRotation.deserialize(it) }
            val shadeDirection = data["shade_direction_override"]?.let { Directions[it.toString()] }
            val lightEmission = data["light_emission"]?.toInt() ?: 0
            if (lightEmission !in 0..15) throw IllegalArgumentException("Invalid light emission: $lightEmission")

            return ModelElement(from, to, faces, shade, rotation, shadeDirection, lightEmission)
        }
    }
}
