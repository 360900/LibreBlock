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
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.events.input.MouseScrollEvent
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.input.interaction.InteractionManager
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen

class InteractionManagerKeys(
    private val input: InputManager,
    private val interactions: InteractionManager,
) {

    private fun registerAttack() {
        input.bindings.register(ATTACK, KeyBinding(
            KeyActions.CHANGE to setOf(KeyCodes.MOUSE_BUTTON_LEFT),
        )) { interactions.tryAttack(it) }
    }

    private fun registerInteraction() {
        input.bindings.register(USE_ITEM, KeyBinding(
            KeyActions.CHANGE to setOf(KeyCodes.MOUSE_BUTTON_RIGHT),
        )) { if (it) interactions.use.press() else interactions.use.release() }
    }

    private fun registerPick() {
        input.bindings.register(PICK, KeyBinding(
            KeyActions.PRESS to setOf(KeyCodes.MOUSE_BUTTON_MIDDLE),
        )
        ) { interactions.pick.pickItem(false) } // ToDo: Combination for not copying nbt
    }

    private fun registerDrop() {
        // ToDo: This creates a weird condition, because we first drop the stack and then the single item
        // ToDo: Does this swing the arm?
        input.bindings.register(DROP_ITEM_STACK, KeyBinding(
            KeyActions.PRESS to setOf(KeyCodes.KEY_Q),
            KeyActions.MODIFIER to setOf(KeyCodes.KEY_LEFT_CONTROL)
        )) { interactions.drop.dropItem(true) }

        input.bindings.register(DROP_ITEM, KeyBinding(
            KeyActions.PRESS to setOf(KeyCodes.KEY_Q),
        )) { interactions.drop.dropItem(false) }
    }

    private fun registerSpectate() {
        input.bindings.register(STOP_SPECTATING, KeyBinding(
            KeyActions.PRESS to setOf(KeyCodes.KEY_LEFT_SHIFT),
        )) { interactions.spectate.spectate(null) }
    }

    private fun registerHotbar() {
        for (i in 1..PlayerInventory.HOTBAR_SLOTS) {
            input.bindings.register(libreblock("hotbar_slot_$i"), KeyBinding(
                KeyActions.PRESS to setOf(KeyCodes.KEY_CODE_MAP["$i"]!!),
            )) { interactions.hotbar.selectSlot(i - 1) }
        }

        val session = interactions.session
        var currentScrollOffset = 0.0
        input.context.environment.events.listen<MouseScrollEvent> {
            if (input.handler.handler != null) return@listen // a screen consumes it
            currentScrollOffset += it.offset.y

            val limit = input.context.environment.profiles.controls.mouse.scrollSensitivity
            var nextSlot = session.player.items.hotbar
            if (currentScrollOffset >= limit && currentScrollOffset > 0) {
                nextSlot--
            } else if (currentScrollOffset <= -limit && currentScrollOffset < 0) {
                nextSlot++
            } else {
                return@listen
            }
            currentScrollOffset = 0.0
            if (nextSlot < 0) {
                nextSlot = PlayerInventory.HOTBAR_SLOTS - 1
            } else if (nextSlot > PlayerInventory.HOTBAR_SLOTS - 1) {
                nextSlot = 0
            }

            interactions.hotbar.selectSlot(nextSlot)
        }


        input.bindings.register(SWAP, KeyBinding(
            KeyActions.PRESS to setOf(KeyCodes.KEY_F),
        )) { interactions.hotbar.trySwap() }
    }


    fun register() {
        registerAttack()
        registerInteraction()
        registerDrop()
        registerPick()
        registerHotbar()
        registerSpectate()
    }

    fun draw() {
        interactions.draw()
    }

    companion object {
        private val ATTACK = libreblock("attack")
        private val USE_ITEM = libreblock("use_item")
        private val SWAP = libreblock("swap_items")
        private val PICK = libreblock("pick_item")

        private val DROP_ITEM = libreblock("drop_item")
        private val DROP_ITEM_STACK = libreblock("drop_item_stack")

        private val STOP_SPECTATING = libreblock("stop_spectating")
    }
}
