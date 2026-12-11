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

package org.libreblock.gui.rendering.post

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

class SpectatedEffect {
    var id: ResourceLocation? = null
        private set
    var active = false
        private set

    val requested: ResourceLocation? get() = if (active) id else null

    fun choose(type: ResourceLocation?) {
        id = EFFECTS[type]
        active = id != null
    }

    fun toggle() {
        active = !active
    }

    fun clear() = choose(null)

    companion object {
        private val SPIDER = minecraft("spider")
        val EFFECTS = mapOf(
            minecraft("creeper") to minecraft("creeper"),
            minecraft("spider") to SPIDER,
            minecraft("cave_spider") to SPIDER,
            minecraft("enderman") to minecraft("invert"),
        )
    }
}
