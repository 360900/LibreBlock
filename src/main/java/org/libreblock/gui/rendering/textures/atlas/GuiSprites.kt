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

package org.libreblock.gui.rendering.textures.atlas

import org.libreblock.data.registries.identified.ResourceLocation

/** A GUI quad from (x0, y0) to (x1, y1) showing the sprite from fraction (u0, v0) to (u1, v1) of its full extent. */
data class GuiQuad(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val u0: Float, val v0: Float, val u1: Float, val v1: Float)

/** GUI sprite scaling (rules 56 to 60). */
object GuiSprites {

    fun tooltip(style: ResourceLocation) = Pair(
        ResourceLocation(style.namespace, "tooltip/${style.path}_background"),
        ResourceLocation(style.namespace, "tooltip/${style.path}_frame"),
    )

    /** Rule 57: the quads drawing the whole sprite into (x, y, width, height). */
    fun quads(scaling: GuiScaling, x: Int, y: Int, width: Int, height: Int): List<GuiQuad> {
        val quads = ArrayList<GuiQuad>()
        when (scaling) {
            GuiScaling.Stretch -> if (width != 0 && height != 0) quads += quad(x, y, width, height, 0.0f, 0.0f, 1.0f, 1.0f)
            is GuiScaling.Tile -> tile(quads, x, y, width, height, scaling.width, scaling.height, 0.0f, 0.0f, 1.0f, 1.0f)
            is GuiScaling.NineSlice -> nineSlice(quads, scaling, x, y, width, height)
        }
        return quads
    }

    /** Rule 59: the part from offset (ox, oy) of a [spriteWidth] by [spriteHeight] sprite drawn at (x, y, width, height). */
    fun part(scaling: GuiScaling, spriteWidth: Int, spriteHeight: Int, ox: Int, oy: Int, x: Int, y: Int, width: Int, height: Int): List<GuiQuad> {
        if (scaling == GuiScaling.Stretch) {
            if (width == 0 || height == 0) return emptyList()
            return listOf(quad(x, y, width, height, ox.toFloat() / spriteWidth, oy.toFloat() / spriteHeight, (ox + width).toFloat() / spriteWidth, (oy + height).toFloat() / spriteHeight))
        }
        return quads(scaling, x - ox, y - oy, spriteWidth, spriteHeight).mapNotNull { clip(it, x.toFloat(), y.toFloat(), (x + width).toFloat(), (y + height).toFloat()) }
    }

    fun clip(quad: GuiQuad, x0: Float, y0: Float, x1: Float, y1: Float): GuiQuad? {
        val cx0 = maxOf(quad.x0, x0)
        val cy0 = maxOf(quad.y0, y0)
        val cx1 = minOf(quad.x1, x1)
        val cy1 = minOf(quad.y1, y1)
        if (cx0 >= cx1 || cy0 >= cy1) return null
        val du = (quad.u1 - quad.u0) / (quad.x1 - quad.x0)
        val dv = (quad.v1 - quad.v0) / (quad.y1 - quad.y0)
        return GuiQuad(cx0, cy0, cx1, cy1, quad.u0 + (cx0 - quad.x0) * du, quad.v0 + (cy0 - quad.y0) * dv, quad.u0 + (cx1 - quad.x0) * du, quad.v0 + (cy1 - quad.y0) * dv)
    }

    private fun quad(x: Int, y: Int, width: Int, height: Int, u0: Float, v0: Float, u1: Float, v1: Float) = GuiQuad(x.toFloat(), y.toFloat(), (x + width).toFloat(), (y + height).toFloat(), u0, v0, u1, v1)

    private fun tile(quads: MutableList<GuiQuad>, x: Int, y: Int, width: Int, height: Int, tileWidth: Int, tileHeight: Int, u0: Float, v0: Float, u1: Float, v1: Float) {
        if (width <= 0 || height <= 0) return
        var dx = 0
        while (dx < width) {
            val w = minOf(tileWidth, width - dx)
            val tu1 = u0 + (w.toFloat() / tileWidth) * (u1 - u0)
            var dy = 0
            while (dy < height) {
                val h = minOf(tileHeight, height - dy)
                quads += quad(x + dx, y + dy, w, h, u0, v0, tu1, v0 + (h.toFloat() / tileHeight) * (v1 - v0))
                dy += tileHeight
            }
            dx += tileWidth
        }
    }

    private fun nineSlice(quads: MutableList<GuiQuad>, scaling: GuiScaling.NineSlice, x: Int, y: Int, width: Int, height: Int) {
        val sw = scaling.width
        val sh = scaling.height
        val l = minOf(scaling.left, width / 2)
        val r = minOf(scaling.right, width / 2)
        val t = minOf(scaling.top, height / 2)
        val b = minOf(scaling.bottom, height / 2)
        val mw = width - l - r
        val mh = height - t - b
        val iw = sw - l - r
        val ih = sh - t - b

        fun plain(dx: Int, dy: Int, w: Int, h: Int, sx: Int, sy: Int, sWidth: Int, sHeight: Int) {
            if (w == 0 || h == 0) return
            quads += quad(dx, dy, w, h, sx.toFloat() / sw, sy.toFloat() / sh, (sx + sWidth).toFloat() / sw, (sy + sHeight).toFloat() / sh)
        }

        fun inner(dx: Int, dy: Int, w: Int, h: Int, sx: Int, sy: Int, sWidth: Int, sHeight: Int) {
            if (w <= 0 || h <= 0) return
            val u0 = sx.toFloat() / sw
            val v0 = sy.toFloat() / sh
            val u1 = (sx + sWidth).toFloat() / sw
            val v1 = (sy + sHeight).toFloat() / sh
            if (scaling.stretchInner) quads += quad(dx, dy, w, h, u0, v0, u1, v1) else tile(quads, dx, dy, w, h, sWidth, sHeight, u0, v0, u1, v1)
        }

        when {
            width == sw && height == sh -> plain(x, y, width, height, 0, 0, sw, sh)
            height == sh -> {
                plain(x, y, l, height, 0, 0, l, height)
                inner(x + l, y, mw, height, l, 0, iw, sh)
                plain(x + width - r, y, r, height, sw - r, 0, r, height)
            }

            width == sw -> {
                plain(x, y, width, t, 0, 0, width, t)
                inner(x, y + t, width, mh, 0, t, sw, ih)
                plain(x, y + height - b, width, b, 0, sh - b, width, b)
            }

            else -> {
                plain(x, y, l, t, 0, 0, l, t)
                inner(x + l, y, mw, t, l, 0, iw, t)
                plain(x + width - r, y, r, t, sw - r, 0, r, t)
                plain(x, y + height - b, l, b, 0, sh - b, l, b)
                inner(x + l, y + height - b, mw, b, l, sh - b, iw, b)
                plain(x + width - r, y + height - b, r, b, sw - r, sh - b, r, b)
                inner(x, y + t, l, mh, 0, t, l, ih)
                inner(x + l, y + t, mw, mh, l, t, iw, ih)
                inner(x + width - r, y + t, r, mh, sw - r, t, r, ih)
            }
        }
    }
}
