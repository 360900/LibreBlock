/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.gui.rendering.gui.gui.screen.menu.options

import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText

/**
 * The Controls screen (spec ui/screens statement 43, ui/controls statement 80): Mouse Settings and Key Binds open new child screens that return here (spec ui/gaps A3);
 * in keyboard mode the Mouse Settings button takes initial focus (spec ui/gaps A6).
 */
class ControlsSettingsMenu(guiRenderer: GUIRenderer) : OptionsListScreen(guiRenderer, ScreenText.tr(guiRenderer.context, "controls.title")) {
    private val controls = guiRenderer.context.environment.profiles.controls
    private val options get() = GameOptionsManager.options
    val mouseSettings = ButtonElement(guiRenderer, TextComponent(tr("options.mouse_settings").message + "...")) { guiRenderer.gui.push(MouseSettingsMenu(guiRenderer)) }
    val keyBinds = ButtonElement(guiRenderer, TextComponent(tr("controls.keybinds").message + "...")) { guiRenderer.gui.push(KeyBindsScreen(guiRenderer)) }

    init {
        val toggle = controls.toggle
        val sprintWindow = tr("options.sprintWindow").message
        small(
            mouseSettings, keyBinds,
            mode("key.sneak", { toggle.sneak }) { toggle.sneak = it },
            mode("key.sprint", { toggle.sprint }) { toggle.sprint = it },
            mode("key.attack", { toggle.attack }) { toggle.attack = it },
            mode("key.use", { toggle.use }) { toggle.use = it },
            toggle(tr("options.autoJump").message, { controls.autoJump }) { controls.autoJump = it },
            intSlider(sprintWindow, 0, 10, controls.sprintWindow, { if (it == 0) OptionsSpec.off(sprintWindow) else OptionsSpec.generic(sprintWindow, it) }) { controls.sprintWindow = it },
            toggle(tr("options.quitShortcuts").message, { options.quitShortcuts.value }) { options.quitShortcuts.set(it) },
            *listOfNotNull(
                if (PlatformInfo.OS == OSTypes.MAC) toggle(tr("options.ctrlClickEmulatesRightClick").message, { options.ctrlClickEmulatesRightClick.value }) { options.ctrlClickEmulatesRightClick.set(it) } else null,
                toggle(tr("options.operatorItemsTab").message, { controls.interaction.operatorItemsTab }) { controls.interaction.operatorItemsTab = it },
            ).toTypedArray(),
        )
    }

    /** A toggle-capable binding's mode, "Toggle" or "Hold" (ui/controls statement 37). */
    private fun mode(caption: String, get: () -> Boolean, set: (Boolean) -> Unit): ButtonElement {
        fun label() = OptionsSpec.generic(tr(caption).message, tr(if (get()) "options.key.toggle" else "options.key.hold").message)
        lateinit var button: ButtonElement
        button = ButtonElement(guiRenderer, label()) {
            set(!get())
            button.textElement.text = label()
        }
        return button
    }

    companion object : GUIBuilder<LayoutedGUIElement<ControlsSettingsMenu>> {
        override fun build(guiRenderer: GUIRenderer) = LayoutedGUIElement(ControlsSettingsMenu(guiRenderer))
    }
}
