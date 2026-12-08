/*
 * OpenBlock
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

package org.openblock.gui.eros.main.play.server.type.types

import de.bixilon.kutil.collections.CollectionUtil.synchronizedListOf
import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.observer.list.ListObserver.Companion.observedList
import org.openblock.config.profile.profiles.eros.server.entries.AbstractServer
import org.openblock.data.registries.identified.Namespaces.openblock
import org.openblock.data.registries.identified.ResourceLocation
import org.openblock.gui.eros.main.play.server.card.ServerCard
import org.openblock.protocol.protocol.LANServerListener
import org.openblock.protocol.versions.Version
import org.kordamp.ikonli.Ikon
import org.kordamp.ikonli.fontawesome5.FontAwesomeSolid

object LANServerType : ServerType {
    override val icon: Ikon = FontAwesomeSolid.NETWORK_WIRED
    override val hidden: Boolean
        get() = !LANServerListener.listening
    override var readOnly: Boolean = true
    override val servers: MutableList<AbstractServer> by observedList(synchronizedListOf())
    override val translationKey = openblock("server_type.lan")

    override fun refresh(cards: List<ServerCard>) {
        LANServerListener.clear()
    }

    override fun remove(server: AbstractServer) = Broken("read only?")
    override fun add(name: String, address: String, forcedVersion: Version?, profiles: Map<ResourceLocation, String>, queryVersion: Boolean) = Broken("read only")
}
