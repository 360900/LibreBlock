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

package org.libreblock.data.world.container.palette.palettes

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

class ArrayPalette<T>(
    private val registry: AbstractRegistry<T?>,
    override val bits: Int,
    private val maxSize: Int? = null,
) : Palette<T> {
    private var array: Array<Any?> = arrayOfNulls(0)

    override var isEmpty: Boolean = true
        private set

    override fun read(buffer: PlayInByteBuffer) {
        val length = buffer.readVarInt()
        val size = if (length < 0) 0 else length
        if (maxSize != null && size > maxSize) throw IllegalArgumentException("Palette too long: $size > $maxSize")
        array = arrayOfNulls(size)

        for (i in 0 until size) {
            val id = buffer.readVarInt()
            if (!registry.contains(id)) throw IllegalArgumentException("Unknown palette id $id")
            val item = registry.getOrNull(id)
            if (item != null) {
                isEmpty = false
            }
            array[i] = item
        }
    }

    override fun contains(id: Int): Boolean = id in array.indices

    override val hasEntries: Boolean
        get() = array.isNotEmpty()

    override fun getEntry(id: Int): T? {
        if (!contains(id)) throw NullPointerException("Can not get entry with id $id")
        return array[id].unsafeCast()
    }
}
