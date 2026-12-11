/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.gui.rendering.font.types.empty

import de.bixilon.kutil.json.JsonObject
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import it.unimi.dsi.fastutil.ints.IntSet
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.factory.FontCodecException
import org.libreblock.gui.rendering.font.types.factory.FontCodecException.Companion.codePoint
import org.libreblock.gui.rendering.font.types.factory.FontTypeFactory

class EmptyFontType(
    val chars: Int2ObjectOpenHashMap<EmptyCodeRenderer>,
) : FontType {
    override val codePoints: IntSet get() = chars.keys

    override fun get(codePoint: Int): CodePointRenderer? {
        return chars[codePoint]
    }

    companion object : FontTypeFactory<EmptyFontType> {
        override val identifier = minecraft("space")

        override fun validate(data: JsonObject) {
            load(data)
        }

        override fun build(context: RenderContext, manager: FontManager, data: JsonObject) = EmptyFontType(load(data))

        fun load(data: JsonObject): Int2ObjectOpenHashMap<EmptyCodeRenderer> {
            val advances = data["advances"] as? Map<*, *> ?: throw FontCodecException("advances missing")

            val spaces = Int2ObjectOpenHashMap<EmptyCodeRenderer>(advances.size)
            for ((char, advance) in advances) {
                if (advance !is Number) throw FontCodecException("Advance of $char is not a number: $advance")
                spaces[char.codePoint()] = EmptyCodeRenderer(advance.toFloat())
            }
            spaces.trim()

            return spaces
        }

        fun of(vararg advances: Pair<Int, Float>) = EmptyFontType(Int2ObjectOpenHashMap<EmptyCodeRenderer>().apply { for ((codePoint, advance) in advances) this[codePoint] = EmptyCodeRenderer(advance) })
    }
}
