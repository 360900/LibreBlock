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

package org.libreblock.data.world.container.block

import de.bixilon.kutil.bit.set.ArrayBitSet
import de.bixilon.kutil.concurrent.lock.Lock
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.world.chunk.ChunkSection
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.container.SectionDataProvider
import org.libreblock.data.world.container.block.occlusion.SectionOcclusionTracer.isFullyOpaque
import org.libreblock.data.world.container.palette.PalettedArray
import org.libreblock.data.world.positions.InSectionPosition
import java.util.BitSet

class BlockSectionDataProvider(
    lock: Lock? = null,
    val section: ChunkSection,
) : SectionDataProvider<BlockState>(lock, true) {
    var fullOpaque = ArrayBitSet(ChunkSize.BLOCKS_PER_SECTION)
        private set
    private var emptyOverride = false
    private var invalid: BitSet? = null
    /** Version of the block states visible to readers. */
    @Volatile
    internal var revision = 0
        private set
    var fluidCount = 0
        private set
    var entityCount = 0
        private set
    var luminantCount = 0
        private set
    var fullOpaqueCount = 0
        private set

    init {
        recalculate()
    }

    override fun create() = PalettedArray.empty<BlockState>(ChunkSize.BLOCKS_PER_SECTION)

    override fun wrap(data: Array<BlockState?>) = PalettedArray.of(data)

    override fun isPresent(value: BlockState?) = !value.isAir()

    /** Sent counts are authoritative: a non-air count of 0 hides the container for every lookup. [invalid] are direct entries that are no state. */
    fun overrideCounts(nonAir: Int, fluid: Int, invalid: BitSet? = null) {
        emptyOverride = nonAir == 0
        setCount(nonAir)
        if (emptyOverride) recalculateFlags()
        fluidCount = fluid
        this.invalid = invalid
        revision++
    }

    override val keepsContent get() = true

    override operator fun get(position: InSectionPosition): BlockState? {
        if (emptyOverride || isEmpty) return null
        if (invalid?.get(position.index) == true) throw IllegalStateException("Unknown block state at $position")
        return super.get(position)
    }

    /** Placing reads the old entry, so an invalid one fails. Air placed into a section without non-air blocks is skipped and reads nothing. */
    override fun set(position: InSectionPosition, value: BlockState?): BlockState? {
        if (isEmpty && value.isAir()) return null
        if (invalid?.get(position.index) == true) {
            throw IllegalStateException("Unknown block state at $position")
        }
        return super.set(position, value)
    }

    private fun recalculateFlags() {
        val data = data
        fullOpaque.clear()
        if (data == null || isEmpty) {
            fluidCount = 0
            entityCount = 0
            luminantCount = 0
            fullOpaqueCount = 0
            return
        }
        var fluid = 0
        var entities = 0
        var luminant = 0
        var opaque = 0
        for (index in 0 until ChunkSize.BLOCKS_PER_SECTION) {
            val state = data[index] ?: continue
            if (state.isAir()) continue
            val flags = state.flags

            if (BlockStateFlags.FLUID in flags) fluid++
            if (BlockStateFlags.ENTITY in flags) entities++
            if (state.luminance > 0) luminant++
            if (BlockStateFlags.FULL_OPAQUE in flags) {
                fullOpaque[index] = true
                opaque++
            }
        }
        this.fluidCount = fluid
        this.entityCount = entities
        this.luminantCount = luminant
        this.fullOpaqueCount = opaque
    }

    /** A copy of [source] as it is now, without looking at its blocks one by one */
    fun copy(source: BlockSectionDataProvider) {
        copyData(source)
        fullOpaque = source.fullOpaque.clone()
        emptyOverride = source.emptyOverride
        invalid = source.invalid
        fluidCount = source.fluidCount
        entityCount = source.entityCount
        luminantCount = source.luminantCount
        fullOpaqueCount = source.fullOpaqueCount
        revision++
    }

    override fun resetState() {
        emptyOverride = false
        invalid = null
    }

    public override fun recalculate() {
        if (emptyOverride) {
            setCount(0)
            resetBounds()
        } else {
            super.recalculate()
        }
        recalculateFlags()
        revision++
    }

    private fun updateFluidCounter(previous: BlockState?, now: BlockState?) {
        val previous = previous.isFluid()
        val now = now.isFluid()

        when {
            previous == now -> Unit
            now -> fluidCount++
            !now -> fluidCount--
        }
    }

    private fun updateEntitiesCounter(previous: BlockState?, now: BlockState?) {
        val previous = previous.isEntity()
        val now = now.isEntity()

        when {
            previous == now -> Unit
            now -> entityCount++
            !now -> entityCount--
        }
    }

    private fun updateLuminant(previous: BlockState?, now: BlockState?) {
        val previous = previous.isLuminant()
        val now = now.isLuminant()

        when {
            previous == now -> Unit
            now -> luminantCount++
            !now -> luminantCount--
        }
    }

    private fun updateFullOpaque(position: InSectionPosition, previous: BlockState?, now: BlockState?) {
        val previous = previous.isFullyOpaque()
        val now = now.isFullyOpaque()

        fullOpaque[position.index] = now

        when {
            previous == now -> Unit
            now -> fullOpaqueCount++
            !now -> fullOpaqueCount--
        }
    }

    override fun unsafeSet(position: InSectionPosition, value: BlockState?): BlockState? {
        if (isEmpty && value.isAir()) return null
        if (emptyOverride) {
            val hiddenCount = count
            val fluid = fluidCount
            val previous = super.unsafeSet(position, value)
            if (isPresent(value) && !isPresent(previous)) {
                emptyOverride = false
                recalculate()
                setCount(1)
            } else {
                setCount(hiddenCount)
            }
            fluidCount = fluid + (if (value.isFluid()) 1 else 0) - (if (previous.isFluid()) 1 else 0)
            if (previous !== value) revision++
            return previous
        }
        val nonAir = count
        val previous = super.unsafeSet(position, value)
        setCount(nonAir + (if (isPresent(value)) 1 else 0) - (if (isPresent(previous)) 1 else 0))

        updateFluidCounter(previous, value)
        updateEntitiesCounter(previous, value)
        updateLuminant(previous, value)
        updateFullOpaque(position, previous, value)

        if (count == 0 && nonAir != 0) {
            val fluid = fluidCount
            emptyOverride = true
            recalculate()
            fluidCount = fluid
        }
        if (previous !== value) revision++
        return previous
    }

    private fun BlockState?.isFluid(): Boolean {
        if (this == null) return false
        return BlockStateFlags.FLUID in flags
    }

    private fun BlockState?.isEntity(): Boolean {
        if (this == null) return false
        return BlockStateFlags.ENTITY in flags
    }

    private fun BlockState?.isLuminant(): Boolean {
        if (this == null) return false
        return luminance > 0
    }
}
