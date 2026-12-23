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

import de.bixilon.kutil.collections.CollectionUtil.synchronizedSetOf
import org.libreblock.data.accounts.Account
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.*
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.ForkJoinPool

/** Client-wide muted players and the account block list (ui/social-accessibility 1.9). */
class SocialManager(private val executor: Executor = ForkJoinPool.commonPool()) {
    val muted: MutableSet<UUID> = synchronizedSetOf()

    /** The account block list as last fetched; only read in online mode. */
    @Volatile
    var accountBlocked: Set<UUID> = emptySet()

    /** Requests the block list of an account. Unset: LibreBlock has no request for it yet, so nobody is blocked. */
    @Volatile
    var fetch: ((Account) -> Set<UUID>)? = null
    private var latest: CompletableFuture<Unit> = CompletableFuture.completedFuture(Unit)

    /** Fetches in the background, one request at a time; nothing waits for it, and a failure keeps the old list. */
    @Synchronized
    fun refresh(account: Account) {
        val fetch = fetch ?: return
        latest = latest.thenApplyAsync({
            try {
                accountBlocked = fetch(account)
            } catch (error: Exception) {
                Log.log(LogMessageType.AUTHENTICATION, LogLevels.WARN) { "Failed to fetch the account block list: $error" }
            }
        }, executor)
    }

    fun isMuted(uuid: UUID) = uuid in muted

    /** Toggles [uuid] in the muted set and returns whether it is muted now. */
    fun toggleMute(uuid: UUID): Boolean {
        if (muted.remove(uuid)) return false
        muted += uuid
        return true
    }

    companion object {
        val CLIENT = SocialManager()
    }
}
