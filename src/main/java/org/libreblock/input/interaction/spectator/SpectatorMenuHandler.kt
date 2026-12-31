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

package org.libreblock.input.interaction.spectator

import de.bixilon.kutil.collections.CollectionUtil.toSynchronizedMap
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.input.interaction.InteractionManager
import org.libreblock.protocol.packets.c2s.play.entity.EntitySpectateC2SP
import java.util.*

/** Feeds the session's keys, wheel and lists to the spectator menu (spec ui/spectator-menu). */
class SpectatorMenuHandler(interactions: InteractionManager) {
    private val session = interactions.session

    /** Kept by the renderer across sessions (statement 2). */
    var menu = SpectatorMenu()
    var clock: () -> Long = { System.nanoTime() / 1_000_000 }

    /** The input test of statement 2a: the local player's own player-list entry, looked up once per local player, is spectator. */
    val active: Boolean
        get() = session.player.listGamemode == Gamemodes.SPECTATOR

    /** The display test: the local game mode, never the player-list entry's. */
    val displayed: Boolean
        get() = session.player.localGamemode == Gamemodes.SPECTATOR

    /** Hotbar key [slot] (statement 3); false when the key selects an inventory slot instead. */
    fun hotbarKey(slot: Int): Boolean {
        if (!active) return false
        menu.hotbarKey(slot, clock(), ::root, ::teleport)
        return true
    }

    /** Statement 4. */
    fun spectatorKey() {
        if (active) menu.spectatorKey(clock(), ::root, ::teleport)
    }

    /** Statement 8: false when there is no menu to move. */
    fun scroll(wheel: Int) = menu.scroll(wheel, clock(), ::teleport)

    fun root(): SpectatorMenu.Category {
        val entries = session.tabList.exclusive { session.tabList.uuid.map { (uuid, player) -> SpectatorMenu.PlayerEntry(uuid, player) } }
        return SpectatorMenu.root(entries, session.scoreboard.teams.toSynchronizedMap().values)
    }

    private fun teleport(uuid: UUID) = session.connection.send(EntitySpectateC2SP(uuid))
}
