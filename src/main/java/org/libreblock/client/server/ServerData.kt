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

package org.libreblock.client.server

import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.address.AddressBuilder
import java.util.Base64

/** One server list entry (spec ui/multiplayer-realms section 1) with its status ping results (section 4). */
class ServerData(
    @Volatile var name: String,
    @Volatile var ip: String,
    val kind: Kinds = Kinds.OTHER,
) {
    @Volatile var icon: ByteArray? = null
    @Volatile var resourcePackPolicy = ResourcePackPolicy.PROMPT
    @Volatile var acceptedCodeOfConduct = 0

    /** Signs chat on this server although the chat option is off. */
    @Volatile var signChat = false

    @Volatile var state = ServerPingState.INITIAL
    @Volatile var motd: ChatComponent = ChatComponent.EMPTY
    @Volatile var status: ChatComponent = ChatComponent.EMPTY
    @Volatile var version: ChatComponent = ChatComponent.EMPTY
    @Volatile var protocol = PROTOCOL

    /** Whether [protocol] is what the server said, or was chosen for it, and not only this client's own. */
    @Volatile var protocolKnown = false
        private set
    @Volatile var ping = -1L
    @Volatile var players: List<ChatComponent> = emptyList()

    /** The online and maximum player count of the last status answer, when it gave one (ui/narration 41). */
    @Volatile var playerCount: Pair<Int, Int>? = null

    /** The last pinging sprite drawn. */
    @Volatile var pingSprite = FIRST_PING

    /** An answer of the old ping protocol keeps [pingSprite] and its tooltip until the rows are rebuilt. */
    @Volatile var iconPending = false

    val isLan get() = kind == Kinds.LAN
    val isRealm get() = kind == Kinds.REALM

    fun answered(protocol: Int) {
        this.protocol = protocol
        protocolKnown = true
    }

    fun toNbt(): Map<String, Any> = linkedMapOf<String, Any>().apply {
        put("name", name)
        put("ip", ip)
        icon?.let { put("icon", Base64.getEncoder().encodeToString(it)) }
        when (resourcePackPolicy) {
            ResourcePackPolicy.ENABLED -> put("acceptTextures", 1.toByte())
            ResourcePackPolicy.DISABLED -> put("acceptTextures", 0.toByte())
            ResourcePackPolicy.PROMPT -> Unit
        }
        if (acceptedCodeOfConduct != 0) put(CODE_OF_CONDUCT, acceptedCodeOfConduct)
        if (signChat) put(SIGN_CHAT, 1.toByte())
    }

    /** Copies the stored fields (name, address, icon, resource pack policy, accepted code of conduct and chat signing). */
    fun copyFrom(other: ServerData) {
        copyNameIconFrom(other)
        resourcePackPolicy = other.resourcePackPolicy
        acceptedCodeOfConduct = other.acceptedCodeOfConduct
        signChat = other.signChat
    }

    fun copyNameIconFrom(other: ServerData) {
        name = other.name
        ip = other.ip
        icon = other.icon
    }

    fun resetPing() {
        state = ServerPingState.INITIAL
        motd = ChatComponent.EMPTY
        status = ChatComponent.EMPTY
        players = emptyList()
        pingSprite = FIRST_PING
        iconPending = false
    }

    enum class Kinds { OTHER, LAN, REALM }

    enum class ResourcePackPolicy(val key: String, val accept: Boolean?) {
        ENABLED("manageServer.resourcePack.enabled", true),
        DISABLED("manageServer.resourcePack.disabled", false),
        PROMPT("manageServer.resourcePack.prompt", null),
        ;

        fun next() = entries[(ordinal + 1) % entries.size]

        companion object {
            fun of(accept: Boolean?) = when (accept) {
                true -> ENABLED
                false -> DISABLED
                null -> PROMPT
            }
        }
    }

    companion object {
        const val PROTOCOL = 778
        const val FIRST_PING = "server_list/ping_1"
        const val CODE_OF_CONDUCT = "acceptedCodeOfConduct"
        const val SIGN_CHAT = "libreblockSignChat"

        fun fromNbt(nbt: Map<String, Any>): ServerData {
            val server = ServerData(nbt["name"] as? String ?: "", nbt["ip"] as? String ?: "")
            server.icon = (nbt["icon"] as? String)?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
            server.resourcePackPolicy = when ((nbt["acceptTextures"] as? Number)?.toInt()) {
                null -> ResourcePackPolicy.PROMPT
                0 -> ResourcePackPolicy.DISABLED
                else -> ResourcePackPolicy.ENABLED
            }
            server.acceptedCodeOfConduct = (nbt[CODE_OF_CONDUCT] as? Number)?.toInt() ?: 0
            server.signChat = (nbt[SIGN_CHAT] as? Number)?.toInt()?.let { it != 0 } ?: false
            return server
        }

        /** Whether an add-server or direct-connect address can be submitted (section 3.2). */
        fun validAddress(text: String): Boolean {
            val parsed = runCatching { AddressBuilder.parse(text) }.getOrNull() ?: return false
            if (parsed.host.isEmpty() || parsed.port !in 0..65535) return false
            return AddressBuilder.ascii(parsed.host).isNotEmpty()
        }

        /** 32-bit UTF-16 hash of a code of conduct text (section 7.3). */
        fun codeOfConductHash(text: String): Int {
            var hash = 0
            for (char in text) hash = 31 * hash + char.code
            return hash
        }
    }
}
