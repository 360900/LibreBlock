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

package org.libreblock.gui.rendering.input.interaction

import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.creative.CreativeInventory
import org.libreblock.data.container.creative.CreativeTooltip
import org.libreblock.data.container.creative.SavedHotbars
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.events.input.MouseScrollEvent
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeScreen
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.input.key.manager.binding.BindingsManager
import org.libreblock.gui.rendering.system.window.CursorModes
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.input.controls.ScrollInput
import org.libreblock.input.interaction.InteractionManager
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen

class InteractionManagerKeys(
    private val input: InputManager,
    private val interactions: InteractionManager,
) {

    private fun registerAttack() {
        input.bindings.register(ATTACK, KeyBinding(
            KeyActions.CHANGE to setOf(KeyCodes.MOUSE_BUTTON_LEFT),
        )) { interactions.attackDown = it }
    }

    private fun registerInteraction() {
        input.bindings.register(USE_ITEM, KeyBinding(
            KeyActions.CHANGE to setOf(KeyCodes.MOUSE_BUTTON_RIGHT),
        )) { interactions.useDown = it }
    }

    private fun registerPick() {
        input.bindings.register(PICK, KeyBinding(
            KeyActions.PRESS to setOf(KeyCodes.MOUSE_BUTTON_MIDDLE),
        )) {}
    }

    private fun registerSpectatorHotbar() {
        input.bindings.register(SPECTATOR_HOTBAR, KeyBinding(
            KeyActions.PRESS to setOf(KeyCodes.MOUSE_BUTTON_MIDDLE),
        )) {}
        input.bindings.register(BindingsManager.SPECTATOR_OUTLINES, KeyBinding(
            KeyActions.CHANGE to setOf(KeyCodes.UNKNOWN),
        )) {}
        input.bindings.register(BindingsManager.REPEAT_RECIPE_OR_TRADE, KeyBinding(
            KeyActions.PRESS to setOf(KeyCodes.KEY_R),
        )) {}
    }

    private fun registerDrop() {
        input.bindings.register(DROP_ITEM, KeyBinding(
            KeyActions.PRESS to setOf(KeyCodes.KEY_Q),
        )) {}
    }

    private fun registerSpectate() {
        input.bindings.register(STOP_SPECTATING, KeyBinding(
            KeyActions.PRESS to setOf(KeyCodes.KEY_LEFT_SHIFT),
        )) { interactions.spectate.spectate(null) }
    }

    private fun registerHotbar() {
        input.bindings.registerCheck(
            CreativeScreen.SAVE_ACTIVATOR to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_C)),
            CreativeScreen.LOAD_ACTIVATOR to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_X)),
        )
        for (i in 1..PlayerInventory.HOTBAR_SLOTS) {
            input.bindings.register(libreblock("hotbar_slot_$i"), KeyBinding(
                KeyActions.PRESS to setOf(KeyCodes.KEY_CODE_MAP["$i"]!!),
            )) { interactions.pressHotbar(i - 1) }
        }

        val session = interactions.session
        val scroll = ScrollInput()
        input.context.events.listen<MouseScrollEvent> {
            if (input.handler.handler != null || interactions.overlay()) return@listen // a screen consumes it
            val mouse = input.context.environment.profiles.controls.mouse
            val steps = scroll.accumulate(ScrollInput.scale(it.offset.x.toDouble(), mouse.scrollSensitivity, mouse.discreteScroll), ScrollInput.scale(it.offset.y.toDouble(), mouse.scrollSensitivity, mouse.discreteScroll))
            if (steps[0] == 0 && steps[1] == 0) return@listen
            val player = session.player
            if (interactions.spectatorMenu.active) {
                if (!interactions.spectatorMenu.scroll(ScrollInput.wheel(steps)) && steps[1] != 0) player.abilities = player.abilities.copy(flyingSpeed = ScrollInput.flightSpeed(player.abilities.flyingSpeed, steps[1]))
                return@listen
            }
            interactions.hotbar.selectSlot(ScrollInput.hotbar(player.items.hotbar, ScrollInput.wheel(steps)))
        }


        input.bindings.register(SWAP, KeyBinding(
            KeyActions.PRESS to setOf(KeyCodes.KEY_F),
        )) {}
    }


    /** ui/creative-inventory rules 44 to 46; load wins over save. */
    private fun saveOrLoadHotbar(index: Int): Boolean {
        val load = CreativeScreen.LOAD_ACTIVATOR in input.bindings
        val save = CreativeScreen.SAVE_ACTIVATOR in input.bindings
        val session = interactions.session
        val player = session.player
        if ((!load && !save) || !player.abilities.infiniteMaterials || player.gamemode == Gamemodes.SPECTATOR || input.handler.handler != null) return false
        if (load) {
            player.items.creative.loadHotbar(index, SavedHotbars.DEFAULT)
            return true
        }
        player.items.creative.saveHotbar(index, SavedHotbars.DEFAULT)
        val text = CreativeTooltip.translate(session, CreativeInventory.HOTBAR_SAVED, CreativeScreen.keyName(session, CreativeScreen.LOAD_ACTIVATOR), CreativeScreen.keyName(session, CreativeScreen.hotbarKey(index)))
        session.chat.overlay(text, true, now = true)
        return true
    }

    fun register() {
        interactions.screen = { input.handler.handler != null }
        interactions.overlay = { input.context.overlayActive }
        interactions.mouseGrabbed = { input.context.window.cursorMode == CursorModes.DISABLED }
        interactions.control = { input.isKeyDown(ModifierKeys.CONTROL) }
        interactions.takePress = { key -> BINDINGS[key]?.let { input.bindings.consumePress(it) } ?: false }
        interactions.saveOrLoad = ::saveOrLoadHotbar
        interactions.spectatorMenu.menu = input.context.spectatorMenu
        registerAttack()
        registerInteraction()
        registerDrop()
        registerPick()
        registerSpectatorHotbar()
        registerHotbar()
        registerSpectate()
    }

    private var grabbed = false

    fun draw() {
        val grabbed = interactions.mouseGrabbed()
        if (grabbed && !this.grabbed) interactions.missTime = 10000
        this.grabbed = grabbed
    }

    companion object {
        private val ATTACK = libreblock("attack")
        private val USE_ITEM = libreblock("use_item")
        private val SWAP = libreblock("swap_items")
        private val PICK = libreblock("pick_item")
        private val SPECTATOR_HOTBAR = libreblock("spectator_hotbar")

        private val DROP_ITEM = libreblock("drop_item")

        private val STOP_SPECTATING = libreblock("stop_spectating")

        private val BINDINGS = mapOf(
            InteractionManager.Keys.ATTACK to ATTACK, InteractionManager.Keys.USE to USE_ITEM, InteractionManager.Keys.PICK to PICK,
            InteractionManager.Keys.SPECTATOR_HOTBAR to SPECTATOR_HOTBAR, InteractionManager.Keys.DROP to DROP_ITEM, InteractionManager.Keys.SWAP to SWAP,
        )
    }
}
