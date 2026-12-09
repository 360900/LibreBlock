/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.world.container.palette

import org.libreblock.data.world.container.palette.data.PaletteData
import org.libreblock.data.world.container.palette.palettes.Palette

class PalettedContainer<T>(
    private val bits: Int,
    val palette: Palette<T>,
    val data: PaletteData,
) {

    val isEmpty get() = palette.isEmpty || data.size == 0


    fun get(x: Int, y: Int, z: Int): T {
        return palette.getEntry(data.get((((y shl bits) or z) shl bits) or x)) ?: throw NullPointerException("Air entry")
    }

    inline fun <reified V : T> unpack(): Array<V?> {
        val array = arrayOfNulls<V>(data.size)
        for (index in array.indices) {
            array[index] = palette.getEntry(data.get(index)) as V?
        }
        return array
    }
}
