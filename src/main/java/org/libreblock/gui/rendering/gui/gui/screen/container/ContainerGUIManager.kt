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

import org.libreblock.data.tutorial.Tutorial
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.InputKey
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.options.OptionKeys
import org.libreblock.data.container.Container
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.data.entities.entities.player.local.PlayerItemManager
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasManager
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.container.recipe.RecipeBookSprites
import org.libreblock.gui.rendering.gui.gui.screen.edit.LecternScreen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** Opens and closes container screens for the active Play session. */
object ContainerGUIManager {
    /** The advanced item tooltips option (F3+H, `advancedItemTooltips` in the options file); saved on change. */
    var advancedTooltips: Boolean
        get() = GameOptionsManager.options.advancedItemTooltips.value
        set(value) {
            GameOptionsManager.options.advancedItemTooltips.set(value)
            GameOptionsManager.save()
        }

    val INVENTORY = libreblock("local_inventory")
    val DROP = libreblock("drop_item")
    val PICK_ITEM = libreblock("pick_item")
    val SWAP_OFFHAND = libreblock("swap_items")
    val CHAT = libreblock("open_chat")

    /** Whether [key], a keyboard key or mouse button, is bound to [binding]: its live binding, else its options file key. */
    fun bound(guiRenderer: GUIRenderer, binding: ResourceLocation, key: KeyCodes): Boolean {
        val input = InputKey.of(key)
        val live = guiRenderer.context.environment.profiles.controls.bindings[binding]
            ?: return input != InputKey.UNKNOWN && OptionKeys.id(binding)?.let { GameOptionsManager.options.keys[it]?.value }?.let { InputKey.parse(it) } == input
        return live.action.values.any { codes -> codes.any { it == key || (input != InputKey.UNKNOWN && InputKey.of(it) == input) } }
    }

    /** The swap click button of [key]: 40 for the swap-offhand key, checked first, else 0 to 8 for hotbar keys 1 to 9. */
    fun swapButton(guiRenderer: GUIRenderer, key: KeyCodes): Int? = if (bound(guiRenderer, SWAP_OFFHAND, key)) Container.OFFHAND_BUTTON else (0 until 9).firstOrNull { bound(guiRenderer, CreativeScreen.hotbarKey(it), key) }

    fun openFromKey(guiRenderer: GUIRenderer) {
        val session = guiRenderer.context.requireSession()
        if (session.player.physics().openVehicleInventory()) return
        Tutorial.instance.openInventory()
        openInventory(session)
        setContainer(guiRenderer)
    }

    /** Shows the player inventory menu: the creative screen with infinite materials, else the survival screen. */
    fun openInventory(session: PlaySession) {
        session.player.items.opened = session.player.items.inventory
    }

    /** Whether the player inventory menu shows the creative picker. */
    fun creative(session: PlaySession) = session.player.abilities.infiniteMaterials

    /** Shows the screen of the open menu. */
    fun setContainer(renderer: GUIRenderer) {
        val items = renderer.context.session?.player?.items ?: return
        val (opened, chosenAt) = items.current()
        setContainer(renderer, opened, chosenAt)
    }

    /** Shows the screen of [opened], unless the server opens or closes a menu after [chosenAt] was read. */
    fun setContainer(renderer: GUIRenderer, opened: Container?, chosenAt: Int? = renderer.context.session?.player?.items?.serverChanges) {
        val session = renderer.context.session ?: return
        val container = if (opened is CreativeMenu) opened.playerInventory else opened
        val wantCreative = container is PlayerInventory && creative(session)
        val shown = ArrayList<LayoutedGUIElement<*>>()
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
            shown += element
        }
        fun close() {
            for (element in shown) {
                element.element.canPop = true
                renderer.gui.pop(element)
            }
        }
        if (container == null) return close()

        val screen = ContainerGUIFactories.build(renderer, container)
        if (screen == null) {
            close()
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "No screen for menu $container" }
            return
        }
        if (session.player.items.serverChanges != chosenAt) return
        if (container !is PlayerInventory) return renderer.gui.openFromServer(screen)
        // the creative and survival screens replace each other without a close packet
        for (element in shown) element.element.let { if (it is CreativeScreen || it is PlayerInventoryScreen) (it as ContainerScreen<*>).keepsMenu = true }
        if (shown.isNotEmpty() && shown.size == renderer.gui.elementOrder.size) return renderer.gui.open(screen)
        val index = shown.firstOrNull()?.let { renderer.gui.elementOrder.indexOf(it) } ?: 0
        close()
        renderer.gui.insert(index, screen)
    }

    /** Opens [screen] in place of every open screen but a connecting one; the menu of a replaced container screen stays open, without a close packet. */
    fun replace(renderer: GUIRenderer, screen: LayoutedElement) {
        keepMenus(renderer)
        renderer.gui.openFromServer(screen)
    }

    /** The menus of the open container screens stay open, without a close packet, when another screen takes their place. */
    fun keepMenus(renderer: GUIRenderer) {
        for (open in renderer.gui.screens) if (open is ContainerScreen<*>) open.keepsMenu = true
    }

    /** Closes whatever screen is open for the server, unless it belongs to a menu the server opened after [changes]. */
    private fun closeScreens(renderer: GUIRenderer, items: PlayerItemManager, changes: Int) {
        val screens = renderer.gui.screens
        if (screens.isEmpty()) return
        val containers = screens.mapNotNull { (it as? ContainerScreen<*>)?.container ?: (it as? LecternScreen)?.container }
        if (items.serverChanges != changes && items.opened in containers) return
        for (container in containers) container.close(force = true)
        if (renderer.gui.clearFromServer()) renderer.gui.openNoScreen()
    }

    fun loadAtlases(atlas: AtlasManager) {
        RecipeBookSprites.register(atlas)
    }

    fun register(guiRenderer: GUIRenderer) {
        guiRenderer.context.input.bindings.registerCheck(INVENTORY to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_E)))
        val queue = guiRenderer.context.queue
        val session = guiRenderer.context.requireSession()
        fun observePlayer() {
            val player = session.player
            val items = player.items
            items::screenCloses.observe(this) {
                val changes = items.serverChanges
                queue += { closeScreens(guiRenderer, items, changes) }
            }
            player.items::opened.observe(this, true) { queue += { setContainer(guiRenderer) } }
            player::localGamemode.observe(this) { if (session.player.items.opened.let { it is PlayerInventory || it is CreativeMenu }) queue += { setContainer(guiRenderer) } }
        }
        observePlayer(); session.onPlayerChanged { observePlayer() }
    }
}
