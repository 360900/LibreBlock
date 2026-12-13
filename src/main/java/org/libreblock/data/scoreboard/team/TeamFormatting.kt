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

import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.RGBColor

data class TeamFormatting(
    var name: ChatComponent,
    var prefix: ChatComponent? = null,
    var suffix: ChatComponent? = null,
    var color: RGBColor? = null,
) {

    /** One text of prefix, name and suffix, in the team colour where a part sets none (other/gaps-10 statement 26.2). */
    fun decorate(name: ChatComponent): ChatComponent {
        val displayName = BaseComponent()
        prefix?.let { displayName += it.copy() }
        displayName += name.copy()
        suffix?.let { displayName += it.copy() }
        color?.let { displayName.setFallbackColor(it) }
        return displayName
    }
}
