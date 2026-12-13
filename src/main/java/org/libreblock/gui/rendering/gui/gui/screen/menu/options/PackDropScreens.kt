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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.screen.spec.ConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.PackScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.util.system.SystemUtil
import java.net.URI

/** The alert listing dropped files that are no packs (spec ui/pack-selection statements 32 and 33); Back returns, Escape closes every screen without committing. */
class PackAlertScreen(guiRenderer: GUIRenderer, val title: ChatComponent, message: ChatComponent) : SpecScreen(guiRenderer), EscapeHandler {
    val message = add(TextElement(guiRenderer, message, background = null, properties = ConfirmScreen.WRAPPED))
    val back = button(tr("gui.back")) { close() }
    override val narrationTitle get() = WidgetNarration.join(title.plain, message.chatComponent.plain)

    private val lines get() = if (message.chatComponent.message.isEmpty()) 0 else message.info.lines.size

    override fun layout(width: Int, height: Int) {
        message.prefMaxSize = Vec2f(width - 50, Short.MAX_VALUE.toInt())
        move(message, ScreenSpec.alignX(width, message.size.x.toInt()), PackScreenSpec.ALERT_MESSAGE)
        PackScreenSpec.alertButton(width, height, lines).let { move(back, it.x, it.y) }
    }

    override fun drawForeground(canvas: HudCanvas) {
        canvas.text(title, ScreenSpec.centeredLeft(width / 2, canvas.width(title)), PackScreenSpec.ALERT_TITLE)
    }

    override fun onEscape() {
        val self = guiRenderer.gui.find(this) ?: return
        guiRenderer.gui.rearrange { it.retainAll { element -> element === self } }
        close()
    }
}

/** The warning shown when a dropped pack is or holds a symbolic link that is not allowed (statement 34). */
/** The link warning of spec ui/pack-selection statement 34; the world variant (ui/world-list statement 55) runs its caller's return action on Back and Escape. */
class SymlinkWarningScreen(guiRenderer: GUIRenderer, kind: String = "pack", private val onBack: SymlinkWarningScreen.() -> Unit = { close() }) : SpecScreen(guiRenderer), EscapeHandler {
    private val title = TextComponent(tr("symlink_warning.title.$kind").message).bold()
    val message = add(TextElement(guiRenderer, tr("symlink_warning.message.$kind", HELP), background = null, properties = ConfirmScreen.WRAPPED))
    override val narrationTitle get() = WidgetNarration.join(title.plain, message.chatComponent.plain)
    val buttons = listOf(
        button(tr("chat.link.open"), PackScreenSpec.WARNING_BUTTON) { SystemUtil.api?.openURL(URI(HELP).toURL()) },
        button(tr("gui.copy_link_to_clipboard"), PackScreenSpec.WARNING_BUTTON) { SystemUtil.api?.setClipboard(HELP) },
        button(tr("gui.back"), PackScreenSpec.WARNING_BUTTON) { onBack() },
    )

    override fun onEscape() = onBack()

    private fun place(width: Int, height: Int): PackScreenSpec.Warning {
        message.prefMaxSize = Vec2f(width - 50, Short.MAX_VALUE.toInt())
        return PackScreenSpec.warning(width, height, HudCanvas.width(guiRenderer, title), message.size.x.toInt(), message.info.lines.size)
    }

    override fun layout(width: Int, height: Int) {
        val layout = place(width, height)
        move(message, layout.message.x, layout.message.y)
        for ((index, button) in buttons.withIndex()) move(button, layout.buttons[index].x, layout.buttons[index].y)
    }

    override fun drawForeground(canvas: HudCanvas) {
        place(width, height).title.let { canvas.text(title, it.x, it.y) }
    }

    companion object {
        /** LibreBlock's own page about linked packs. */
        const val HELP = "https://github.com/360900/LibreBlock/blob/HEAD/doc/Symlinks.md"
    }
}
