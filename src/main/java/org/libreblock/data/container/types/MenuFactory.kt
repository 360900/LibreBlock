/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.container.types

import org.libreblock.data.container.Container
import org.libreblock.data.registries.containers.ContainerFactory
import org.libreblock.data.registries.containers.ContainerType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession

/** Builds the menu of one registry entry of minecraft:menu (spec inventory/containers, Data and identifiers). */
class MenuFactory<T : Container>(
    name: String,
    private val builder: (session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) -> T,
) : ContainerFactory<T> {
    override val identifier = minecraft(name)

    override fun build(session: PlaySession, type: ContainerType, title: ChatComponent?, slots: Int, id: Int) = builder(session, type, title, id)

    companion object {
        val GENERIC = (1..6).map { rows -> MenuFactory("generic_9x$rows") { session, type, title, id -> ChestMenu(session, type, title, id, rows) } }
        val DISPENSER = MenuFactory("generic_3x3", ::DispenserMenu)
        val CRAFTER = MenuFactory("crafter_3x3", ::CrafterMenu)
        val JUKEBOX = MenuFactory("jukebox", ::JukeboxMenu)
        val ANVIL = MenuFactory("anvil", ::AnvilMenu)
        val BEACON = MenuFactory("beacon", ::BeaconMenu)
        val BLAST_FURNACE = MenuFactory("blast_furnace") { session, type, title, id -> FurnaceMenu(session, type, title, id, FurnaceMenu.Kind.BLAST_FURNACE) }
        val BREWING_STAND = MenuFactory("brewing_stand", ::BrewingStandMenu)
        val CRAFTING = MenuFactory("crafting", ::CraftingMenu)
        val ENCHANTMENT = MenuFactory("enchantment", ::EnchantmentMenu)
        val FURNACE = MenuFactory("furnace") { session, type, title, id -> FurnaceMenu(session, type, title, id, FurnaceMenu.Kind.FURNACE) }
        val GRINDSTONE = MenuFactory("grindstone", ::GrindstoneMenu)
        val HOPPER = MenuFactory("hopper", ::HopperMenu)
        val LECTERN = MenuFactory("lectern", ::LecternMenu)
        val LOOM = MenuFactory("loom", ::LoomMenu)
        val MERCHANT = MenuFactory("merchant", ::MerchantMenu)
        val SHULKER_BOX = MenuFactory("shulker_box", ::ShulkerBoxMenu)
        val SMITHING = MenuFactory("smithing", ::SmithingMenu)
        val SMOKER = MenuFactory("smoker") { session, type, title, id -> FurnaceMenu(session, type, title, id, FurnaceMenu.Kind.SMOKER) }
        val CARTOGRAPHY = MenuFactory("cartography_table", ::CartographyMenu)
        val STONECUTTER = MenuFactory("stonecutter", ::StonecutterMenu)

        val ALL: List<MenuFactory<*>> = GENERIC + listOf(DISPENSER, CRAFTER, JUKEBOX, ANVIL, BEACON, BLAST_FURNACE, BREWING_STAND, CRAFTING, ENCHANTMENT, FURNACE, GRINDSTONE, HOPPER, LECTERN, LOOM, MERCHANT, SHULKER_BOX, SMITHING, SMOKER, CARTOGRAPHY, STONECUTTER)
    }
}
