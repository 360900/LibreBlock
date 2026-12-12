/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation

import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.util.system.SystemUtil
import java.net.URL

/** The untrusted link confirmation (spec ui/chat statement 35, ui/multiplayer-realms section 8.6); [trusted] is the variant of spec ui/world-list statement 60. */
class URLConfirmationDialog(
    guiRenderer: GUIRenderer,
    val url: URL,
    trusted: Boolean = false,
    private val onDone: () -> Unit = {},
) : ChatConfirmScreen(
    guiRenderer,
    ScreenText.tr(guiRenderer.context, if (trusted) "chat.link.confirmTrusted" else "chat.link.confirm"),
    TextComponent(url.toString()),
    if (trusted) null else ScreenText.tr(guiRenderer.context, "chat.link.warning"),
    ChatConfirmScreen.LINK_BUTTON_WIDTH,
    listOf(
        ScreenText.tr(guiRenderer.context, if (trusted) "chat.link.open" else "gui.yes") to { SystemUtil.api?.openURL(url); close(guiRenderer, onDone) },
        ScreenText.tr(guiRenderer.context, "chat.copy") to { SystemUtil.api?.setClipboard(url.toString()); close(guiRenderer, onDone) },
        ScreenText.tr(guiRenderer.context, if (trusted) "gui.cancel" else "gui.no") to { close(guiRenderer, onDone) },
    ),
), EscapeHandler {

    fun close() = close(guiRenderer, onDone)

    override fun onEscape() = close()

    private companion object {
        fun close(guiRenderer: GUIRenderer, onDone: () -> Unit) {
            guiRenderer.gui.pop()
            onDone()
        }
    }
}
