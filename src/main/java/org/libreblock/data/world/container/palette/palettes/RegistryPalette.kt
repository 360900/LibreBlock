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

import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

class RegistryPalette<T>(
    private val registry: AbstractRegistry<T?>,
    override val bits: Int = Int.SIZE_BITS - (registry.size - 1).countLeadingZeroBits(), // ceil(log2(size)), exact for powers of two
) : Palette<T> {

    override val isEmpty: Boolean
        get() = false

    override fun read(buffer: PlayInByteBuffer) {
    }

    override fun contains(id: Int) = registry.contains(id)

    override fun getEntry(id: Int): T? {
        if (!registry.contains(id)) throw NullPointerException("Can not get entry with id $id")
        return registry.getOrNull(id)
    }
}
