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

package org.libreblock.gui.rendering.gui.hud.elements.chat

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.commands.CommandCheck
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.click.ClickEvent
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.text.events.hover.EntityHoverEvent
import org.libreblock.data.text.events.hover.HoverEvent
import org.libreblock.data.text.events.hover.ItemHoverEvent
import org.libreblock.data.text.events.hover.TextHoverEvent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec.ChatTag
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ChatModes
import kotlin.math.floor

/** Chat sizes and alphas (spec ui/chat statements 17, 21, 22, 25 and 30). */
object ChatLayout {
    const val VISIBLE = 0.00001f
    const val TOOLTIP_MIN_WIDTH = 200

    /** floor(chat width / chat scale) in double precision, minus 15 with an icon tag; saturates at scale 0. */
    fun wrapWidth(width: Float, scale: Float, tag: ChatTag?) = floor(width.toDouble() / scale.toDouble()).toInt() - (tag?.splitReduction ?: 0)

    /** The unfocused fade, computed in double precision. */
    fun fade(age: Long): Float {
        val t = ((1.0 - age / 200.0) * 10.0).coerceIn(0.0, 1.0)
        return (t * t).toFloat()
    }

    fun alpha(alpha: Float, opacity: Float) = floor(alpha * opacity * 255.0f).toInt().coerceIn(0, 255)

    fun queueAlpha(textOpacity: Float) = alpha(0.5f, textOpacity)

    /** Only the player's own chat visibility option (hidden or commands only) shows the prompt; LibreBlock never limits chat by account or parental settings. */
    fun restrictedPrompt(mode: ChatModes) = if (mode == ChatModes.EVERYTHING) null else "chat_screen.restricted"

    fun tooltipWidth(guiWidth: Int) = maxOf(guiWidth / 2, TOOLTIP_MIN_WIDTH)

    /** Calls [action] with the piece of every glyph of [pieces] hit at ([x], [y]), in drawing order; nothing is hit outside the drawn [bounds]. */
    fun hits(pieces: List<TextComponent>, x: Float, y: Float, bounds: TextLayout.Bounds, glyph: (TextComponent, Int) -> CodePointRenderer, action: (TextComponent) -> Unit) {
        if (Vec2f(x, y) !in bounds) return
        var pen = 0.0f
        for (piece in pieces) {
            val bold = FormattingCodes.BOLD in piece.formatting
            val italic = FormattingCodes.ITALIC in piece.formatting
            TextLayout.forEachCodePoint(TextLayout.glyphs(piece)) { _, _, codePoint ->
                val drawn = glyph(piece, codePoint)
                if (TextLayout.hit(drawn, pen, bold, italic, piece.shadowColor != 0, x, y)) action(piece)
                pen += drawn.getAdvance(bold)
                true
            }
        }
    }

    /** The styles chat clicks act on: a click event, or with Shift also an insertion. */
    fun clickable(style: TextComponent, shift: Boolean) = style.clickEvent != null || shift && style.insertion != null

    /** Page Up and Page Down scroll by lines per page minus 1 (statement 25). */
    fun pageStep(perPage: Int) = perPage - 1

    /** The tooltip of [event] (statement 30): show_text its text, show_entity its lines only with [advanced] tooltips, show_item the event itself, shown as an item tooltip. */
    fun hoverTooltip(event: HoverEvent?, advanced: Boolean, translator: Translator?): Any? = when (event) {
        is TextHoverEvent -> event.text
        is EntityHoverEvent -> if (advanced) event.tooltip(translator) else null
        is ItemHoverEvent -> event
        else -> null
    }

    /** A left click on [style] (statement 32): with Shift only the insertion acts and the click is not consumed; otherwise the click event runs and consumes it. */
    fun click(style: TextComponent?, shift: Boolean) = if (shift) Click(style?.insertion, null) else Click(null, style?.clickEvent)

    data class Click(val insertion: String?, val event: ClickEvent?)

    enum class LinkActions { NOTHING, CONFIRM, OPEN }

    fun link(webLinks: Boolean, prompt: Boolean) = when {
        !webLinks -> LinkActions.NOTHING
        prompt -> LinkActions.CONFIRM
        else -> LinkActions.OPEN
    }

    /** The confirmation message key and accept button key of a run_command check from chat, null when it is sent at once. */
    fun commandConfirmation(result: CommandCheck.Results): Pair<String, String>? = when (result) {
        CommandCheck.Results.NO_ISSUES -> null
        CommandCheck.Results.PARSE_ERRORS -> Pair("multiplayer.confirm_command.parse_errors", "multiplayer.confirm_command.run_command")
        CommandCheck.Results.PERMISSIONS_REQUIRED -> Pair("multiplayer.confirm_command.permissions_required", "multiplayer.confirm_command.run_command")
        CommandCheck.Results.SIGNATURE_REQUIRED -> Pair("multiplayer.confirm_command.signature_required", "chat.copy")
    }
}
