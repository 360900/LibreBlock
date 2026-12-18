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

package org.libreblock.gui.rendering.chunk.entities

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.chunk.entities.model.PoseMap
import org.libreblock.gui.rendering.renderer.drawable.Drawable
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture

interface BlockEntityRenderer : Drawable {
    val entity: BlockEntity

    fun load()
    fun unload()

    fun drop()

    fun update(light: LightLevel) = Unit

    /** rendering/block-entity-models: the models its crumbling overlay redraws with the base model's transform and poses; empty when it draws none. */
    fun crumbling(): List<Crumbling> = emptyList()

    /** A crumbling model; [matrix] is relative to the block origin, [texture] or a loaded [skin] replaces the model's own textures, [blending] is whether its base render type blends and [order] is its overlay order. */
    data class Crumbling(val model: BlockEntityModel, val matrix: Mat4f, val poses: PoseMap = emptyMap(), val texture: ResourceLocation? = null, val skin: ShaderTexture? = null, val blending: Boolean = false, val order: Int = 1) {

        companion object {

            /** [matrix], drawn at the camera relative block [origin], made relative to the block origin. */
            fun blockSpace(matrix: MMat4f, origin: Vec3f): Mat4f = (MMat4f().apply { translateAssign(-origin) } * matrix).unsafe
        }
    }
}
