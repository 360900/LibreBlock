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

package org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.client.server.ServerPinger
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.checkbox.SwitchElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu

/** The multiplayer safety warning shown before the server list (spec ui/multiplayer-realms section 2.3). */
class MultiplayerWarningScreen(guiRenderer: GUIRenderer) : Menu(guiRenderer, 2 * 150.0f + 8.0f, columnMargin = 8.0f) {
    private val profile = guiRenderer.environment.profiles.eros.server.list
    val check = SwitchElement(guiRenderer, ServerPinger.translate("multiplayerWarning.check"), parent = null) {}

    /** The bold header, a line feed and the warning text (ui/narration 49). */
    override val narrationTitle get() = ServerPinger.translate("multiplayerWarning.header").plain + "\n" + ServerPinger.translate("multiplayerWarning.message").plain

    init {
        this += TextElement(guiRenderer, TextComponent(ServerPinger.translate("multiplayerWarning.header").message).bold(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        this += TextElement(guiRenderer, ServerPinger.translate("multiplayerWarning.message"), background = null).apply { prefMaxSize = Vec2f(guiRenderer.scaledSize.x - 100.0f - 2 * PADDING, -1.0f) }
        this += check
        add(ButtonElement(guiRenderer, "gui.proceed".i18n()) { proceed() }, ButtonElement(guiRenderer, "gui.back".i18n()) { guiRenderer.gui.pop() })
    }

    fun proceed() {
        if (check.state) profile.skipMultiplayerWarning = true
        guiRenderer.gui.pop()
        MultiplayerScreen.open(guiRenderer)
    }

    companion object {
        private const val PADDING = 12.0f

        /** Opens the server list, behind the safety warning unless it was skipped. */
        fun openMultiplayer(guiRenderer: GUIRenderer) {
            if (guiRenderer.environment.profiles.eros.server.list.skipMultiplayerWarning) {
                MultiplayerScreen.open(guiRenderer)
                return
            }
            guiRenderer.gui.push(MultiplayerWarningScreen(guiRenderer))
        }
    }
}
