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

import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.data.world.container.palette.data.PaletteData
import org.libreblock.data.world.container.palette.palettes.PaletteFactory
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import java.util.BitSet

object PalettedContainerReader {

    fun <T> read(buffer: PlayInByteBuffer, registry: AbstractRegistry<T?>, factory: PaletteFactory): PalettedContainer<T> {
        val bits = buffer.readByte().toInt()

        val palette = factory.createPalette(registry, bits, buffer.versionId)
        palette.read(buffer)

        val data = PaletteData.create(palette.bits, factory.containerSize)
        data.read(buffer)

        return PalettedContainer(factory.edgeBits, palette, data)
    }

    inline fun <reified T> unpack(buffer: PlayInByteBuffer, registry: AbstractRegistry<T?>, factory: PaletteFactory, invalid: BitSet? = null): Array<T?>? {
        val bits = buffer.readByte().toInt()

        val palette = factory.createPalette(registry, bits, buffer.versionId)
        palette.read(buffer)

        val data = PaletteData.create(palette.bits, factory.containerSize)
        try {
            data.read(buffer)
            if (palette.bits == 0 && palette.isEmpty) return null // single value air
            val container = PalettedContainer(factory.edgeBits, palette, data)

            val unpacked = container.unpack<T>(invalid)

            if (unpacked.isAllNull()) return null

            return unpacked
        } finally {
            data.free()
        }
    }

    fun <T> Array<T>.isAllNull(): Boolean {
        for (entry in this) {
            if (entry == null) continue
            return false
        }
        return true
    }
}
