/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.data.scoreboard.team

import de.bixilon.kutil.collections.CollectionUtil.synchronizedSetOf
import org.libreblock.data.scoreboard.NameTagVisibilities
import org.libreblock.data.scoreboard.TeamCollisionRules
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBColor

data class Team(
    val name: String,
    @field:Volatile var formatting: TeamFormatting = TeamFormatting(TextComponent(name)),
    var friendlyFire: Boolean = true,
    val visibility: TeamVisibility = TeamVisibility(),
    var collisions: TeamCollisionRules = TeamCollisionRules.ALWAYS,
    val members: MutableSet<String> = synchronizedSetOf(),
) {
    override fun toString(): String {
        return name
    }

    /** The parameters of team methods 0 and 2 (other/gaps-7 statement 7). */
    fun update(displayName: ChatComponent, prefix: ChatComponent, suffix: ChatComponent, color: RGBColor?, friendlyFire: Boolean, seeInvisibles: Boolean, nameTag: NameTagVisibilities, collisions: TeamCollisionRules) {
        formatting = formatting.copy(name = displayName, prefix = prefix, suffix = suffix, color = color)
        visibility.invisibleTeam = seeInvisibles; visibility.name = nameTag
        this.friendlyFire = friendlyFire
        this.collisions = collisions
    }

    fun canSee(other: Team?): Boolean {
        // TODO
        if (other == null) return false
        if (other.name == this.name && visibility.invisibleTeam) return true


        return false
    }
}
