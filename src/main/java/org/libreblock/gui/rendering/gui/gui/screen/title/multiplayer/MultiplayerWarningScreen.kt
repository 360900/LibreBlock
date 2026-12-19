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
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.checkbox.SwitchElement
import org.libreblock.gui.rendering.gui.elements.text.FocusableTextElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText

/** The multiplayer safety warning shown before the server list (spec ui/multiplayer-realms section 2.3). */
class MultiplayerWarningScreen(guiRenderer: GUIRenderer) : Menu(guiRenderer, 2 * 150.0f + 8.0f, columnMargin = 8.0f) {
    private val profile = guiRenderer.environment.profiles.eros.server.list
    val check = SwitchElement(guiRenderer, TextComponent(tr("multiplayerWarning.check").message).color(CHECK_COLOR), parent = null) {}

    /** The bold header, a line feed and the warning text (ui/narration 49). */
    override val narrationTitle get() = tr("multiplayerWarning.header").plain + "\n" + message().plain

    init {
        this += TextElement(guiRenderer, TextComponent(tr("multiplayerWarning.header").message).bold(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        this += FocusableTextElement(guiRenderer, message()).apply { prefMaxSize = Vec2f(guiRenderer.scaledSize.x - 100.0f - 2 * PADDING, -1.0f) }
        this += check
        add(ButtonElement(guiRenderer, tr("gui.proceed")) { proceed() }, ButtonElement(guiRenderer, tr("gui.back")) { guiRenderer.gui.pop() })
    }

    private fun tr(key: String) = ScreenText.tr(context, key)

    /** LibreBlock's own warning text: the game's names its publisher. */
    private fun message() = IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("multiplayerWarning.message"))

    fun proceed() {
        if (check.state) {
            profile.skipMultiplayerWarning = true
            GameOptionsManager.save()
        }
        guiRenderer.gui.pop()
        MultiplayerScreen.open(guiRenderer)
    }

    companion object {
        private const val PADDING = 12.0f
        val CHECK_COLOR = RGBColor(0xE0E0E0)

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
