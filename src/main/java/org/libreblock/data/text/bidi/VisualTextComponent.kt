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


package org.libreblock.data.text.bidi

import de.bixilon.kutil.enums.BitEnumSet
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.click.ClickEvent
import org.libreblock.data.text.events.hover.HoverEvent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.RGBAColor

/**
 * Text that is already in visual order, so it is not reordered again (for example when lines of it are rendered)
 */
class VisualTextComponent(
    message: Any?,
    color: RGBAColor?,
    formatting: BitEnumSet<FormattingCodes>,
    font: ResourceLocation?,
    clickEvent: ClickEvent?,
    hoverEvent: HoverEvent?,
    shadowColor: Int? = null,
    insertion: String? = null,
    val rightToLeft: Boolean = false,
) : TextComponent(message, color, formatting, font, clickEvent, hoverEvent, shadowColor, insertion) {

    override fun copy(message: Any?, color: RGBAColor?, formatting: BitEnumSet<FormattingCodes>, clickEvent: ClickEvent?, hoverEvent: HoverEvent?, font: ResourceLocation?) = VisualTextComponent(message, color, formatting, font, clickEvent, hoverEvent, shadowColor, insertion, rightToLeft).also { it.continuation = continuation; it.cleared = cleared }
}
