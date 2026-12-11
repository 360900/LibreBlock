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

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

/** Run-time sheets holding recoloured armor trim images (rules 61 to 63); discarded on every resource reload. */
class PalettedSheets {
    private val sheets: MutableList<Node> = ArrayList()
    private var overflows = 0

    data class Slot(val texture: ResourceLocation, val x: Int, val y: Int, val width: Int, val height: Int, val textureWidth: Int, val textureHeight: Int) {
        fun u(t: Float) = (x + t * width) / textureWidth
        fun v(t: Float) = (y + t * height) / textureHeight
    }

    fun place(width: Int, height: Int): Slot {
        if (width > SIZE || height > SIZE) return Slot(minecraft("paletted/overflow_${overflows++}"), 0, 0, width, height, width, height)
        for ((index, sheet) in sheets.withIndex()) {
            sheet.insert(width, height)?.let { return Slot(sheet(index), it.x, it.y, width, height, SIZE, SIZE) }
        }
        val sheet = Node(0, 0, SIZE, SIZE)
        sheets += sheet
        val node = sheet.insert(width, height)!!
        return Slot(sheet(sheets.lastIndex), node.x, node.y, width, height, SIZE, SIZE)
    }

    private fun sheet(index: Int) = minecraft("paletted/atlas_$index")

    private class Node(val x: Int, val y: Int, val width: Int, val height: Int) {
        private var first: Node? = null
        private var second: Node? = null
        private var occupied = false

        fun insert(w: Int, h: Int): Node? {
            first?.let { first -> return first.insert(w, h) ?: second!!.insert(w, h) }
            if (occupied || w > width || h > height) return null
            if (w == width && h == height) {
                occupied = true
                return this
            }
            val dw = width - w
            val dh = height - h
            if (dw > dh) {
                first = Node(x, y, w, height)
                second = Node(x + w, y, dw, height)
            } else {
                first = Node(x, y, width, h)
                second = Node(x, y + h, width, dh)
            }
            return first!!.insert(w, h)
        }
    }

    companion object {
        const val SIZE = 512
    }
}
