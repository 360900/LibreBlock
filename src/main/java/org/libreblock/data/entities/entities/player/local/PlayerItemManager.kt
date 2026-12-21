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

package org.libreblock.data.entities.entities.player.local

import de.bixilon.kutil.collections.CollectionUtil.synchronizedBiMapOf
import de.bixilon.kutil.collections.map.bi.SynchronizedBiMap
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.libreblock.data.abilities.ItemCooldowns
import org.libreblock.data.container.Container
import org.libreblock.data.container.creative.CreativeInventory
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.recipe.ClientRecipes
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.PlayerInventory

class PlayerItemManager(private val player: LocalPlayerEntity) {
    val inventory = PlayerInventory(this, player.session)
    val creative = CreativeInventory(player)

    val containers: SynchronizedBiMap<Int, Container> = synchronizedBiMapOf(
        PlayerInventory.CONTAINER_ID to inventory,
    )

    var hotbar: Int by observed(0)

    init {
        this::hotbar.observe(this) {
            player.equipment -= EquipmentSlots.MAIN_HAND
            player.equipment[EquipmentSlots.MAIN_HAND] = inventory.getHotbarSlot(it) ?: return@observe
        }
    }

    var opened: Container? by observed(null)

    /** How many menu closes the server has sent: a screen chosen before the latest one must not reopen its menu. */
    @Volatile
    var serverCloses = 0
        private set

    /** A server close: the menu [id] names and the open menu close without a reply; window 0 stays registered. */
    fun closeFromServer(id: Int) {
        synchronized(this) {
            serverCloses++
            val opened = opened
            val named = containers[id]
            if (named !== opened) named?.close(force = true)
            opened?.close(force = true)
        }
    }

    /** Opens [container] for a screen chosen when [serverCloses] was [chosenAt]; false, opening nothing, when the server closed a menu since. */
    fun activate(container: Container, chosenAt: Int): Boolean = synchronized(this) {
        if (serverCloses != chosenAt) return false
        opened = container
        return true
    }

    val recipes = ClientRecipes()

    /** The menu container packets of a window id apply to: window 0 is always the player inventory, any other id only the open menu (inventory/player-slots rules 22 and 23). */
    fun menu(id: Int) = if (id == PlayerInventory.CONTAINER_ID) inventory else opened?.takeIf { it.id == id }

    val cooldown = ItemCooldowns()


    fun reset() {
        cooldown.clear()
        inventory.clear()
        hotbar = 0
        inventory.floating = null
        opened = null

        containers.clear()
        containers[PlayerInventory.CONTAINER_ID] = inventory
        creative.sync.reset()
    }

    init {
        this::opened.observe(this) { it?.onOpen() }
    }
}
