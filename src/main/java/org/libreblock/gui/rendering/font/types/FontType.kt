/*
 * LibreBlock
 * Copyright (C) 2020-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.font.types

import it.unimi.dsi.fastutil.ints.IntSet
import it.unimi.dsi.fastutil.ints.IntSets
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer

interface FontType {
    /** The code points this provider declares */
    val codePoints: IntSet get() = IntSets.EMPTY_SET

    val missingGlyph: CodePointRenderer? get() = null

    /** The glyph pages this provider draws from */
    fun sheets(): List<GlyphSheet> = emptyList()

    operator fun get(codePoint: Int): CodePointRenderer?
}
