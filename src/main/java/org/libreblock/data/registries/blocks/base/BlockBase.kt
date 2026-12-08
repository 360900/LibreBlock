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

package org.libreblock.data.registries.blocks.base

import org.libreblock.data.registries.identified.ResourceLocation

/** Base properties of a block type, see `assets/libreblock/blocks/properties.json`. */
class BlockBase(
    val destroyTime: Float = 0.0f,
    val resistance: Float = 0.0f,
    val toolRequired: Boolean = false,
    val sound: StateRules<ResourceLocation?> = StateRules.of(STONE),
    val occludes: Boolean = true,
    val air: Boolean = false,
    val replaceable: Boolean = false,
    val light: StateRules<Int> = StateRules.of(0),
    val offset: RandomOffset? = null,
    val friction: Float = DEFAULT_FRICTION,
    val speed: Float = 1.0f,
    val jump: Float = 1.0f,
    val bounce: Float = 0.0f,
    val fallReduction: Float = 0.0f,
) {
    val unbreakable get() = destroyTime == UNBREAKABLE

    /** Break progress per tick for [speed], the player's dig speed against this block. */
    fun breakProgress(speed: Float, canHarvest: Boolean): Float {
        if (unbreakable) return 0.0f
        return speed / destroyTime / if (!toolRequired || canHarvest) 30 else 100
    }

    companion object {
        const val UNBREAKABLE = -1.0f
        const val DEFAULT_FRICTION = 0.6f
        val STONE = ResourceLocation("minecraft", "stone")
    }
}
