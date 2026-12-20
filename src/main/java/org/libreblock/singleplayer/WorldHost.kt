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

package org.libreblock.singleplayer

import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.world.difficulty.Difficulties

/** The values the client reads from and hands to the host of a hosted world. */
interface WorldHost {
    val hostName: String
    val published: Boolean
    val publishedPort: Int?
    val defaultGameMode: Gamemodes
    val allowCommands: Boolean
    val commandAccess: Boolean
    val forcedGameMode: Boolean
    val demo: Boolean get() = false

    /** The host player changes the difficulty whatever its permission level, so the host sets it. */
    fun setDifficulty(difficulty: Difficulties)
    fun setAllowCommands(allow: Boolean)

    /** True when the host confirmed [forced]. */
    fun setForcedGameMode(forced: Boolean): Boolean
    fun setDefaultGameMode(mode: Gamemodes)
    fun setPersonalGameMode(mode: Gamemodes)
    fun setCommandAccess(access: Boolean)

    /** Reads [commandAccess] and [forcedGameMode] from the host anew, each read bounded; a value that cannot be read stays as it was. */
    fun refresh() = Unit
}
