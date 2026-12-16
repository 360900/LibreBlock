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

package org.libreblock.data.entities.entities.player.local

import org.libreblock.client.ClientOptions
import org.libreblock.data.accounts.Account
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.concurrent.CompletableFuture

/** A connection's view of the profile key pair: its pending preparation (spec protocol/secure-chat statements 5 to 7). */
class SignatureKeyManagement(
    val session: PlaySession,
    val account: Account,
) {
    var manager: ProfileKeyManager? = null
        get() = field ?: if (ClientOptions.offlineDeveloperMode || session.profiles.session.signature.disableKeys) null else ProfileKeyManager.of(account).also { field = it }
    private var pending: CompletableFuture<PlayerPrivateKey?>? = null

    val key: PlayerPrivateKey? get() = manager?.pair

    fun prepare() = manager?.prepare()

    fun startPending(pending: CompletableFuture<PlayerPrivateKey?>? = prepare()): CompletableFuture<PlayerPrivateKey?>? {
        this.pending = pending
        return pending
    }

    /** Refreshes when due (only with a local chat session), then consumes a finished pending result. */
    @Synchronized
    fun tick(session: Boolean): PlayerPrivateKey? {
        val manager = manager ?: return null
        if (session && manager.refreshDue()) pending = manager.prepare()
        val pending = pending?.takeIf { it.isDone } ?: return null
        this.pending = null
        return pending.getNow(null)
    }
}
