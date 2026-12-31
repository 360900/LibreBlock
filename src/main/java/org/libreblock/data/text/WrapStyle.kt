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

package org.libreblock.data.text

import de.bixilon.kutil.enums.BitEnumSet
import org.libreblock.data.text.events.click.ClickEvent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.RGBAColor

/**
 * How line wrapping reads one part of the legacy text [source]: a reset code gives the empty style there instead of the style of the piece.
 * [color] and [formatting] are what the codes since the last of [resets] set, [link] is the click event of a link found in the part itself.
 */
class WrapStyle(
    val source: Any,
    val resets: Int,
    val color: RGBAColor?,
    val formatting: BitEnumSet<FormattingCodes>,
    val link: ClickEvent?,
) {

    companion object {

        /** [piece] on a line that starts after a break in [start]: when both come from one source text, the style at the break is what its reset codes return to. */
        fun after(start: TextComponent?, piece: TextComponent): TextComponent {
            val wrap = piece.wrap ?: return piece
            val base = start?.wrap ?: return piece
            if (wrap.source !== base.source || wrap.resets == 0) return piece

            val reset = wrap.resets > base.resets
            val inherited = start.takeIf { reset && base.resets == 0 }
            val color = if (reset) inherited?.color ?: base.color else null
            val formatting = wrap.formatting.copy()
            if (reset && wrap.color == null) formatting += inherited?.formatting ?: base.formatting
            val click = inherited?.clickEvent?.takeIf { it !== base.link }

            return TextComponent(piece.message, wrap.color ?: color, formatting, inherited?.font, click ?: wrap.link, inherited?.hoverEvent, inherited?.shadowColor, inherited?.insertion).also {
                it.continuation = piece.continuation
                it.wrap = wrap
                it.cleared = if (wrap.color != null || reset && inherited == null && base.color != null) TextComponent.ALL_CLEARED else inherited?.cleared ?: 0
                it.argument = piece.argument
            }
        }
    }
}
