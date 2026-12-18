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


package org.libreblock.gui.rendering.font.types.font

import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.types.FontType

/**
 * The default font without glyphs that have a suspicious advance, as the chat input uses it
 */
class FilteredFont(private val manager: () -> FontManager) : FontType {

    val delegate: FontType get() = manager().default
    override val codePoints get() = delegate.codePoints
    override val missingGlyph get() = delegate.missingGlyph

    override fun get(codePoint: Int): CodePointRenderer? = when (val font = delegate) {
        is Font -> font.getFiltered(codePoint)
        else -> font[codePoint]
    }
}
