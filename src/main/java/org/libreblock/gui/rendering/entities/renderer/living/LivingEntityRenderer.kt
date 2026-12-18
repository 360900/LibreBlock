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

package org.libreblock.gui.rendering.entities.renderer.living

import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.WornHead

abstract class LivingEntityRenderer<E : LivingEntity>(renderer: EntitiesRenderer, entity: E) : EntityRenderer<E>(renderer, entity) {
    open val whiteOverlayProgress: Float get() = 0.0f
    val packedOverlay: Int get() = OverlayTexture.pack(whiteOverlayProgress, entity.redOverlay)


    /** rendering/entity-models behavior 15: a coloured cutout copy keeps only the red hurt overlay flag. */
    val layerOverlay: Int get() = OverlayTexture.pack(0.0f, entity.redOverlay)

    private val dragonHead get() = WornHead.skull(entity.equipment[EquipmentSlots.HEAD])?.kind == "dragon"

    override fun cullingBox(partial: Float): AABB? = super.cullingBox(partial)?.let { if (dragonHead) it.grow(0.5) else it }

    override val usesCullingBox get() = dragonHead
}
