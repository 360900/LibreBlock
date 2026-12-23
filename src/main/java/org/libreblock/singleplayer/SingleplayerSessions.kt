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

package org.libreblock.singleplayer

import org.libreblock.protocol.network.session.play.PlaySession
import java.util.Collections
import java.util.WeakHashMap

object SingleplayerSessions {
    private val managers = Collections.synchronizedMap(WeakHashMap<PlaySession, SingleplayerManager>())

    fun attach(session: PlaySession, manager: SingleplayerManager) {
        managers[session] = manager
    }

    fun detach(session: PlaySession) {
        managers -= session
    }

    fun manager(session: PlaySession): SingleplayerManager? = managers[session]

    /** Spec ui/lan-host statement 3a: on a multiplayer server when not on a hosted world, or the hosted world is published. */
    fun multiplayer(session: PlaySession) = manager(session)?.published != false

    /** The client's online mode: on every server, and on a hosted world from the first attempt to publish it. */
    fun online(session: PlaySession) = manager(session)?.socialOnline != false

    /** The game really pauses only on an unpublished hosted world (statement 3a). */
    fun pausable(session: PlaySession) = !multiplayer(session)
}
