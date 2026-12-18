/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.spec

import org.libreblock.gui.rendering.gui.gui.screen.TerrainScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerScreen
import org.libreblock.gui.rendering.gui.gui.screen.credits.CreditsRollScreen
import org.libreblock.gui.rendering.gui.gui.screen.edit.LecternScreen
import org.libreblock.gui.rendering.gui.gui.screen.edit.SignEditScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.AbstractConfirmationMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.ChatConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.ConfirmCommandDialog
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.WaitingScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.RespawnMenu
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatElement

/** Screen pause flags, the portal rule and the interruption check of spec other/gaps-6 Part 1. */
object ScreenInterruption {

    /** Statement 2. */
    fun pauses(screen: Any): Boolean = when (screen) {
        is TitleScreen, is TerrainScreen, is RespawnMenu, is ChatElement, is ContainerScreen<*>, is LecternScreen, is SignEditScreen, is GameModeSwitcherScreen, is WaitingScreen -> false
        is CreditsRollScreen -> !screen.poem
        is DialogScreen -> screen.pause
        else -> true
    }

    /** Statement 4. */
    fun allowedInPortal(screen: Any) = screen is ChatElement || screen is RespawnMenu || screen is CreditsRollScreen || pauses(screen)

    fun confirmation(screen: Any) = screen is ConfirmScreen || screen is AbstractConfirmationMenu || screen is ChatConfirmScreen || screen is DialogConfirmScreen || screen is ConfirmCommandDialog

    /** Statement 5: [closesOnEscape] is whether [screen] closes on Escape now, null for no screen. */
    fun interruptible(screen: Any?, closesOnEscape: Boolean, teardown: Boolean): Boolean {
        if (teardown) return false
        return when {
            screen == null || screen is TitleScreen -> true
            confirmation(screen) -> false
            screen is DialogScreen -> screen.dialog.canCloseWithEscape
            screen is ContainerScreen<*> || screen is ChatElement -> true
            else -> closesOnEscape
        }
    }
}
