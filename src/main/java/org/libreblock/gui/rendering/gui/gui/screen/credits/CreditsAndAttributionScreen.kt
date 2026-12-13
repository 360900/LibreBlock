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
package org.libreblock.gui.rendering.gui.gui.screen.credits

import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.CreditsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.URLConfirmationDialog
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import java.net.URI

/** Credits, attribution and licenses (spec ui/title-loading, statement 25); Attribution shows LibreBlock's own credits page, Licenses links its license. */
class CreditsAndAttributionScreen(guiRenderer: GUIRenderer) : SpecScreen(guiRenderer) {
    override val narrationTitle get() = tr("credits_and_attribution.screen.title").plain
    val credits = button(tr("credits_and_attribution.button.credits"), WIDTH) { CreditsRollScreen.open(guiRenderer, poem = false) }
    val attribution = button(tr("credits_and_attribution.button.attribution"), WIDTH) { CreditsScreen.open(guiRenderer) }
    val licenses = button(tr("credits_and_attribution.button.licenses"), WIDTH) { URLConfirmationDialog(guiRenderer, URI(LICENSES).toURL()).show() }
    private val done = button(tr("gui.done"), 200) { guiRenderer.gui.pop() }

    override fun layout(width: Int, height: Int) {
        val layout = ScreenSpec.HeaderFooter(width, height)
        val stack = 3 * ScreenSpec.BUTTON_HEIGHT + 2 * SPACING
        var y = layout.header + ScreenSpec.alignY(layout.contentHeight, stack)
        for (button in listOf(credits, attribution, licenses)) {
            move(button, layout.centerX(WIDTH), y)
            y += ScreenSpec.BUTTON_HEIGHT + SPACING
        }
        move(done, layout.centerX(200), layout.footerButtonY)
    }

    override fun drawForeground(canvas: HudCanvas) {
        val title = tr("credits_and_attribution.screen.title")
        canvas.text(title, ScreenSpec.centeredLeft(width / 2, canvas.width(title)), ScreenSpec.HeaderFooter(width, height).titleY)
    }

    companion object : GUIBuilder<LayoutedGUIElement<CreditsAndAttributionScreen>> {
        const val WIDTH = 210
        const val SPACING = 8
        const val LICENSES = "https://github.com/360900/LibreBlock/blob/HEAD/LICENSE.md"

        override fun build(guiRenderer: GUIRenderer) = LayoutedGUIElement(CreditsAndAttributionScreen(guiRenderer))
    }
}
