/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.network.session.play

import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.packets.s2c.common.ServerLinksS2CP
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.net.URI

data class ServerLink(
    val label: ServerLinksS2CP.Label,
    val uri: URI,
) {
    val type: Int? get() = (label as? ServerLinksS2CP.Label.BuiltIn)?.id

    fun name(translator: Translator?): ChatComponent = when (label) {
        is ServerLinksS2CP.Label.Custom -> label.text
        is ServerLinksS2CP.Label.BuiltIn -> translator?.forceTranslate(minecraft("known_server_link.${TYPES[label.id]}")) ?: ChatComponent.of(TYPES[label.id])
    }

    companion object {
        const val REPORT_BUG = 0
        val TYPES = arrayOf("report_bug", "community_guidelines", "support", "status", "feedback", "community", "website", "forums", "news", "announcements")

        fun of(link: ServerLinksS2CP.Link): ServerLink? {
            val uri = try {
                URI(link.url)
            } catch (error: Exception) {
                Log.log(LogMessageType.NETWORK_IN, LogLevels.WARN) { "Skipping server link with invalid url ${link.url}: $error" }
                return null
            }
            val scheme = uri.scheme
            if (scheme == null || !(scheme.equals("http", ignoreCase = true) || scheme.equals("https", ignoreCase = true))) {
                Log.log(LogMessageType.NETWORK_IN, LogLevels.WARN) { "Skipping server link with unsupported scheme: ${link.url}" }
                return null
            }
            return ServerLink(link.label, uri)
        }

        fun List<ServerLink>.find(type: Int) = firstOrNull { it.type == type }
    }
}
