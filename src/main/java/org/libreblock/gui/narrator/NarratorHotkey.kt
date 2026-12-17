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

package org.libreblock.gui.narrator

import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatElement

interface NarratorSync {
    fun syncNarrator()
}

/** Ctrl+B cycles the narrator mode (ui/social-accessibility 2.3). */
object NarratorHotkey {
    val BINDING = libreblock("narrator")

    fun binding(os: OSTypes = PlatformInfo.OS) = KeyBinding(
        KeyActions.MODIFIER to setOf(if (os == OSTypes.MAC) KeyCodes.KEY_LEFT_SUPER else KeyCodes.KEY_LEFT_CONTROL),
        KeyActions.PRESS to setOf(KeyCodes.KEY_B),
        ignoreConsumer = true,
    )

    fun register(guiRenderer: GUIRenderer) {
        guiRenderer.context.input.bindings.register(BINDING, binding()) { if (it) guiRenderer.context.queue += { press(guiRenderer) } }
    }

    private fun typing(guiRenderer: GUIRenderer): Boolean {
        val top = (guiRenderer.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout ?: return false
        return top is ChatElement || (top is EditScreen && top.focused?.element is TextInputElement) || (top is Menu && top.typing) || (top is SpecScreen && top.typing)
    }

    fun press(guiRenderer: GUIRenderer) {
        val narrator = guiRenderer.context.narrator
        val previous = narrator.mode
        if (!narrator.hotkey(guiRenderer.environment.profiles.gui.accessibility.narratorHotkey, false, typing(guiRenderer))) return
        val narration = guiRenderer.gui.narration
        val screen = narration.screen ?: return
        (screen as? NarratorSync)?.syncNarrator()
        if (previous == NarratorModes.OFF) narration.enabled(NarrationTriggers.KEYBOARD)
        narration.keyboardAction()
    }
}
