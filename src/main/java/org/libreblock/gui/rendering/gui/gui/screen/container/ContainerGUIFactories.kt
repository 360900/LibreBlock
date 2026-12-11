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

package org.libreblock.gui.rendering.gui.gui.screen.container

import org.libreblock.data.container.Container
import org.libreblock.data.container.types.*
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.edit.LecternScreen

/** Maps every menu (player inventory, creative picker, the 26 registry menus and the 2 mount menus) to its screen. */
object ContainerGUIFactories {
    fun build(gui: GUIRenderer, container: Container): Screen? = when (container) {
        is PlayerInventory -> if (ContainerGUIManager.creative(gui.context.requireSession())) CreativeScreen(gui, container) else PlayerInventoryScreen(gui, container)
        is ShulkerBoxMenu -> ShulkerBoxScreen(gui, container)
        is JukeboxMenu -> JukeboxScreen(gui, container)
        is ChestMenu -> ChestScreen(gui, container)
        is DispenserMenu -> DispenserScreen(gui, container)
        is CrafterMenu -> CrafterScreen(gui, container)
        is HopperMenu -> HopperScreen(gui, container)
        is LecternMenu -> LecternScreen(gui, container)
        is FurnaceMenu -> FurnaceScreen(gui, container)
        is BrewingStandMenu -> BrewingStandScreen(gui, container)
        is CraftingMenu -> CraftingScreen(gui, container)
        is AnvilMenu -> AnvilScreen(gui, container)
        is BeaconMenu -> BeaconScreen(gui, container)
        is EnchantmentMenu -> EnchantmentScreen(gui, container)
        is GrindstoneMenu -> GrindstoneScreen(gui, container)
        is SmithingMenu -> SmithingScreen(gui, container)
        is LoomMenu -> LoomScreen(gui, container)
        is StonecutterMenu -> StonecutterScreen(gui, container)
        is CartographyMenu -> CartographyScreen(gui, container)
        is MerchantMenu -> MerchantScreen(gui, container)
        is HorseMenu -> HorseScreen(gui, container)
        is NautilusMenu -> NautilusScreen(gui, container)
        else -> null
    }
}
