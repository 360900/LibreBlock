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

package org.libreblock.data.container.types

import org.libreblock.data.container.Container
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.containers.ContainerFactory
import org.libreblock.data.registries.containers.ContainerType
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.container.ContainerButtonC2SP

/** Lectern menu: slot 0 holds the book, data slot 0 is the page (inventory/containers, Lectern). */
class LecternContainer(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id) {
    @Volatile
    var page = 0
        private set

    /** Incremented whenever data slot 0 receives a different value. */
    @Volatile
    var pageChanges = 0
        private set

    val book get() = items[0]

    override fun getSlotType(slotId: Int) = null

    override fun readProperty(property: Int, value: Int) {
        if (property != 0) return
        page = value
        pageChanges++
    }

    fun button(button: Int) = session.connection.send(ContainerButtonC2SP(id, button))

    companion object : ContainerFactory<LecternContainer> {
        override val identifier = minecraft("lectern")
        const val PREVIOUS = 1
        const val NEXT = 2
        const val TAKE = 3

        override fun build(session: PlaySession, type: ContainerType, title: ChatComponent?, slots: Int, id: Int) = LecternContainer(session, type, title, id)
    }
}
