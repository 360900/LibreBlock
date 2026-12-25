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

package org.libreblock.data.accounts.types.microsoft

import com.fasterxml.jackson.annotation.JacksonInject
import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonProperty
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.AbstractLatch.Companion.child
import org.libreblock.config.profile.profiles.account.AccountProfileManager
import org.libreblock.config.profile.storage.ProfileStorage
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.AccountCapabilities
import org.libreblock.data.accounts.AccountStates
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.util.account.AccountUtil
import org.libreblock.util.account.microsoft.MicrosoftAPIException
import org.libreblock.util.account.microsoft.MicrosoftOAuthUtils
import org.libreblock.util.account.microsoft.minecraft.MinecraftAPIException
import org.libreblock.util.account.microsoft.xbox.XboxAPIException
import org.libreblock.util.account.minecraft.MinecraftTokens
import org.libreblock.util.http.exceptions.HTTPException
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.logging.LogSecrets
import java.io.IOException
import java.util.*
import kotlin.time.Clock
import kotlin.time.Instant

class MicrosoftAccount(
    override val uuid: UUID,
    @JacksonInject storage: ProfileStorage?,
    username: String,
    @field:JsonProperty private var msa: MicrosoftTokens,
    @field:JsonProperty @Volatile private var minecraft: MinecraftTokens,
    override val properties: PlayerProperties?,
) : Account(username, storage) {
    override val id: String = uuid.toString()
    override val type = identifier

    override val capabilities = AccountCapabilities.set(AccountCapabilities.SKIN, AccountCapabilities.ENCRYPTION)

    init {
        LogSecrets.add(uuid)
    }

    /** Not synchronized: a running check or refresh holds the account's lock while it waits on the account service. */
    override fun join(serverId: String) = AccountUtil.joinMojangServer(minecraft.accessToken, uuid, serverId)

    @get:JsonIgnore override val sessionExpires: Instant get() = minecraft.expires

    @Synchronized
    override fun refreshSession(): Boolean {
        try {
            error = null
            refreshMinecraftToken(null)
            state = AccountStates.WORKING
            return true
        } catch (exception: Exception) {
            Log.log(LogMessageType.AUTHENTICATION, LogLevels.VERBOSE) { exception }
            if (!isRejection(exception)) {
                // Unreachable or failing on its side: the account is kept and the refresh tried again later.
                Log.log(LogMessageType.AUTHENTICATION, LogLevels.INFO) { "Could not refresh account ($this), the account service is unreachable or failing: $exception" }
                state = AccountStates.OFFLINE
                return false
            }
            Log.log(LogMessageType.AUTHENTICATION, LogLevels.INFO) { "Could not refresh account ($this), it has to sign in again" }
            error = exception
            state = AccountStates.EXPIRED
        }
        return false
    }

    override fun logout() = Unit

    @Synchronized
    override fun check(latch: AbstractLatch?) {
        val innerLatch = latch?.child(1)
        try {
            this.error = null
            checkMinecraftToken(innerLatch)
            innerLatch?.dec()
            state = AccountStates.WORKING
        } catch (exception: IOException) {
            innerLatch?.count = 0
            Log.log(LogMessageType.AUTHENTICATION, LogLevels.INFO) { "Could not check account ($this), we are probably offline" }
            Log.log(LogMessageType.AUTHENTICATION, LogLevels.VERBOSE) { exception }
            this.state = AccountStates.OFFLINE
        } catch (exception: Throwable) {
            innerLatch?.count = 0
            this.error = exception
            this.state = AccountStates.ERRORED
            Log.log(LogMessageType.AUTHENTICATION, LogLevels.VERBOSE) { exception }
            throw exception
        }
    }

    override fun tryCheck(latch: AbstractLatch?) {
        if (state == AccountStates.CHECKING || state == AccountStates.REFRESHING) {
            // already checking
            return
        }
        if (minecraft.expires >= Clock.System.now()) {
            return check(latch)
        }
        if (state == AccountStates.WORKING) {
            // Nothing to do
            return
        }
        check(latch)
    }

    private fun refreshMicrosoftToken(latch: AbstractLatch?) {
        state = AccountStates.REFRESHING
        latch?.inc()
        msa = MicrosoftOAuthUtils.refreshToken(msa).saveTokens()
        latch?.dec()
    }

    private fun refreshMinecraftToken(latch: AbstractLatch?) {
        state = AccountStates.REFRESHING
        val time = Clock.System.now()
        if (time >= msa.expires) {
            // token expired
            refreshMicrosoftToken(latch)
        }

        try {
            fetchMinecraftToken(latch)
        } catch (exception: Throwable) {
            Log.log(LogMessageType.AUTHENTICATION, LogLevels.VERBOSE) { exception }
            // The Microsoft token may have been revoked before it expired: renew it and try once more.
            refreshMicrosoftToken(latch)
            fetchMinecraftToken(latch)
        }
        save()
    }

    private fun fetchMinecraftToken(latch: AbstractLatch?) {
        latch?.let { it.count += 3 }
        val xboxLiveToken = MicrosoftOAuthUtils.getXboxLiveToken(msa)
        latch?.dec()
        val xstsToken = MicrosoftOAuthUtils.getXSTSToken(xboxLiveToken)
        latch?.dec()

        minecraft = MicrosoftOAuthUtils.getMinecraftBearerAccessToken(xboxLiveToken, xstsToken).saveTokens()
        latch?.dec()
    }

    private fun checkMinecraftToken(latch: AbstractLatch?) {
        state = AccountStates.CHECKING
        val time = Clock.System.now()
        if (time >= minecraft.expires) {
            // token expired
            refreshMinecraftToken(latch)
        }

        try {
            if (AccountProfileManager.selected.alwaysFetchProfile) {
                latch?.inc()
                AccountUtil.fetchMinecraftProfile(minecraft)
                latch?.dec()
            }
            state = AccountStates.WORKING
        } catch (exception: Throwable) {
            refreshMinecraftToken(latch)
        }
    }

    override fun fetchKey() = AccountUtil.fetchPrivateKey(minecraft)

    override fun fetchProperties() = AccountUtil.fetchProperties(minecraft)

    override fun fetchBlockList() = AccountUtil.fetchBlockList(minecraft)

    override fun fetchProfileActions() = AccountUtil.fetchProfileActions(uuid)

    override fun toString(): String {
        return "MicrosoftAccount{$username}"
    }

    companion object : Identified {
        override val identifier = libreblock("microsoft_account")

        /** Whether [error] is the account service refusing the account's tokens, so it has to sign in again; network failures, server errors and rate limits are not. */
        fun isRejection(error: Throwable): Boolean {
            val status = when (error) {
                is MicrosoftAPIException -> error.errorCode
                is XboxAPIException -> error.errorCode
                is MinecraftAPIException -> error.errorCode
                is HTTPException -> error.statusCode
                else -> return false
            }
            return status in 400 until 500 && status != 408 && status != 429
        }
    }
}
