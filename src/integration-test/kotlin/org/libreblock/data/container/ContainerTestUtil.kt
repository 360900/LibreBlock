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

package org.libreblock.data.container

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.types.ChestMenu
import org.libreblock.data.container.types.FurnaceMenu
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.data.registries.containers.ContainerType
import org.libreblock.data.registries.containers.DefaultContainerFactories
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeMenu
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession

object ContainerTestUtil {
    /** The 26.4 menu type [name]; the test registries predate some menus (spec inventory/containers, Data and identifiers). */
    fun menuType(name: String) = minecraft(name).let { ContainerType(it, DefaultContainerFactories[it]) }

    fun createInventory(session: PlaySession = createSession()): PlayerInventory {
        val inventory = PlayerInventory(session.player.items, session)
        session.player.items.containers[0] = inventory
        return inventory
    }

    fun createChest(session: PlaySession = createSession(), id: Int = 1, rows: Int = 3): ChestMenu {
        val container = ChestMenu(session, menuType("generic_9x$rows"), null, id, rows)
        session.player.items.containers[id] = container
        return container
    }

    fun createFurnace(session: PlaySession = createSession(), id: Int = 9): FurnaceMenu {
        val container = FurnaceMenu(session, menuType("furnace"), null, id, FurnaceMenu.Kind.FURNACE)
        session.player.items.containers[id] = container
        return container
    }

    /** A creative picker; the session gets the synchronized banner pattern registry the creative tabs read (ui/creative-inventory rule 25). */
    fun createCreative(session: PlaySession): CreativeMenu {
        session.registries.synced[minecraft("banner_pattern")] = CreativeTestUtil.BANNER_PATTERNS.map { minecraft(it) to null }
        return CreativeMenu(session, session.player.items.inventory)
    }
}
