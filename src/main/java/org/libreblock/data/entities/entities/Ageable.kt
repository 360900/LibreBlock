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

/** A mob the golden dandelion step reaches (entity/interaction-results 26.2): baby and age-locked flags and the client-local cooldown. */
interface Ageable {
    val isBaby: Boolean
    var ageLocked: Boolean

    /** Ticks until a golden dandelion toggles the age lock again, client-local (other/gaps-5 statement 17.2). */
    var dandelionCooldown: Int

    fun tickDandelion() {
        if (dandelionCooldown > 0) dandelionCooldown--
    }
}
