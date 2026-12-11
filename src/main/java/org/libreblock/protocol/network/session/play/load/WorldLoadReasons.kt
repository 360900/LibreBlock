/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.network.session.play.load

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

/** Why the world loading screen opened, selecting its background (spec ui/title-loading, statement 23). */
enum class WorldLoadReasons {
    NETHER_PORTAL,
    END_PORTAL,
    OTHER,
    ;

    companion object {
        val NETHER = minecraft("the_nether")
        val END = minecraft("the_end")

        fun respawn(dead: Boolean, previous: ResourceLocation?, next: ResourceLocation?) = when {
            dead -> OTHER
            previous == NETHER || next == NETHER -> NETHER_PORTAL
            previous == END || next == END -> END_PORTAL
            else -> OTHER
        }
    }
}
