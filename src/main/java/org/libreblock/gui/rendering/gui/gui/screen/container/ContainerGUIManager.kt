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

import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.container.Container
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.animal.water.AbstractNautilus
import org.libreblock.data.entities.entities.vehicle.boat.ChestBoat
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.container.recipe.RecipeBookSprites
import org.libreblock.gui.rendering.gui.gui.screen.edit.LecternScreen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.entity.EntityActionC2SP
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** Opens and closes container screens for the active Play session (spec inventory/containers, Screens and menu ids). */
object ContainerGUIManager {
    var advancedTooltips = false
    var lastInputKeyboard = false

    private fun registerLocalContainerEvent(guiRenderer: GUIRenderer) {
        guiRenderer.context.input.bindings.register(libreblock("local_inventory"), KeyBinding(
            KeyActions.PRESS to setOf(KeyCodes.KEY_E),
        )) {
            val session = guiRenderer.context.session ?: return@register
            val player = session.player
            val vehicle = player.attachment.vehicle
            if (vehicle !is AbstractHorse && vehicle !is AbstractNautilus && vehicle !is ChestBoat) return@register openInventory(session)
            session.connection.send(EntityActionC2SP(player.id ?: return@register, EntityActionC2SP.EntityActions.OPEN_HORSE_INVENTORY))
        }
    }

    /** Shows the player inventory menu: the creative screen with infinite materials, else the survival screen (Screens and menu ids rule 5). */
    fun openInventory(session: PlaySession) {
        session.player.items.opened = session.player.items.inventory
    }

    /** Whether the player inventory menu shows the creative picker (ui/creative-inventory rule 1). */
    fun creative(session: PlaySession) = session.player.abilities.infiniteMaterials

    fun setContainer(renderer: GUIRenderer, opened: Container? = renderer.context.session?.player?.items?.opened) {
        val session = renderer.context.session ?: return
        val container = if (opened is CreativeMenu) opened.playerInventory else opened
        val wantCreative = container is PlayerInventory && creative(session)
        for (element in renderer.gui.elementOrder.toList()) {
            if (element !is LayoutedGUIElement<*>) continue
            val screen = element.element
            val sameMenu = when (screen) {
                is CreativeScreen -> wantCreative
                is PlayerInventoryScreen -> container is PlayerInventory && !wantCreative
                is ContainerScreen<*> -> screen.container === container
                is LecternScreen -> screen.container === container
                else -> continue
            }
            if (sameMenu) return
            screen.canPop = true
            renderer.gui.pop(element)
        }
        if (container == null) return

        val screen = ContainerGUIFactories.build(renderer, container)
        if (screen == null) {
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "No screen for menu $container" }
            return
        }
        renderer.gui.push(screen)
    }

    fun loadAtlases(guiRenderer: GUIRenderer) {
        RecipeBookSprites.register(guiRenderer)
    }

    fun register(guiRenderer: GUIRenderer) {
        registerLocalContainerEvent(guiRenderer)
        val queue = guiRenderer.context.queue
        val session = guiRenderer.context.requireSession()
        session.player.items::opened.observe(this, true) { queue += { setContainer(guiRenderer) } }
        session.player.additional::gamemode.observe(this) {
            val opened = session.player.items.opened
            if (opened is PlayerInventory || opened is CreativeMenu) queue += { setContainer(guiRenderer) }
        }
    }
}
