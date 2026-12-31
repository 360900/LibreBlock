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

package org.libreblock.gui.rendering.entities.renderer.living.player

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.collections.primitive.floats.HeapFloatList
import org.libreblock.data.entities.entities.player.SkinParts
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.skeletal.mesh.AbstractSkeletalMeshBuilder
import org.libreblock.gui.rendering.skeletal.mesh.SkeletalMeshUtil
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadConsumer.Companion.iterate
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import java.util.concurrent.ConcurrentHashMap

open class PlayerModelMeshBuilder(context: RenderContext) : AbstractSkeletalMeshBuilder(context, PlayerMeshStruct, 1) {
    /** The vertices of the extra ears and of the cape and elytra, appended after the other parts on [bake] so each forms its own element range. */
    private var ears: HeapFloatList? = null
    private var layers: HeapFloatList? = null

    inline fun addVertex(x: Float, y: Float, z: Float, u: Float, v: Float, partTransformNormal: Float) = data.add(
        x, y, z,
        u, v,
        partTransformNormal,
    )

    private fun addVertex(position: FaceVertexData, positionOffset: Int, uv: UnpackedUVArray, uvOffset: Int, partTransformNormal: Float) = addVertex(
        position[positionOffset + 0], position[positionOffset + 1], position[positionOffset + 2],
        uv.raw[uvOffset + 0], uv.raw[uvOffset + 1],
        partTransformNormal,
    )

    override fun addQuad(positions: FaceVertexData, uv: UnpackedUVArray, transform: Int, normal: Vec3f, texture: ShaderTexture, path: String) {
        val part = part(path)
        val partTransformNormal = ((part shl 19) or (transform shl 12) or SkeletalMeshUtil.encodeNormal(normal)).buffer()

        val deferred = when {
            part == EARS -> ears ?: HeapFloatList().also { ears = it }
            cape(part) -> layers ?: HeapFloatList().also { layers = it }
            else -> null
        }
        if (deferred != null) {
            iterate {
                val position = it * Vec3f.LENGTH
                val coordinates = it * Vec2f.LENGTH
                deferred.add(positions[position + 0], positions[position + 1], positions[position + 2], uv.raw[coordinates + 0], uv.raw[coordinates + 1], partTransformNormal)
            }
            return
        }

        iterate { addVertex(positions, it * Vec3f.LENGTH, uv, it * Vec2f.LENGTH, partTransformNormal) }
        addIndexQuad()
    }

    /** Appends the quads of [vertices] after the parts added so far and returns the first index of their range. */
    private fun append(vertices: HeapFloatList?): Int {
        val first = index.size
        if (vertices == null) return first
        val quad = PrimitiveTypes.QUAD.vertices * struct.floats
        for (offset in 0 until vertices.size step quad) {
            for (float in offset until offset + quad) data.add(vertices[float])
            addIndexQuad()
        }
        return first
    }

    override fun bake(): PlayerMesh {
        val ears = append(this.ears)
        val layers = append(this.layers)
        this.ears = null
        this.layers = null
        return PlayerMesh(createVertexBuffer(), ears, layers)
    }

    companion object {

        /** The render part of a model part [path]: a skin part's ordinal plus 1, or [EARS], [BASE] or [WINGS], or 0 for parts always shown. */
        fun part(path: String): Int = PARTS[path] ?: (path.getSkinPart()?.ordinal?.inc() ?: path.getRenderPart()).also { PARTS[path] = it }

        /** Whether render [part] is shown under the render [mask]. */
        fun shown(part: Int, mask: Int) = part == 0 || (1 shl (part - 1)) and mask != 0

        /** Whether render [part] samples the cape layer: the cape and the player-textured elytra. */
        fun cape(part: Int) = part == SkinParts.CAPE.ordinal + 1 || part == WINGS

        private fun String.getSkinPart(): SkinParts? = when (this) {
            "head.hat" -> SkinParts.HAT
            "body.jacket" -> SkinParts.JACKET
            "left_leg.pants" -> SkinParts.LEFT_PANTS
            "right_leg.pants" -> SkinParts.RIGHT_PANTS
            "left_arm.sleeve" -> SkinParts.LEFT_SLEEVE
            "right_arm.sleeve" -> SkinParts.RIGHT_SLEEVE
            else -> split('.').firstNotNullOfOrNull { CODE_PARTS[it] }
        }

        private fun String.getRenderPart() = when (split('.').lastOrNull { !it.startsWith("cube") }) {
            "left_ear", "right_ear" -> EARS
            "left_wing", "right_wing" -> WINGS
            "body", "left_arm", "right_arm", "left_leg", "right_leg" -> BASE
            else -> 0x00
        }

        /** Render part indices after the skin parts; part p is shown when bit p - 1 of the render mask is set. */
        const val EARS = 9
        const val BASE = 10
        const val WINGS = 11
        const val EARS_BIT = 1 shl (EARS - 1)
        const val BASE_BIT = 1 shl (BASE - 1)
        const val WINGS_BIT = 1 shl (WINGS - 1)
        private val PARTS = ConcurrentHashMap<String, Int>()
        private val CODE_PARTS = mapOf(
            "hat" to SkinParts.HAT,
            "jacket" to SkinParts.JACKET,
            "left_pants" to SkinParts.LEFT_PANTS,
            "right_pants" to SkinParts.RIGHT_PANTS,
            "left_sleeve" to SkinParts.LEFT_SLEEVE,
            "right_sleeve" to SkinParts.RIGHT_SLEEVE,
            "cape" to SkinParts.CAPE,
        )
    }

    data class PlayerMeshStruct(
        val position: Vec3f,
        val uv: Vec2f,
        val partTransformNormal: Int,
    ) {
        companion object : MeshStruct(PlayerMeshStruct::class)
    }
}
