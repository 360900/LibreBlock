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

package org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.profile.profiles.other.OtherProfileManager
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.URLConfirmationDialog
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.util.system.SystemUtil

/** Asks once before the singleplayer server is downloaded; accepting stores the consent and continues, Cancel and Escape run [onCancel]. */
class ServerDownloadScreen(
    guiRenderer: GUIRenderer,
    private val onCancel: () -> Unit,
    private val onAccept: () -> Unit,
) : Menu(guiRenderer, PREFERRED_WIDTH), EscapeHandler {

    init {
        this += TextElement(guiRenderer, "singleplayer.download.title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 10.0f))
        this += TextElement(guiRenderer, "singleplayer.download.text".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 10.0f))
        this += TextElement(guiRenderer, "singleplayer.download.eula".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        this += ButtonElement(guiRenderer, "singleplayer.download.eula.open".i18n()) { openEula() }
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 10.0f))
        add(
            ButtonElement(guiRenderer, "singleplayer.download.accept".i18n()) { accept() },
            ButtonElement(guiRenderer, ScreenText.tr(context, "gui.cancel")) { cancel() },
        )
    }

    private fun openEula() {
        if (!guiRenderer.environment.profiles.gui.confirmation.openURL) {
            SystemUtil.api?.openURL(EULA)
            return
        }
        URLConfirmationDialog(guiRenderer, EULA).show()
    }

    /** Leaves only once the next screen is shown: the screen below reloads when it becomes current. */
    private fun accept() {
        OtherProfileManager.selected.singleplayer.eula = true
        val self = guiRenderer.gui.find(this)
        onAccept()
        self?.let { guiRenderer.gui.rearrange { stack -> stack.remove(it) } }
    }

    private fun cancel() {
        guiRenderer.gui.pop()
        onCancel()
    }

    override fun onEscape() = cancel()

    companion object {
        const val EULA = "https://aka.ms/MinecraftEULA"
        private const val PREFERRED_WIDTH = 320.0f

        val accepted: Boolean get() = OtherProfileManager.selected.singleplayer.eula

        fun open(guiRenderer: GUIRenderer, onCancel: () -> Unit = {}, onAccept: () -> Unit) {
            if (accepted) return onAccept()
            guiRenderer.gui.push(ServerDownloadScreen(guiRenderer, onCancel, onAccept))
        }
    }
}
