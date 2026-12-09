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

import org.libreblock.config.profile.ProfileType
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.manager.ProfileManagers
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.DNSUtil
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

object ServerConnector {

    fun connect(guiRenderer: GUIRenderer, card: ServerCard, create: (ServerCard) -> PlaySession = { createSession(guiRenderer.environment.profiles, it) }) {
        val client = guiRenderer.context.rendering.client ?: run {
            Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Can not join ${card.server.address}: the client is not running" }
            return
        }
        client.connect({ create(card) })
    }

    private fun createSession(profiles: SelectedProfiles, card: ServerCard): PlaySession {
        val account = requireNotNull(profiles.account.selected) { "No account selected" }
        val version = card.server.forcedVersion ?: card.ping.serverVersion ?: throw IllegalStateException("Unknown version of ${card.server.address}")
        val overrides: MutableMap<ProfileType<*>, String> = mutableMapOf()
        addOverrides(overrides, profiles.eros.general.profileOverrides)
        addOverrides(overrides, card.server.profiles)
        val selected = profiles.overriding(overrides)
        return PlaySession(
            connection = NetworkConnection(card.ping.address ?: DNSUtil.getServerAddress(card.server.address), selected.other.nativeNetwork, card.server.address),
            account = account,
            version = version,
            profiles = selected,
        )
    }

    private fun addOverrides(overrides: MutableMap<ProfileType<*>, String>, profiles: Map<ResourceLocation, String>) {
        for ((type, name) in profiles) {
            overrides[ProfileManagers[type]?.type ?: continue] = name
        }
    }
}
