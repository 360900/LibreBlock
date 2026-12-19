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

package org.libreblock.gui.rendering.input.key

import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIElement
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.KeyBindsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.VideoSettingsMenu
import org.libreblock.gui.rendering.system.window.Window
import org.libreblock.util.MonotonicClock

object DefaultKeyBindings {
    val SCREENSHOT = libreblock("take_screenshot")
    val FULLSCREEN = libreblock("toggle_fullscreen")
    val FRIENDS = libreblock("friends")

    /** Dispatched on press before the open screen handles the key. */
    val HOTKEYS = setOf(SCREENSHOT, FULLSCREEN)

    /** The global keys LibreBlock has; friends is listed but does nothing because the client has no friends service. */
    val GLOBAL = listOf("key.fullscreen", "key.screenshot", "key.friends")

    private fun canTriggerGlobal(context: RenderContext): Boolean {
        val top = context.renderer[GUIRenderer]?.gui?.elementOrder?.firstOrNull()
        val controlsOpen = (top as? LayoutedGUIElement<*>)?.layout is KeyBindsScreen
        val isMouse = GlobalHotkeyGuard.isMouseKey(context.input.lastKeyCode)
        return GlobalHotkeyGuard.canTrigger(
            f3Down = context.input.isDebugModifierDown(),
            controlsScreenOpen = controlsOpen,
            lastSelectionMs = context.input.lastKeybindSelectionMs,
            nowMs = MonotonicClock.millis,
            isMouse = isMouse,
            overlayOpen = context.overlayActive,
        )
    }

    fun register(context: RenderContext) {
        val bindings = context.input.bindings
        val window = context.window

        bindings.register(SCREENSHOT, KeyBinding(
            KeyActions.PRESS to setOf(KeyCodes.KEY_F2),
            ignoreConsumer = true,
        )) {
            if (!canTriggerGlobal(context)) return@register
            context.input.globalKeyHandled = true
            context.queue += { context.screenshotTaker.takeScreenshot() }
        }


        bindings.register(FULLSCREEN, KeyBinding(
            KeyActions.PRESS to setOf(KeyCodes.KEY_F11),
            ignoreConsumer = true,
        )) {
            if (!canTriggerGlobal(context)) return@register
            context.input.globalKeyHandled = true
            toggleFullscreen(context)
        }

        bindings.register(FRIENDS, KeyBinding(
            KeyActions.PRESS to setOf(KeyCodes.KEY_O),
            ignoreConsumer = true,
        )) {}
    }

    /** F11 on [context]: requests the flipped state for the next frame and refreshes open video settings screens. */
    fun toggleFullscreen(context: RenderContext) {
        context.requestedFullscreen = toggleFullscreen(context.window, context.requestedFullscreen)
        refreshVideoSettings(context)
    }

    /** F11: flips the requested fullscreen state and the saved option, without any chat feedback; [applyFullscreen] changes the window. */
    fun toggleFullscreen(window: Window, requested: Boolean?): Boolean {
        val next = !(requested ?: window.fullscreen)
        GameOptionsManager.options.fullscreen.set(next)
        return next
    }

    /** Applies [requested] to the window; a failed change reverts the option to the actual state and returns false. */
    fun applyFullscreen(window: Window, requested: Boolean): Boolean {
        window.fullscreen = requested
        if (window.fullscreen == requested) return true
        GameOptionsManager.options.fullscreen.set(window.fullscreen)
        return false
    }

    /** Applies the state F11 requested, at the start of a frame. */
    fun applyFullscreen(context: RenderContext) {
        val requested = context.requestedFullscreen ?: return
        context.requestedFullscreen = null
        if (!applyFullscreen(context.window, requested)) refreshVideoSettings(context)
    }

    /** Refreshes every open video settings screen, also one under a child screen. */
    fun refreshVideoSettings(screens: List<GUIElement>) {
        for (screen in screens.toList()) ((screen as? LayoutedGUIElement<*>)?.layout as? VideoSettingsMenu)?.refresh()
    }

    fun refreshVideoSettings(context: RenderContext) {
        context.renderer[GUIRenderer]?.gui?.elementOrder?.let { refreshVideoSettings(it) }
    }
}
