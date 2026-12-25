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

package org.libreblock.data.accounts

import org.libreblock.client.ClientOptions
import java.util.*
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/**
 * The account property set and profile reply of one account, each requested once on a background thread and never again,
 * see spec `other/gaps-5`. A failed or late request counts as the offline reply.
 * LibreBlock deviation: unlike the spec, LibreBlock never waits for a reply; without one multiplayer is allowed and nothing is banned.
 */
class AccountAccess(
    properties: () -> AccountProperties,
    actions: () -> Set<String>,
    executor: Executor = EXECUTOR,
    timeout: Long = TIMEOUT,
) {
    private val properties = CompletableFuture.supplyAsync({ properties() }, executor).completeOnTimeout(AccountProperties.OFFLINE, timeout, TimeUnit.MILLISECONDS).exceptionally { AccountProperties.OFFLINE }
    private val actions = CompletableFuture.supplyAsync({ actions() }, executor).completeOnTimeout(emptySet(), timeout, TimeUnit.MILLISECONDS).exceptionally { emptySet() }

    /** The property set of the reply, the offline one before it. */
    val current: AccountProperties get() = properties.getNow(AccountProperties.OFFLINE)

    /** There is no name ban before the reply or with an empty one. */
    val nameBan: Boolean get() = AccountProperties.FORCED_NAME_CHANGE in actions.getNow(emptySet())

    /** Waits for both replies. */
    fun await() {
        properties.join()
        actions.join()
    }

    /** The tooltip key of the title screen's disabled Multiplayer button, null when it is active. */
    fun tooltip(disabled: Boolean = ClientOptions.disableMultiplayer) = MultiplayerGate.tooltip(disabled, current, nameBan)

    companion object {
        const val TIMEOUT = 10_000L

        /** Requests to the account services: never on the common pool, whose only worker on two processors the render thread needs for textures. */
        val EXECUTOR = Executor { Thread(it, "AccountAccess").apply { isDaemon = true }.start() }
        private val CACHE: MutableMap<Account, AccountAccess> = Collections.synchronizedMap(WeakHashMap())

        /** No account service is contacted. */
        val OFFLINE = AccountAccess({ AccountProperties.OFFLINE }, { emptySet() }, { it.run() })

        /** The replies of [account], requested by the first call: at the client's start for the selected account. */
        fun of(account: Account?, offline: Boolean = ClientOptions.offlineDeveloperMode): AccountAccess {
            if (account == null || offline) return OFFLINE
            return CACHE.getOrPut(account) { AccountAccess(account::fetchProperties, account::fetchProfileActions) }
        }
    }
}
