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
import org.libreblock.client.ClientOptions
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.AccountAccess
import org.libreblock.data.accounts.AccountCapabilities
import org.libreblock.util.account.microsoft.minecraft.MinecraftAPIException
import org.libreblock.util.http.exceptions.HTTPException
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.*
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

/** Client-wide muted players and the account block list (ui/social-accessibility 1.9). */
class SocialManager(private val executor: Executor = AccountAccess.EXECUTOR) {
    val muted: MutableSet<UUID> = synchronizedSetOf()

    /** The block list of the account in use as last fetched; only read in online mode. */
    @Volatile
    var accountBlocked: Set<UUID> = emptySet()

    /**
     * Requests the block list of an account; it has to time out, later requests wait behind it.
     * Set at program start only; unset, as in tests, nothing is asked and nobody is blocked.
     */
    @Volatile
    var fetch: ((Account) -> Set<UUID>)? = null
    private var latest: CompletableFuture<Unit> = CompletableFuture.completedFuture(Unit)
    private var owner: UUID? = null

    /** Counts account switches: a reply from before the last one is thrown away. */
    private var generation = 0

    /** Makes [account] the one in use; the list of another account is dropped at once. */
    @Synchronized
    fun use(account: Account?) {
        if (account?.uuid == owner) return
        owner = account?.uuid
        generation++
        accountBlocked = emptySet()
    }

    @Synchronized
    private fun current(generation: Int) = generation == this.generation

    @Synchronized
    private fun apply(generation: Int, blocked: Set<UUID>) {
        if (generation == this.generation) accountBlocked = blocked
    }

    /** Fetches in the background, one request at a time; nothing waits for it, and a failure keeps the old list. Never asks for an offline account. */
    @Synchronized
    fun refresh(account: Account) {
        use(account)
        val fetch = fetch ?: return
        if (ClientOptions.offlineDeveloperMode || AccountCapabilities.ENCRYPTION !in account.capabilities) return
        val generation = generation
        latest = latest.thenApplyAsync({
            if (!current(generation)) return@thenApplyAsync
            try {
                apply(generation, fetch(account))
            } catch (error: Throwable) {
                Log.log(LogMessageType.AUTHENTICATION, LogLevels.WARN) { "Could not fetch the account's block list (${reason(error)})" }
            }
        }, executor)
    }

    /** Only the status or the kind of error: messages may quote the reply, a header or an id. */
    private fun reason(error: Throwable) = when (error) {
        is MinecraftAPIException -> "status ${error.errorCode}"
        is HTTPException -> "status ${error.statusCode}"
        else -> error::class.java.simpleName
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
