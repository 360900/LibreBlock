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

/**
 * The account property set the title screen reads, see spec `other/gaps-5` statement 33: the servers-allowed flag and the banned scopes,
 * each with whether it carries an expiry time.
 */
data class AccountProperties(
    val serversAllowed: Boolean,
    val bans: Map<String, Ban> = emptyMap(),
) {
    data class Ban(val expires: Boolean)

    companion object {
        const val MULTIPLAYER = "MULTIPLAYER"
        const val FORCED_NAME_CHANGE = "FORCED_NAME_CHANGE"

        /** LibreBlock's offline property set, also used without an account service: servers are allowed and nothing is banned. */
        val OFFLINE = AccountProperties(serversAllowed = true)

        /** Decodes the player attributes reply, keeping whether each ban carries an expiry. */
        fun of(reply: Map<String, Any?>): AccountProperties {
            val server = (reply["privileges"] as? Map<*, *>)?.get("multiplayerServer") as? Map<*, *>
            val scopes = (reply["banStatus"] as? Map<*, *>)?.get("bannedScopes") as? Map<*, *>
            val bans = scopes?.entries?.associate { (scope, ban) ->
                val expires = (ban as? Map<*, *>)?.get("expires")
                scope.toString() to Ban(expires != null)
            }
            return AccountProperties((server?.get("enabled") ?: server?.get("enable")) == true, bans ?: emptyMap())
        }
    }
}

/** Whether the title screen allows multiplayer (other/gaps-5 statements 34 and 36). */
object MultiplayerGate {
    const val DISABLED = "title.multiplayer.disabled"
    const val BANNED_NAME = "title.multiplayer.disabled.banned.name"
    const val BANNED_TEMPORARY = "title.multiplayer.disabled.banned.temporary"
    const val BANNED_PERMANENT = "title.multiplayer.disabled.banned.permanent"

    /** The translation key of the disabled button's tooltip, or null when multiplayer is allowed; [disabled] is the launch flag. */
    fun tooltip(disabled: Boolean, properties: AccountProperties, nameBan: Boolean): String? {
        val ban = properties.bans[AccountProperties.MULTIPLAYER]
        return when {
            nameBan -> BANNED_NAME
            ban != null -> if (ban.expires) BANNED_TEMPORARY else BANNED_PERMANENT
            disabled || !properties.serversAllowed -> DISABLED
            else -> null
        }
    }
}
