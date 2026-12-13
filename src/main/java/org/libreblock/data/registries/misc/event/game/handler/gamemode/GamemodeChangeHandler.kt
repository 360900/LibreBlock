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

package org.libreblock.data.registries.misc.event.game.handler.gamemode

import org.libreblock.client.Client
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.WorldOptionsScreen
import org.libreblock.protocol.packets.s2c.play.GameEventS2CP
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.game.GameEventHandler
import org.libreblock.protocol.network.session.play.PlaySession

/** Game event 3 (other/gaps-7 statement 32); an open world options screen hears of it (spec ui/lan-host statement 28). */
object GamemodeChangeHandler : GameEventHandler {
    override val identifier = minecraft("gamemode_change")

    override fun handle(data: Float, session: PlaySession) {
        val previous = session.player.additional.gamemode
        val next = Gamemodes.VALUES.getOrNull(GameEventS2CP.rounded(data)) ?: Gamemodes.SURVIVAL
        if (previous != next) session.player.previousGamemode = previous
        session.player.additional.gamemode = next
        session.player.abilities = next.rewrite(session.player.abilities)
        Client.active?.openScreen { WorldOptionsScreen.personalGameModeChanged(it, next) }
    }
}
