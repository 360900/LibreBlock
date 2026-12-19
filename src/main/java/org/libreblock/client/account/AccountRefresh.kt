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

package org.libreblock.client.account

import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.AccountStates
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Keeps the watched account's session token fresh on a background thread, so the session join at login can use the cached token without waiting on the account service.
 * The token is renewed when the account is watched (loaded or selected) and it runs out within [margin], and again [margin] before every expiry; an offline attempt is retried after [retry].
 */
class AccountRefresh(
    private val executor: ScheduledExecutorService = EXECUTOR,
    private val margin: Duration = 10.minutes,
    private val retry: Duration = 5.minutes,
    private val now: () -> Instant = { Clock.System.now() },
) {
    private val lock = Any()
    private var watched: Account? = null
    private var pending: ScheduledFuture<*>? = null
    private val running = HashSet<Account>()

    /** Watches [account] instead of the previous one, null to stop. */
    fun watch(account: Account?) {
        synchronized(lock) {
            if (account === watched) return
            pending?.cancel(false)
            pending = null
            watched = account
            schedule(account)
        }
    }

    /** Renews [account]'s token now regardless of its expiry, then calls [done] with the outcome on the refresh thread; false and no call while a refresh of it is already running. */
    fun refreshNow(account: Account, done: (Boolean) -> Unit): Boolean {
        synchronized(lock) {
            if (!running.add(account)) return false
        }
        executor.execute {
            val working = refresh(account)
            synchronized(lock) {
                if (account === watched) {
                    pending?.cancel(false)
                    pending = null
                    schedule(account, working)
                }
            }
            done(working)
        }
        return true
    }

    /** Stops watching; a refresh already running finishes. */
    fun stop() = watch(null)

    /** The caller has already claimed [account] in [running]; this releases it. */
    private fun refresh(account: Account): Boolean {
        try {
            return account.refreshSession()
        } catch (error: Exception) {
            Log.log(LogMessageType.AUTHENTICATION, LogLevels.WARN) { "Could not refresh account $account: $error" }
            return false
        } finally {
            synchronized(lock) { running -= account }
        }
    }

    /** Holding [lock]; [refreshed] is the outcome of the refresh just made, null before the first. */
    private fun schedule(account: Account?, refreshed: Boolean? = null) {
        account ?: return
        val delay = when {
            refreshed != false -> ((account.sessionExpires ?: return) - margin - now()).coerceAtLeast(if (refreshed == true) retry else Duration.ZERO)
            account.state == AccountStates.OFFLINE -> retry
            else -> return
        }
        pending = executor.schedule({ background(account) }, delay.inWholeMilliseconds, TimeUnit.MILLISECONDS)
    }

    private fun background(account: Account) {
        synchronized(lock) {
            if (account !== watched || !running.add(account)) return
        }
        val working = refresh(account)
        synchronized(lock) {
            if (account === watched) schedule(account, working)
        }
    }

    companion object {
        private val EXECUTOR: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { Thread(it, "Account refresh").apply { isDaemon = true } }

        val DEFAULT = AccountRefresh()
    }
}
