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

package org.libreblock.gui.rendering.gui.widgets

/** A piece of a sprite: destination rectangle and source rectangle in sprite pixels */
data class SpritePiece(val x: Int, val y: Int, val width: Int, val height: Int, val u0: Int, val v0: Int, val u1: Int, val v1: Int)

sealed interface GuiSpriteScaling {
    fun pieces(x: Int, y: Int, width: Int, height: Int, spriteWidth: Int, spriteHeight: Int): List<SpritePiece>

    data object Stretch : GuiSpriteScaling {
        override fun pieces(x: Int, y: Int, width: Int, height: Int, spriteWidth: Int, spriteHeight: Int) =
            listOf(SpritePiece(x, y, width, height, 0, 0, spriteWidth, spriteHeight))
    }

    data class Tile(val width: Int, val height: Int) : GuiSpriteScaling {
        override fun pieces(x: Int, y: Int, width: Int, height: Int, spriteWidth: Int, spriteHeight: Int): List<SpritePiece> {
            val pieces: MutableList<SpritePiece> = mutableListOf()
            tile(pieces, x, y, width, height, 0, 0, this.width, this.height)
            return pieces
        }
    }

    data class NineSlice(val width: Int, val height: Int, val left: Int, val top: Int, val right: Int, val bottom: Int, val stretchInner: Boolean = false) : GuiSpriteScaling {
        init {
            require(width > 0 && height > 0) { "Nine slice size must be positive" }
            require(left >= 0 && top >= 0 && right >= 0 && bottom >= 0) { "Nine slice borders must be non-negative" }
            require(left.toLong() + right.toLong() < width.toLong() && top.toLong() + bottom.toLong() < height.toLong()) { "Nine slice borders too large" }
        }

        override fun pieces(x: Int, y: Int, width: Int, height: Int, spriteWidth: Int, spriteHeight: Int): List<SpritePiece> {
            val w = this.width
            val h = this.height
            if (width == w && height == h) return listOf(SpritePiece(x, y, width, height, 0, 0, w, h))
            val l = minOf(left, width / 2)
            val r = minOf(right, width / 2)
            val t = minOf(top, height / 2)
            val b = minOf(bottom, height / 2)
            val pieces: MutableList<SpritePiece> = mutableListOf()
            if (height == h) {
                copy(pieces, x, y, l, height, 0, 0)
                inner(pieces, x + l, y, width - l - r, height, l, 0, w - l - r, h)
                copy(pieces, x + width - r, y, r, height, w - r, 0)
                return pieces
            }
            if (width == w) {
                copy(pieces, x, y, width, t, 0, 0)
                inner(pieces, x, y + t, width, height - t - b, 0, t, w, h - t - b)
                copy(pieces, x, y + height - b, width, b, 0, h - b)
                return pieces
            }
            val cw = width - l - r
            val ch = height - t - b
            val sw = w - l - r
            val sh = h - t - b
            copy(pieces, x, y, l, t, 0, 0)
            inner(pieces, x + l, y, cw, t, l, 0, sw, t)
            copy(pieces, x + width - r, y, r, t, w - r, 0)
            inner(pieces, x, y + t, l, ch, 0, t, l, sh)
            inner(pieces, x + l, y + t, cw, ch, l, t, sw, sh)
            inner(pieces, x + width - r, y + t, r, ch, w - r, t, r, sh)
            copy(pieces, x, y + height - b, l, b, 0, h - b)
            inner(pieces, x + l, y + height - b, cw, b, l, h - b, sw, b)
            copy(pieces, x + width - r, y + height - b, r, b, w - r, h - b)
            return pieces
        }

        private fun copy(pieces: MutableList<SpritePiece>, x: Int, y: Int, width: Int, height: Int, u: Int, v: Int) {
            if (width <= 0 || height <= 0) return
            pieces += SpritePiece(x, y, width, height, u, v, u + width, v + height)
        }

        private fun inner(pieces: MutableList<SpritePiece>, x: Int, y: Int, width: Int, height: Int, u: Int, v: Int, sourceWidth: Int, sourceHeight: Int) {
            if (width <= 0 || height <= 0) return
            if (width == sourceWidth && height == sourceHeight) return copy(pieces, x, y, width, height, u, v)
            if (stretchInner) {
                pieces += SpritePiece(x, y, width, height, u, v, u + sourceWidth, v + sourceHeight)
                return
            }
            tile(pieces, x, y, width, height, u, v, sourceWidth, sourceHeight)
        }
    }

    companion object {

        internal fun tile(pieces: MutableList<SpritePiece>, x: Int, y: Int, width: Int, height: Int, u: Int, v: Int, tileWidth: Int, tileHeight: Int) {
            if (width <= 0 || height <= 0 || tileWidth <= 0 || tileHeight <= 0) return
            var ty = 0
            while (ty < height) {
                val th = minOf(tileHeight, height - ty)
                var tx = 0
                while (tx < width) {
                    val tw = minOf(tileWidth, width - tx)
                    pieces += SpritePiece(x + tx, y + ty, tw, th, u, v, u + tw, v + th)
                    tx += tileWidth
                }
                ty += tileHeight
            }
        }

        /** Reads the `gui.scaling` object of a sprite's `.png.mcmeta`, falling back to stretch on invalid values (spec rendering/textures rules 14 and 246, ui/widgets statement 25). */
        fun deserialize(mcmeta: Map<String, Any?>?): GuiSpriteScaling {
            val scaling = GuiScalingMetadata.scaling(mcmeta) ?: return Stretch
            return when (scaling["type"]?.toString() ?: "stretch") {
                "tile" -> {
                    val width = GuiScalingMetadata.positiveInt(scaling["width"]) ?: return Stretch
                    val height = GuiScalingMetadata.positiveInt(scaling["height"]) ?: return Stretch
                    Tile(width, height)
                }
                "nine_slice" -> {
                    val parsed = GuiScalingMetadata.nineSlice(mcmeta) ?: return Stretch
                    NineSlice(parsed.width, parsed.height, parsed.left, parsed.top, parsed.right, parsed.bottom, parsed.stretchInner)
                }
                else -> Stretch
            }
        }
    }
}
