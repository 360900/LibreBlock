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

package org.libreblock.gui.rendering.gui.gui.screen.title.mods

import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.AbstractConfirmationMenu

class PackConfirmScreen(
    guiRenderer: GUIRenderer,
    title: Any,
    message: Any,
    private val yes: Any = PackTexts.text("gui.yes"),
    private val onConfirm: () -> Unit,
) : AbstractConfirmationMenu(guiRenderer, title, message) {

    override fun createButtons() = arrayOf(ButtonElement(guiRenderer, yes) {
        close()
        onConfirm()
    })

    init {
        initButtons()
    }
}
