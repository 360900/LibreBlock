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

package org.libreblock.data.entities.entities

import org.libreblock.config.options.OptionsSpec

/** The distance gates of spec other/gaps-8, Data and identifiers: d² in blocks², s the average edge length (statement 23), k the view scale (statement 20). */
object EntityDistanceGates {
    const val NEAR_DISTANCE2 = 12.25

    /** Every type not listed: within 64 average edges scaled by k, s not a number counting as 1. */
    fun default(distance2: Double, size: Double, scale: Double) = OptionsSpec.entityVisible(distance2, size, scale)

    /** Other players and arrows: within 640 average edges scaled by k; s not a number gives 64k. */
    fun far(distance2: Double, size: Double, scale: Double) = within(distance2, if (size.isNaN()) 64.0 * scale else size * 10.0 * 64.0 * scale)

    /** Item frames: within 1024k. */
    fun itemFrame(distance2: Double, scale: Double) = within(distance2, 1024.0 * scale)

    /** Displays: within view range × 64 × k. */
    fun display(distance2: Double, viewRange: Float, scale: Double) = within(distance2, viewRange * 64.0 * scale)

    /** Armor stands: within 256 average edges, not scaled by k; s not a number or 0 gives 256 blocks. */
    fun armorStand(distance2: Double, size: Double) = within(distance2, if (size.isNaN() || size == 0.0) 256.0 else size * 4.0 * 64.0)

    /** Thrown items and hurting projectiles: within 256 average edges, not scaled by k; s not a number gives 256 blocks. */
    fun projectile(distance2: Double, size: Double) = within(distance2, (if (size.isNaN()) 1.0 else size) * 4.0 * 64.0)

    /** The near rule: hidden while the client tick count is below 2 and d² < 12.25. */
    fun near(age: Int, distance2: Double) = age < 2 && distance2 < NEAR_DISTANCE2

    fun within(distance2: Double, limit: Double) = distance2 < limit * limit
}
