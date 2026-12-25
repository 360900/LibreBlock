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

package org.libreblock.gui.rendering.models.block.element.face

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.primitive.IntUtil.toInt
import org.libreblock.data.direction.Directions
import org.libreblock.gui.rendering.models.block.BlockModel
import org.libreblock.gui.rendering.models.block.element.ModelElement.Companion.BLOCK_SIZE
import org.libreblock.gui.rendering.system.base.texture.TextureManager
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.util.nbt.tag.NBTUtil.listCast
import java.util.*

data class ModelFace(
    val texture: String,
    val uv: FaceUV?,
    val rotation: Int,
    val tintIndex: Int = -1,
    val cull: Directions? = null,
) {

    fun load(model: BlockModel, textures: TextureManager) {
        model.getTexture(this.texture, textures)
    }

    companion object {

        fun deserialize(data: JsonObject, names: MutableMap<String, String> = HashMap()): ModelFace {
            val texture = data["texture"]?.takeIf { it is String || it is Number || it is Boolean }?.toString()?.let { names.getOrPut(it) { it } } ?: throw IllegalArgumentException("Face without texture")

            val uv = data["uv"]?.listCast<Number>()?.let { FaceUV(it[0].toFloat() / BLOCK_SIZE, it[1].toFloat() / BLOCK_SIZE, it[2].toFloat() / BLOCK_SIZE, it[3].toFloat() / BLOCK_SIZE) }

            val rotation = when (val raw = data["rotation"]?.toInt() ?: 0) {
                0, 90, 180, 270 -> raw / 90
                else -> throw IllegalArgumentException("Invalid face rotation: $raw")
            }
            val tintIndex = data["tintindex"]?.toInt() ?: TintManager.NO_TINT
            val cull = data["cullface"]?.toString()?.let { Directions.NAME_MAP[it.lowercase()] }

            return ModelFace(texture, uv, rotation, tintIndex, cull)
        }

        fun deserialize(data: Map<String, JsonObject>, names: MutableMap<String, String>): Map<Directions, ModelFace>? {
            val map: MutableMap<Directions, ModelFace> = EnumMap(Directions::class.java)

            for ((key, value) in data) {
                map[Directions[key]] = deserialize(value, names)
            }

            if (map.isEmpty()) return null

            return map
        }

        fun fallbackUV(direction: Directions, from: Vec3f, to: Vec3f): FaceUV {
            return when (direction) {
                // @formatter:off
                Directions.DOWN ->  FaceUV(from.x,        1.0f - to.z,   to.x,          1.0f - from.z)
                Directions.UP ->    FaceUV(from.x,        from.z,        to.x,          to.z         )
                Directions.NORTH -> FaceUV(1.0f - to.x,   1.0f - to.y,   1.0f - from.x, 1.0f - from.y)
                Directions.SOUTH -> FaceUV(from.x,        1.0f - to.y,   to.x,          1.0f - from.y)
                Directions.WEST ->  FaceUV(from.z,        1.0f - to.y,   to.z,          1.0f - from.y)
                Directions.EAST ->  FaceUV(1.0f - to.z,   1.0f - to.y,   1.0f - from.z, 1.0f - from.y)
                // @formatter:on
            }
        }
    }
}
