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

package org.libreblock.gui.rendering.entities.feature

import org.libreblock.gui.rendering.entities.feature.block.OutlineBlockShader
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance

/** A feature whose skeletal draws of this frame receive the entity outline. */
interface OutlinedFeature {
    val renderer: EntityRenderer<*>
    val outlineInstances: Collection<Outline>

    /**
     * One outlined draw: its geometry, the texture it was drawn with, [texture] when it replaced the mesh's own, and its face culling;
     * [avatar] for a player mesh.
     */
    class Outline(val instance: SkeletalInstance, val texture: SkeletalInstance.TextureOverride? = null, val faceCulling: Boolean = false, val avatar: Avatar? = null)

    /** The render parts shown of a player mesh, and the shader ids of its skin and of the texture of its cape and elytra. */
    data class Avatar(val mask: Int, val skin: Int, val cape: Int)
}

/** A feature whose block-format mesh of this frame, such as an item or a block, receives the entity outline. */
interface OutlinedMeshFeature {
    val renderer: EntityRenderer<*>

    /** Draws the loaded mesh, if any, with [shader] at the matrix it was drawn with. */
    fun drawOutline(shader: OutlineBlockShader)
}
