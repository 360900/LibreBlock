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

package org.libreblock.gui.rendering.entities.easteregg

import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.Avatar
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.SkinParts

object EntityEasterEggs {
    const val FLIP_ENABLED = true

    /** Behavior 11: a player uses its game profile name, any other living entity the first 11 characters of its custom name; avatars need the cape shown. */
    fun Entity.isFlipped(): Boolean {
        if (!FLIP_ENABLED || this !is LivingEntity) return false
        val player = this is PlayerEntity
        return isUpsideDown(player, flipName(player, (this as? PlayerEntity)?.additional?.name, customName?.message), this is Avatar, this is Avatar && SkinParts.CAPE in skinParts)
    }

    /** The name compared: a player's game profile name, every other entity's custom name. */
    fun flipName(player: Boolean, profile: String?, custom: String?) = if (player) profile else custom

    fun isUpsideDown(player: Boolean, name: String?, avatar: Boolean, cape: Boolean): Boolean {
        val compared = if (player) name else name?.take(11)
        if (compared != "Dinnerbone" && compared != "Grumm") return false
        return !avatar || cape
    }

    fun isFlipName(name: String?) = name == "Dinnerbone" || name == "Grumm"
}
