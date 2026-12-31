/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.input.interaction

import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerClicks
import org.libreblock.data.container.PlayerSlots
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.PlayerInventory.Companion.HOTBAR_SLOTS
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.boss.enderdragon.EndCrystal
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.entities.entities.decoration.LeashFenceKnotEntity
import org.libreblock.data.entities.entities.decoration.Painting
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.vehicle.AbstractMinecart
import org.libreblock.data.entities.entities.vehicle.SpawnerMinecart
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.via.OlderContent
import org.libreblock.protocol.via.ViaTranslation

/** Picking an item without the server's help, as the server does it since 1.21.4. */
class LocalPick(private val session: PlaySession) {

    fun pick(entity: Entity) {
        stack(entity)?.let(::take)
    }

    /** Holds [stack]: the slot that has it already, else, with infinite materials, a new one. */
    fun take(stack: ItemStack) {
        val inventory = session.player.items.inventory
        val slot = (0 until STORAGE).firstOrNull { same(inventory.getInventoryItem(it), stack) }
        if (slot != null && slot < HOTBAR_SLOTS) return select(slot)
        val creative = session.player.abilities.infiniteMaterials
        if (slot == null && !creative) return
        val target = target()
        if (slot != null) {
            ContainerClicks.click(inventory, PlayerSlots.menu(slot)!!, target, Container.SWAP)
        } else {
            val free = (0 until STORAGE).firstOrNull { inventory.getInventoryItem(it) == null }
            val replaced = inventory.getInventoryItem(target)
            if (replaced != null && free != null) create(free, replaced)
            create(target, stack)
        }
        select(target)
    }

    private fun same(a: ItemStack?, b: ItemStack): Boolean =
        a != null && ItemData.sameItemAndComponents(a.copy(components = ViaTranslation.original(a.components)), b.copy(components = ViaTranslation.original(b.components)))

    private fun select(slot: Int) = session.camera.interactions.hotbar.selectSlot(slot)

    private fun create(slot: Int, stack: ItemStack) {
        session.player.items.inventory.setInventoryItem(slot, stack)
        session.player.items.creative.sync.send(PlayerSlots.menu(slot)!!, stack)
    }

    /** From the selected slot on: the first empty one, else the first without an enchanted item. */
    private fun target(): Int {
        val items = session.player.items
        val order = (0 until HOTBAR_SLOTS).map { (items.hotbar + it) % HOTBAR_SLOTS }
        return order.firstOrNull { items.inventory.getHotbarSlot(it) == null }
            ?: order.firstOrNull { !ItemRules.enchanted(session, items.inventory.getHotbarSlot(it)!!) }
            ?: items.hotbar
    }

    /** The item [entity] gives; null for none, or for one the server's release lacks. */
    fun stack(entity: Entity): ItemStack? {
        (entity as? ItemFrame)?.item?.let { return it.with(count = 1) }
        return stack(item(entity) ?: return null)
    }

    /** The item called [name], or null if the server's release lacks it. */
    fun stack(name: ResourceLocation): ItemStack? {
        val item = session.registries.item[name] ?: return null
        if (!OlderContent.hasItem(session.connection.serverProtocol, item, session.registries, session.features)) return null
        return ItemStack(item)
    }

    private fun item(entity: Entity): ResourceLocation? {
        val type = entity.type.identifier
        return when (entity) {
            is SpawnerMinecart -> MINECART
            is ArmorStand, is EndCrystal, is ItemFrame, is Painting, is AbstractMinecart, is Boat -> type
            is LeashFenceKnotEntity -> LEAD
            is LivingEntity -> ResourceLocation(type.namespace, "${type.path}_spawn_egg")
            else -> null
        }
    }

    private companion object {
        /** Hotbar and main inventory. */
        const val STORAGE = 36
        val LEAD = minecraft("lead")
        val MINECART = minecraft("minecart")
    }
}
