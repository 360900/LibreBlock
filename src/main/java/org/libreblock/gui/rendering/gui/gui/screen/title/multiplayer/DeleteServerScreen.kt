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

package org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer

import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.spec.ConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText

/** The delete server confirmation (spec ui/multiplayer-realms 2.8, ui/screens statement 27); Escape cancels. */
object DeleteServerScreen {

    fun open(guiRenderer: GUIRenderer, name: String, onDelete: () -> Unit): ConfirmScreen {
        val context = guiRenderer.context
        lateinit var screen: ConfirmScreen
        screen = ConfirmScreen(guiRenderer, ScreenText.tr(context, "selectServer.deleteQuestion"), ScreenText.tr(context, "selectServer.deleteWarning", name), ScreenText.tr(context, "selectServer.deleteButton"), ScreenText.tr(context, "gui.cancel")) { delete ->
            if (delete) onDelete()
            screen.close()
        }
        guiRenderer.gui.push(screen)
        return screen
    }
}
