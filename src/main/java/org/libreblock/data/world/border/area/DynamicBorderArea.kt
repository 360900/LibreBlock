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

package org.libreblock.data.world.border.area

import org.libreblock.data.world.border.WorldBorder
import org.libreblock.data.world.border.WorldBorderShape
import org.libreblock.data.world.border.WorldBorderState
import kotlin.math.abs

class DynamicBorderArea(
    private val border: WorldBorder,
    val from: Double,
    val to: Double,
    val duration: Long,
) : BorderArea {
    var remaining: Long = duration
        private set

    override var size: Double = computeSize(remaining)
        private set
    override var previousSize: Double = size
        private set

    override val lerpTarget: Double get() = to
    override val lerpSpeed: Double get() = abs(from - to) / duration.toDouble()
    override val state: WorldBorderState get() = if (to < from) WorldBorderState.SHRINKING else WorldBorderState.GROWING

    private fun computeSize(r: Long): Double {
        val p = (duration - r).toDouble() / duration.toDouble()
        return if (p < 1.0) from + p * (to - from) else to
    }

    override fun size(partial: Float): Double = previousSize + partial.toDouble() * (size - previousSize)

    override fun minX(partial: Float) = WorldBorder.clampEdge(border.center.x - size(partial) / 2.0, border.absoluteLimit)
    override fun maxX(partial: Float) = WorldBorder.clampEdge(border.center.x + size(partial) / 2.0, border.absoluteLimit)
    override fun minZ(partial: Float) = WorldBorder.clampEdge(border.center.y - size(partial) / 2.0, border.absoluteLimit)
    override fun maxZ(partial: Float) = WorldBorder.clampEdge(border.center.y + size(partial) / 2.0, border.absoluteLimit)

    override val shape: WorldBorderShape
        get() = WorldBorderShape(minX(0.0f), maxX(0.0f), minZ(0.0f), maxZ(0.0f))

    override fun tick(): BorderArea {
        if (remaining <= 1L) return StaticBorderArea(border, to) // also a duration that never was above 0
        remaining--
        previousSize = size
        size = computeSize(remaining)
        return this
    }
}
