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

package org.libreblock.gui.rendering.gui.gui.screen.container

import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.container.Container
import org.libreblock.data.container.types.LecternContainer
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.animal.water.AbstractNautilus
import org.libreblock.data.entities.entities.vehicle.boat.ChestBoat
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.container.creative.CreativeInventoryScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.inventory.InventoryScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.inventory.LocalInventoryScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.recipe.RecipeBookSprites
import org.libreblock.gui.rendering.gui.gui.screen.edit.LecternScreen
import org.libreblock.protocol.packets.c2s.play.entity.EntityActionC2SP

object ContainerGUIManager {

    private fun registerLocalContainerEvent(guiRenderer: GUIRenderer) {
        guiRenderer.context.input.bindings.register(libreblock("local_inventory"), KeyBinding(
            KeyActions.PRESS to setOf(KeyCodes.KEY_E),
        )) {
            val player = guiRenderer.context.requireSession().player
            val vehicle = player.attachment.vehicle
            if (vehicle !is AbstractHorse && vehicle !is AbstractNautilus && vehicle !is ChestBoat) return@register openInventory(guiRenderer)
            guiRenderer.context.requireSession().connection.send(EntityActionC2SP(player.id ?: return@register, EntityActionC2SP.EntityActions.OPEN_HORSE_INVENTORY))
        }
    }

    /** ui/creative-inventory rule 1: the creative screen replaces the survival inventory with infinite materials. */
    fun openInventory(guiRenderer: GUIRenderer) {
        if (!guiRenderer.context.requireSession().player.abilities.infiniteMaterials) return guiRenderer.gui.open(LocalInventoryScreen)
        guiRenderer.gui.clear()
        guiRenderer.gui.push(CreativeInventoryScreen(guiRenderer))
    }

    fun setContainer(renderer: GUIRenderer, container: Container? = renderer.context.requireSession().player.items.opened) {
        for (element in renderer.gui.elementOrder.toList()) {
            if (element !is LayoutedGUIElement<*>) continue
            val opened = when (val screen = element.element) {
                is ContainerScreen<*> -> screen.container
                is LecternScreen -> screen.container
                else -> continue
            }

            if (opened === container) return

            renderer.gui.pop(element)
        }
        if (container == null) return

        if (container is LecternContainer) return renderer.gui.push(LecternScreen(renderer, container))
        val screen = ContainerGUIFactories.build(renderer, container) ?: throw Exception("Can not open $container: No factory! (Probably not yet implemented)")

        renderer.gui.push(screen)
    }

    fun loadAtlases(guiRenderer: GUIRenderer) {
        guiRenderer.atlas.load(InventoryScreen.ATLAS)
        CreativeInventoryScreen.register(guiRenderer)
        RecipeBookSprites.register(guiRenderer)

        for (factory in ContainerGUIFactories) {
            factory.register(guiRenderer)
        }
    }

    fun register(guiRenderer: GUIRenderer) {
        registerLocalContainerEvent(guiRenderer)

        val queue = guiRenderer.context.queue
        guiRenderer.context.requireSession().player.items::opened.observe(this, true) { queue += { setContainer(guiRenderer) } }
    }
}
