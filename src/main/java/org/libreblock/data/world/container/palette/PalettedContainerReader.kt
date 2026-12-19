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

    /** With [uniform], a container whose entries are all one value is the array [uniform] gives for it. */
    inline fun <reified T> unpack(buffer: PlayInByteBuffer, registry: AbstractRegistry<T?>, factory: PaletteFactory, invalid: BitSet? = null, noinline uniform: ((T & Any) -> Array<T?>)? = null): Array<T?>? {
        val bits = buffer.readByte().toInt()

        val palette = factory.createPalette(registry, bits, buffer.versionId)
        palette.read(buffer)

        val data = PaletteData.create(palette.bits, factory.containerSize)
        try {
            data.read(buffer)
            if (palette.bits == 0 && palette.isEmpty) return null // single value air
            if (uniform != null && invalid == null && palette.bits == 0) return uniform(palette.getEntry(0) ?: return null)
            val container = PalettedContainer(factory.edgeBits, palette, data)

            val unpacked = container.unpack<T>(invalid)

            if (unpacked.isAllNull()) return null
            if (uniform != null) unpacked.sameValue()?.let { return uniform(it) }

            return unpacked
        } finally {
            data.free()
        }
    }

    private val SCRATCH = ThreadLocal.withInitial { arrayOfNulls<Any?>(0) }

    /** [unpack] into a [PalettedArray], through an array of the calling thread instead of a new one per container */
    fun <T> compact(buffer: PlayInByteBuffer, registry: AbstractRegistry<T?>, factory: PaletteFactory, invalid: BitSet? = null): PalettedArray<T>? {
        val bits = buffer.readByte().toInt()

        val palette = factory.createPalette(registry, bits, buffer.versionId)
        palette.read(buffer)

        val data = PaletteData.create(palette.bits, factory.containerSize)
        try {
            data.read(buffer)
            if (palette.bits == 0 && palette.isEmpty) return null // single value air
            var scratch = SCRATCH.get()
            if (scratch.size != data.size) scratch = arrayOfNulls<Any?>(data.size).also { SCRATCH.set(it) }
            PalettedContainer(factory.edgeBits, palette, data).unpackInto(scratch, invalid, if (palette.contains(0)) PalettedArray.INVALID else PalettedArray.NO_ENTRY)
            if (scratch.isAllNull()) return null
            @Suppress("UNCHECKED_CAST")
            return PalettedArray.of(scratch as Array<T?>)
        } finally {
            data.free()
        }
    }

    /** The value of every entry when they are all the same non-null object. */
    fun <T> Array<T>.sameValue(): T? {
        val first = this.firstOrNull() ?: return null
        for (entry in this) if (entry !== first) return null
        return first
    }

    fun <T> Array<T>.isAllNull(): Boolean {
        for (entry in this) {
            if (entry == null) continue
            return false
        }
        return true
    }
}
