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
import org.libreblock.data.world.container.palette.palettes.RegistryPalette
import java.util.BitSet

class PalettedContainer<T>(
    private val bits: Int,
    val palette: Palette<T>,
    val data: PaletteData,
) {

    val isEmpty get() = palette.isEmpty || data.size == 0


    fun get(x: Int, y: Int, z: Int): T {
        return palette.getEntry(data.get((((y shl bits) or z) shl bits) or x)) ?: throw NullPointerException("Air entry")
    }

    /** Every entry into [target], like [unpack]; direct entries that are not in the registry are null and set in [invalid] (with [invalid]) */
    fun unpackInto(target: Array<Any?>, invalid: BitSet? = null) {
        val direct = if (invalid != null) palette as? RegistryPalette<*> else null
        val ids = PaletteData.ids(data)
        for (index in 0 until data.size) {
            val id = ids[index]
            if (direct != null && !direct.contains(id)) {
                invalid!!.set(index)
                target[index] = null
                continue
            }
            target[index] = palette.getEntry(id)
        }
    }

    /** With [invalid], direct entries that are not in the registry are left `null` and their indices set in it instead of failing. */
    inline fun <reified V : T> unpack(invalid: BitSet? = null): Array<V?> {
        val array = arrayOfNulls<V>(data.size)
        val direct = if (invalid != null) palette as? RegistryPalette<*> else null
        val ids = PaletteData.ids(data)
        for (index in array.indices) {
            val id = ids[index]
            if (direct != null && !direct.contains(id)) {
                invalid!!.set(index)
                continue
            }
            array[index] = palette.getEntry(id) as V?
        }
        return array
    }
}
