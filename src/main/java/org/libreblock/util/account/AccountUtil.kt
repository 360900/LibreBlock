/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.util.account

import de.bixilon.kutil.uuid.UUIDUtil.toUUID
import de.bixilon.kutil.uuid.UUIDUtil.trim
import org.libreblock.data.accounts.AccountProperties
import org.libreblock.util.account.microsoft.minecraft.MinecraftAPIException
import org.libreblock.util.account.microsoft.minecraft.MinecraftNotPurchasedError
import org.libreblock.util.account.microsoft.minecraft.MinecraftProfile
import org.libreblock.util.account.minecraft.MinecraftTokens
import org.libreblock.util.http.HTTP2.getJson
import org.libreblock.util.http.HTTP2.postJson
import org.libreblock.util.http.exceptions.AuthenticationException
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException
import java.time.Duration
import java.util.*

object AccountUtil {
    private const val GET_PROFILE_URL = "https://api.minecraftservices.com/minecraft/profile"
    private const val MOJANG_URL_JOIN = "https://sessionserver.mojang.com/session/minecraft/join"
    private const val CERTIFICATE_URL = "https://api.minecraftservices.com/player/certificates"
    private const val ATTRIBUTES_URL = "https://api.minecraftservices.com/player/attributes"
    private const val SERVICES_URL = "https://api.minecraftservices.com"
    private const val BLOCK_LIST_PATH = "/privacy/blocklist"
    private const val SESSION_PROFILE_URL = "https://sessionserver.mojang.com/session/minecraft/profile/"
    private const val SERVERS_UNAVAILABLE = "disconnect.loginFailedInfo.serversUnavailable"
    const val INVALID_SESSION = "disconnect.loginFailedInfo.invalidSession"
    private val CONNECT_TIMEOUT = Duration.ofSeconds(10)
    private val REPLY_TIMEOUT = Duration.ofSeconds(30)

    fun fetchMinecraftProfile(token: MinecraftTokens): MinecraftProfile {
        val response = GET_PROFILE_URL.getJson(mapOf(
            "Authorization" to "Bearer ${token.accessToken}",
        ))

        when (response.statusCode) {
            404 -> throw MinecraftNotPurchasedError()
            200 -> return Jackson.MAPPER.convertValue(response.body, MinecraftProfile::class.java)
            else -> throw MinecraftAPIException(response)
        }
    }

    fun joinMojangServer(accessToken: String, profile: UUID, serverId: String) {
        val response = try {
            mutableMapOf(
                "accessToken" to accessToken,
                "selectedProfile" to profile.trim(),
                "serverId" to serverId,
            ).postJson(MOJANG_URL_JOIN)
        } catch (error: IOException) {
            throw AuthenticationException(503, error.message)
        }


        if (response.statusCode != 204 && response.statusCode != 200) {
            throw MinecraftAPIException(response)
        }

        Log.log(LogMessageType.AUTHENTICATION, LogLevels.VERBOSE) { "Mojang server join successful (profile=$profile, serverId=$serverId)" }
    }

    /** The disconnect.loginFailedInfo reason key for a session join failure, null when the service's own message is shown. */
    fun loginFailureKey(error: Exception): String? = when (error) {
        is MinecraftAPIException -> {
            val api = error.error
            val values = listOfNotNull(api?.errorType, api?.error, api?.errorMessage, api?.developerMessage, error.message).joinToString(" ")
            when {
                error.errorCode >= 500 || "AuthenticationUnavailableException" in values -> SERVERS_UNAVAILABLE
                "InsufficientPrivilegesException" in values -> "disconnect.loginFailedInfo.insufficientPrivileges"
                "UserBannedException" in values || "UserMigratedException" in values || "banned" in values.lowercase() || "name change" in values.lowercase() -> "disconnect.loginFailedInfo.userBanned"
                "InvalidCredentialsException" in values || "ForbiddenOperationException" in values -> INVALID_SESSION
                else -> null
            }
        }

        is AuthenticationException -> when {
            error.statusCode >= 500 -> SERVERS_UNAVAILABLE
            error.statusCode == 401 -> INVALID_SESSION
            error.statusCode == 403 -> "disconnect.loginFailedInfo.insufficientPrivileges"
            else -> null
        }

        else -> null
    }

    fun fetchPrivateKey(token: MinecraftTokens): Map<String, Any>? {
        val response = emptyMap<String, Any>().postJson(CERTIFICATE_URL, mapOf(
            "Authorization" to "Bearer ${token.accessToken}",
        ))

        if (response.statusCode != 200) {
            throw MinecraftAPIException(response)
        }

        return response.body
    }

    /** The account property set (other/gaps-5 statement 33). */
    fun fetchProperties(token: MinecraftTokens): AccountProperties {
        val response = ATTRIBUTES_URL.getJson(mapOf(
            "Authorization" to "Bearer ${token.accessToken}",
        ))
        if (response.statusCode != 200) throw MinecraftAPIException(response)
        return AccountProperties.of(response.body ?: emptyMap())
    }

    /** The players the account blocked. An entry that is no uuid is skipped; [timeout] is for the whole request. */
    fun fetchBlockList(token: MinecraftTokens, services: String = SERVICES_URL, timeout: Duration = REPLY_TIMEOUT): Set<UUID> {
        val response = (services + BLOCK_LIST_PATH).getJson(mapOf(
            "Authorization" to "Bearer ${token.accessToken}",
        ), connectTimeout = CONNECT_TIMEOUT, timeout = timeout)
        if (response.statusCode == 204) return emptySet()
        if (response.statusCode != 200) throw MinecraftAPIException(response)
        val body = response.body ?: throw IOException("Empty block list reply")
        val profiles = body["blockedProfiles"] ?: return emptySet()
        if (profiles !is Collection<*>) throw IOException("Unreadable block list reply")
        return profiles.mapNotNullTo(HashSet()) {
            try {
                (it as? String)?.toUUID()
            } catch (_: Exception) {
                null
            }
        }
    }

    /** The actions of the account profile reply; an empty reply lists none (other/gaps-5 statement 37). */
    fun fetchProfileActions(profile: UUID): Set<String> {
        val response = (SESSION_PROFILE_URL + profile.trim()).getJson()
        if (response.statusCode != 200 && response.statusCode != 204) throw MinecraftAPIException(response)
        return (response.body?.get("profileActions") as? Collection<*>)?.map { it.toString() }?.toSet() ?: emptySet()
    }
}
