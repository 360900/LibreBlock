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

package org.libreblock.gui.rendering.gui.gui.screen.title.connect

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.URLConfirmationDialog
import org.libreblock.gui.rendering.gui.gui.screen.spec.ConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Disconnected
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.util.system.SystemUtil
import java.net.URI
import java.nio.file.Path

/** The disconnected screen; LibreBlock adds Reconnect above the other buttons, and Sign in again after an expired sign-in. */
class DisconnectedScreen(
    guiRenderer: GUIRenderer,
    val titleText: ChatComponent,
    val reasonText: ChatComponent,
    label: Any,
    retry: (() -> Unit)? = null,
    reportLink: URI? = null,
    reports: Path? = null,
    signIn: (() -> Unit)? = null,
    back: () -> Unit,
) : SpecScreen(guiRenderer) {
    override val narrationTitle get() = WidgetNarration.join(titleText.plain, reasonText.plain)
    private val title = add(TextElement(guiRenderer, titleText, background = null, properties = TextRenderProperties(charSpacing = CharSpacing.VERTICAL)))
    private val reason = add(TextElement(guiRenderer, reasonText, background = null, properties = ConfirmScreen.WRAPPED))
    private val reconnect = retry?.let { button(tr("session.kick.reconnect_button"), Disconnected.BUTTON_WIDTH) { it() } }
    val report = reportLink?.let { button(tr("gui.report_to_server"), Disconnected.BUTTON_WIDTH) { URLConfirmationDialog(guiRenderer, it.toString()).show() } }
    val openReports = reports?.let { button(tr("gui.open_report_dir"), Disconnected.BUTTON_WIDTH) { SystemUtil.api?.openFile(it.toFile()) } }
    val signIn = signIn?.let { button(tr("session.kick.sign_in_again_button"), Disconnected.BUTTON_WIDTH) { it() } }
    val back = button(label, Disconnected.BUTTON_WIDTH) { back() }
    private val buttons: List<Element> = listOfNotNull(reconnect, this.signIn, report, openReports, this.back)

    init {
        canPop = false
    }

    override fun layout(width: Int, height: Int) {
        reason.prefMaxSize = Vec2f(width - 50, -1)
        val heights = listOf(title.size.y.toInt() + 2 * Disconnected.TITLE_PADDING, reason.size.y.toInt() + 2 * Disconnected.TITLE_PADDING) + buttons.map { ScreenSpec.BUTTON_HEIGHT + 2 * Disconnected.BUTTON_PADDING }
        var y = ScreenSpec.alignY(height, heights.sum())
        move(title, ScreenSpec.alignX(width, title.size.x.toInt()), y + Disconnected.TITLE_PADDING)
        y += heights[0]
        move(reason, ScreenSpec.alignX(width, reason.size.x.toInt()), y + Disconnected.TITLE_PADDING)
        y += heights[1]
        for (button in buttons) {
            move(button, ScreenSpec.alignX(width, Disconnected.BUTTON_WIDTH), y + Disconnected.BUTTON_PADDING)
            y += ScreenSpec.BUTTON_HEIGHT + 2 * Disconnected.BUTTON_PADDING
        }
    }

    companion object {
        fun open(guiRenderer: GUIRenderer, title: ChatComponent, reason: ChatComponent, label: Any, retry: (() -> Unit)? = null, reportLink: URI? = null, reports: Path? = null, signIn: (() -> Unit)? = null, back: () -> Unit) {
            guiRenderer.gui.clear()
            guiRenderer.gui.push(DisconnectedScreen(guiRenderer, title, reason, label, retry, reportLink, reports, signIn, back))
        }
    }
}
