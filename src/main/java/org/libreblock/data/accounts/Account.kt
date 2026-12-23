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

package org.libreblock.data.accounts

import com.fasterxml.jackson.annotation.JacksonInject
import com.fasterxml.jackson.annotation.JsonIgnore
import de.bixilon.kutil.collections.CollectionUtil.synchronizedMapOf
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.libreblock.config.profile.profiles.eros.server.entries.AbstractServer
import org.libreblock.config.profile.storage.ProfileStorage
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*
import kotlin.time.Instant

abstract class Account(
    val username: String,
    @JacksonInject storage: ProfileStorage?,
) {
    abstract val id: String
    abstract val type: ResourceLocation
    abstract val properties: PlayerProperties?
    @get:JsonIgnore @set:JsonIgnore open var state: AccountStates by observed(AccountStates.UNCHECKED)
    @get:JsonIgnore open var error: Throwable? by observed(null)
    abstract val uuid: UUID
    @get:JsonIgnore var storage = storage


    @get:JsonIgnore abstract val capabilities: Set<AccountCapabilities>

    /** The account's profanity filter flag: false offline or when unset (protocol/cookies-transfers-links 6.1). */
    @get:JsonIgnore open val textFiltering: Boolean get() = false

    @Transient
    @get:JsonIgnore
    val sessions: MutableMap<AbstractServer, PlaySession> = synchronizedMapOf()

    /** Joins the session service with the cached token; never refreshes or checks first, so login does not wait on the account service. */
    abstract fun join(serverId: String)

    /** When the cached session token runs out, null for an account without one. */
    @get:JsonIgnore open val sessionExpires: Instant? get() = null

    /** Renews the session token with the stored credentials, without asking the player; true when the account has a working token afterwards. */
    open fun refreshSession(): Boolean = false

    abstract fun logout()
    abstract fun check(latch: AbstractLatch?)

    @Synchronized
    open fun tryCheck(latch: AbstractLatch?) {
        if (state == AccountStates.CHECKING || state == AccountStates.REFRESHING) {
            // already checking
            return
        }
        if (state == AccountStates.WORKING) {
            // Nothing to do
            return
        }
        check(latch)
    }

    fun save() {
        storage?.invalidate()
    }

    /** The account services' profile key response, null when the services return nothing. */
    open fun fetchKey(): Map<String, Any>? = null

    /** The account property set; an account without account services has the offline one (other/gaps-5 statement 35). */
    open fun fetchProperties(): AccountProperties = AccountProperties.OFFLINE

    /** The players the account blocked, none without account services. */
    open fun fetchBlockList(): Set<UUID> = emptySet()

    /** The actions the account profile reply lists, none without account services (other/gaps-5 statement 37). */
    open fun fetchProfileActions(): Set<String> = emptySet()
}
