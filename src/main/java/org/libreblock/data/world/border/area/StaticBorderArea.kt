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

class StaticBorderArea(
    private val border: WorldBorder,
    override val size: Double,
) : BorderArea {
    override val previousSize: Double get() = size
    override val lerpTarget: Double get() = size
    override val lerpSpeed: Double get() = 0.0
    override val state: WorldBorderState get() = WorldBorderState.STATIC

    private var cachedMinX = 0.0
    private var cachedMaxX = 0.0
    private var cachedMinZ = 0.0
    private var cachedMaxZ = 0.0
    override lateinit var shape: WorldBorderShape
        private set

    init {
        recompute()
    }

    private fun recompute() {
        val half = size / 2.0
        val limit = border.absoluteLimit
        val center = border.center
        cachedMinX = WorldBorder.clampEdge(center.x - half, limit)
        cachedMaxX = WorldBorder.clampEdge(center.x + half, limit)
        cachedMinZ = WorldBorder.clampEdge(center.y - half, limit)
        cachedMaxZ = WorldBorder.clampEdge(center.y + half, limit)
        shape = WorldBorderShape(cachedMinX, cachedMaxX, cachedMinZ, cachedMaxZ)
    }

    override fun minX(partial: Float) = cachedMinX
    override fun maxX(partial: Float) = cachedMaxX
    override fun minZ(partial: Float) = cachedMinZ
    override fun maxZ(partial: Float) = cachedMaxZ

    override fun onCenterChange() = recompute()
    override fun onAbsoluteLimitChange() = recompute()
}
