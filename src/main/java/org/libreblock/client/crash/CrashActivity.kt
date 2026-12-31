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

package org.libreblock.client.crash

import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import org.libreblock.client.Client
import org.libreblock.client.ClientStates
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.singleplayer.SingleplayerSessions

/** What the client did when it crashed, in words for its player. No translations: nothing can be relied on then. */
enum class CrashActivity(val sentence: String) {
    STARTING("LibreBlock crashed while starting."),
    LIBRARY("LibreBlock could not start, because one of its libraries did not load."),
    MENU("LibreBlock crashed while showing the menu."),
    PACKS("LibreBlock crashed while loading resource packs."),
    LOADING_WORLD("LibreBlock crashed while loading a world."),
    JOINING("LibreBlock crashed while joining a game."),
    JOINING_SERVER("LibreBlock crashed while joining a server."),
    WORLD("LibreBlock crashed while you were playing in a world."),
    SERVER("LibreBlock crashed while you were playing on a server."),
    LEAVING("LibreBlock crashed while leaving the game."),
    CLOSING("LibreBlock crashed while closing."),
    UNKNOWN("LibreBlock crashed."),
    ;

    companion object {
        const val MEMORY = "It ran out of memory."
        private const val MAX_CAUSES = 32

        /** [local]: a world of this computer; null without a session. */
        fun of(state: ClientStates?, session: PlaySessionStates?, local: Boolean?, reloading: Boolean) = when (state) {
            null, ClientStates.BOOTING -> STARTING
            ClientStates.TITLE -> if (reloading) PACKS else MENU
            ClientStates.CONNECTING -> joining(local)
            ClientStates.PLAYING -> when {
                session != PlaySessionStates.PLAYING && session != PlaySessionStates.DEAD -> joining(local)
                reloading -> PACKS
                local == false -> SERVER
                else -> WORLD
            }
            ClientStates.DISCONNECTED -> LEAVING
            ClientStates.QUITTING -> CLOSING
        }

        private fun joining(local: Boolean?) = when (local) {
            null -> JOINING
            true -> LOADING_WORLD
            false -> JOINING_SERVER
        }

        fun of(client: Client?, reloading: Boolean): CrashActivity = catchAll {
            val session = client?.session
            of(client?.state, session?.state, session?.let(::local), reloading)
        } ?: UNKNOWN

        private fun local(session: PlaySession) = session.connection !is NetworkConnection || SingleplayerSessions.manager(session) != null

        fun memory(error: Throwable?): Boolean {
            var cause = error
            repeat(MAX_CAUSES) {
                if (cause is OutOfMemoryError) return true
                cause = cause?.cause ?: return false
            }
            return false
        }
    }
}
