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

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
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
import org.libreblock.protocol.via.ViaTranslation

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

    /** How many menus the server has opened and closed: a screen chosen before the latest change must not bring its menu back. */
    @Volatile
    var serverChanges = 0
        private set

    /** Grows when the server closes whatever screen is open, before the menus change. */
    var screenCloses by observed(0)
        private set

    /** The open menu and the [serverChanges] it belongs to. */
    fun current(): Pair<Container?, Int> = synchronized(this) { Pair(opened, serverChanges) }

    /** A server open: [container] replaces the open menu. */
    fun openFromServer(container: Container) {
        synchronized(this) {
            serverChanges++
            containers[container.id] = container
            opened = container
        }
    }

    /** Leaves [container]; false when another menu is open by now. */
    fun leave(container: Container): Boolean = synchronized(this) {
        if (opened !== container) return false
        opened = null
        return true
    }

    /** The server's word on the stack at the cursor of [container]. */
    fun carry(container: Container, stack: ItemStack?) {
        // Sent before the server read that the inventory is closed; these servers then throw the stack without telling.
        val thrown = container is PlayerInventory && opened !== container && ViaTranslation.older(player.session.connection, ProtocolVersion.v1_17)
        container.floating = if (thrown) null else stack
    }

    /** A server close: the menu [id] names and the open menu close without a reply; window 0 stays registered. */
    fun closeFromServer(id: Int) {
        synchronized(this) {
            serverChanges++
            screenCloses++
            val opened = opened
            val named = containers[id]
            if (named !== opened) {
                named?.close(force = true)
                named?.emptied()
            }
            opened?.close(force = true)
        }
    }

    /** A respawn: an open menu other than the player inventory sends its close packet and takes the open screen with it. */
    fun closeForRespawn() {
        synchronized(this) {
            val opened = opened ?: return
            if (opened is PlayerInventory) return opened.close(force = true)
            serverChanges++
            screenCloses++
            opened.close()
        }
    }

    /** Opens [container] for a screen chosen when [serverChanges] was [chosenAt]; false, opening nothing, when the server opened or closed a menu since. */
    fun activate(container: Container, chosenAt: Int): Boolean = synchronized(this) {
        if (serverChanges != chosenAt) return false
        opened = container
        return true
    }

    var recipes = ClientRecipes()
        private set

    /** Takes over what belongs to the connection from the player before the respawn; screens chosen for its menus are out of date. */
    fun respawned(old: PlayerItemManager) {
        recipes = old.recipes
        serverChanges = old.serverChanges + 1
    }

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
        this::opened.observe(this) {
            inventory.stopWaiting() // a click that crosses with an opened or closed menu stays unanswered
            it?.onOpen()
        }
    }
}
