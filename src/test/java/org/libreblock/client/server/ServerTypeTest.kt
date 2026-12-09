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

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.config.profile.profiles.eros.server.entries.AbstractServer
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.versions.Version
import org.kordamp.ikonli.Ikon
import org.kordamp.ikonli.fontawesome5.FontAwesomeSolid

class ServerTypeTest {

    @Test
    fun `hidden types are filtered`() {
        val visible = TestServerType(hidden = false)
        val hidden = TestServerType(hidden = true)

        assertEquals(listOf(visible), ServerType.visible(listOf(visible, hidden)))
    }

    private class TestServerType(override val hidden: Boolean) : ServerType {
        override val icon: Ikon = FontAwesomeSolid.SERVER
        override var readOnly: Boolean = false
        override val servers: MutableList<AbstractServer> = mutableListOf()
        override val translationKey = ResourceLocation("libreblock", "test")

        override fun refresh(cards: List<ServerCard>) = Unit
        override fun remove(server: AbstractServer) = Unit
        override fun add(name: String, address: String, forcedVersion: Version?, profiles: Map<ResourceLocation, String>, queryVersion: Boolean) = Unit
    }
}
