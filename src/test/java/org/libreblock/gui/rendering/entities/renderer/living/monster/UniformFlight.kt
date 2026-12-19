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

package org.libreblock.gui.rendering.entities.renderer.living.monster

import org.libreblock.gui.rendering.entities.renderer.boss.EnderDragonModel

/** A dragon that has held one Y and yaw for its whole history. */
class UniformFlight(private val y: Double, private val yaw: Float, private val flap: Float = 0.0f) : EnderDragonModel.Flight {
    override fun y(k: Int, partial: Float) = y
    override fun yaw(k: Int, partial: Float) = yaw
    override fun flap(partial: Float) = flap
}
