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

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.entities.renderer.item.ItemCluster

/** Rule 48: the lift and copies of an item entity's cluster from the ground bounding box (rendering/entity-models rule 90). */
object ItemEntityLayout {
    const val FLAT_DEPTH = ItemCluster.FLAT

    fun lift(bounds: ItemBounds) = ItemCluster.modelLift(bounds.minY)

    fun flat(bounds: ItemBounds) = bounds.sizeZ <= FLAT_DEPTH

    fun amount(count: Int) = ItemCluster.amount(count)

    fun copies(bounds: ItemBounds, amount: Int, seed: Long): List<Vec3f> = ItemCluster.offsets(amount, bounds.sizeZ, seed)
}
