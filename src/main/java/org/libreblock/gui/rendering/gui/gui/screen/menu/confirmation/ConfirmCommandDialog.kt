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

package org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.commands.arguments.UnattendedCommandOutcome
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatElement
import org.libreblock.util.system.SystemUtil

/** Rule 13: Confirmation screen for unattended commands. */
class ConfirmCommandDialog(
    guiRenderer: GUIRenderer,
    val outcome: UnattendedCommandOutcome.Confirm,
    private val followUp: (() -> Unit)? = null,
) : Menu(guiRenderer) {

    private fun tr(key: String, vararg args: Any?): ChatComponent {
        val language = guiRenderer.context.session?.language ?: return TextComponent(key)
        return language.forceTranslate(minecraft(key), *args)
    }

    private val title = tr(outcome.titleKey)
    private val body = tr(outcome.messageKey, TextComponent(outcome.command).color(ChatColors.YELLOW))

    override val narrationTitle get() = WidgetNarration.join(title.plain, body.plain)

    fun show() {
        guiRenderer.gui.push(this)
    }

    fun close() {
        guiRenderer.gui.pop()
    }

    init {
        add(TextElement(guiRenderer, title, background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 1.5f)))
        add(TextElement(guiRenderer, body, background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER)))
        add(SpacerElement(guiRenderer, Vec2f(0, 30)))

        val primary = when (val btn = outcome.primaryButton) {
            is UnattendedCommandOutcome.Confirm.PrimaryButton.RunCommand -> {
                ButtonElement(guiRenderer, tr(btn.key)) {
                    guiRenderer.context.requireSession().secureChat.sendUnsignedCommand(outcome.command)
                    close()
                    followUp?.invoke()
                }
            }

            is UnattendedCommandOutcome.Confirm.PrimaryButton.SuggestCommand -> {
                ButtonElement(guiRenderer, tr(btn.key)) {
                    close()
                    ChatElement.open(guiRenderer, btn.chatText)
                }
            }

            is UnattendedCommandOutcome.Confirm.PrimaryButton.CopyToClipboard -> {
                ButtonElement(guiRenderer, tr("chat.copy")) {
                    SystemUtil.api?.setClipboard(btn.copyText)
                    close()
                    followUp?.invoke()
                }
            }
        }
        add(primary)
        add(ButtonElement(guiRenderer, tr(outcome.cancelButtonKey)) {
            close()
        })
    }
}
