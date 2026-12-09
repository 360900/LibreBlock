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

package org.libreblock.client.server

import org.libreblock.config.profile.profiles.eros.ErosProfile
import org.libreblock.config.profile.profiles.eros.server.entries.AbstractServer
import org.libreblock.config.profile.profiles.eros.server.entries.ErosServer
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.versions.Version

class ServerListModel(
    val profile: ErosProfile,
) {
    var type: ServerType = ServerTypes.CUSTOM
    var filter: ServerFilter = ServerFilter(
        profile.server.list.hideOffline,
        profile.server.list.hideFull,
        profile.server.list.hideEmpty,
    )

    val readOnly get() = type.readOnly

    val servers: List<AbstractServer>
        get() = if (type === ServerTypes.CUSTOM) profile.server.entries else type.servers

    fun visibleCards(): List<ServerCard> = servers.map(::card).filter { !it.hide(filter) }

    fun card(server: AbstractServer): ServerCard = ServerCard.CARDS[server] ?: ServerCard(server)

    fun add(name: String, address: String, forcedVersion: Version?, profiles: Map<ResourceLocation, String>, queryVersion: Boolean): ErosServer {
        check(!readOnly) { "Read only server type" }
        return ServerListService.add(profile, name, address, forcedVersion, profiles, queryVersion)
    }

    fun edit(server: ErosServer, name: String, address: String, forcedVersion: Version?, profiles: Map<ResourceLocation, String>, queryVersion: Boolean) {
        check(!readOnly) { "Read only server type" }
        ServerListService.edit(server, ServerCard.CARDS[server], name, address, forcedVersion, profiles, queryVersion)
    }

    fun remove(server: AbstractServer) {
        if (type !== ServerTypes.CUSTOM) return
        ServerListService.remove(profile, server)
        ServerCard.CARDS.remove(server)?.ping?.terminate()
    }

    fun refresh(cards: List<ServerCard>) = type.refresh(cards)
}
