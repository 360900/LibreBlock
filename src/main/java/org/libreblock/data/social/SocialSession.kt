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

package org.libreblock.data.social

import org.libreblock.data.accounts.Account
import org.libreblock.singleplayer.SingleplayerManager
import java.util.*

/** Players discovered during one session for the social interactions list (ui/social-accessibility 1.3). */
class SocialSession(
    val manager: SocialManager = SocialManager.CLIENT,
    private val online: () -> Boolean = { false },
    private val hosted: () -> SingleplayerManager? = { null },
) {
    /** The block list was asked for since online mode started; a hosted world keeps this over the relaunches of publishing. */
    @Volatile
    private var asked = false
        get() = hosted()?.blockListAsked ?: field
        set(value) {
            val hosted = hosted()
            if (hosted != null) hosted.blockListAsked = value else field = value
        }

    /** Remote player entities added to the world during the session. */
    val seen: MutableMap<UUID, String> = Collections.synchronizedMap(LinkedHashMap())

    /** Senders of signed chat messages, newest first. */
    private val senders = ArrayDeque<Pair<UUID, String>>()

    fun messageSenders(): List<Pair<UUID, String>> = synchronized(senders) { senders.toList() }

    /** Publishing restarts the client's online social state. */
    fun restart() {
        seen.clear()
        synchronized(senders) { senders.clear() }
    }

    fun signedMessage(uuid: UUID, name: String) = synchronized(senders) {
        senders.addFirst(Pair(uuid, name))
        while (senders.size > MAX_MESSAGES) senders.removeLast()
    }

    /** Asks for the block list of [account], once per online mode unless [again]; only called while chat is signed. */
    fun requestBlocked(account: Account, again: Boolean = false) {
        if (!online() || (asked && !again)) return
        asked = true
        manager.refresh(account)
    }

    /** The account block list, read only in online mode. */
    fun isAccountBlocked(uuid: UUID) = online() && uuid in manager.accountBlocked

    companion object {
        const val MAX_MESSAGES = 1024
    }
}
