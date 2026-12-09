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

package org.libreblock.client.server

import org.libreblock.client.server.FaviconManager.saveFavicon
import org.libreblock.config.profile.profiles.eros.ErosProfile
import org.libreblock.config.profile.profiles.eros.server.entries.AbstractServer
import org.libreblock.config.profile.profiles.eros.server.entries.ErosServer
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.versions.Version

object ServerListService {

    fun add(profile: ErosProfile, name: String, address: String, forcedVersion: Version?, profiles: Map<ResourceLocation, String>, queryVersion: Boolean): ErosServer {
        val server = ErosServer(
            profile = profile,
            name = ChatComponent.of(name),
            address = address,
            forcedVersion = forcedVersion,
            profiles = profiles.toMutableMap(),
            queryVersion = queryVersion,
        )
        profile.server.entries += server
        return server
    }

    fun edit(server: ErosServer, card: ServerCard?, name: String, address: String, forcedVersion: Version?, profiles: Map<ResourceLocation, String>, queryVersion: Boolean) {
        val previousAddress = server.address
        val previousQueryVersion = server.queryVersion
        val previousForcedVersion = server.forcedVersion

        server.name = ChatComponent.of(name)
        server.forcedVersion = forcedVersion
        server.profiles = profiles.toMutableMap()
        server.queryVersion = queryVersion

        val refresh = previousAddress != address || previousQueryVersion != queryVersion || previousForcedVersion != forcedVersion
        if (!refresh) {
            return
        }
        if (previousAddress != address) {
            server.faviconHash?.let { hash -> server.saveFavicon(null, hash) }
        }
        server.address = address
        if (card == null) {
            return
        }
        card.ping.terminate()
        card.ping.reset()
        card.ping.hostname = server.address
        card.ping.forcedVersion = if (queryVersion) null else forcedVersion
        card.ping.ping()
    }

    fun remove(profile: ErosProfile, server: AbstractServer) {
        profile.server.entries.remove(server)
    }
}
