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

import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.display.DisplayEntity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.scoreboard.ScoreboardManager
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic

object EntityOutline {
    const val WHITE = 0xFFFFFF

    /**
     * Opaque ARGB outline colour of a glowing entity (a display's glow colour override, else its team colour, white without one), 0 when the entity does not glow.
     */
    fun color(glowing: Boolean, team: Team?, override: Int = -1): Int {
        if (!glowing) return 0
        val rgb = if (override != -1) override else team?.formatting?.color?.rgb ?: WHITE
        return 0xFF000000.toInt() or (rgb and 0xFFFFFF)
    }

    fun color(entity: Entity, scoreboard: ScoreboardManager, localSpectator: Boolean = false, outlinesKeyHeld: Boolean = false): Int {
        val glowing = EntityRenderLogic.appearsGlowing(entity.hasGlowingEffect, entity is PlayerEntity, localSpectator, outlinesKeyHeld)
        if (!glowing) return 0
        val team = if (entity is PlayerEntity) entity.additional.team ?: scoreboard.getTeam(entity.additional.name) else entity.uuid?.let { scoreboard.getTeam(it.toString()) }
        return color(true, team, (entity as? DisplayEntity)?.glowColorOverride ?: -1)
    }
}
