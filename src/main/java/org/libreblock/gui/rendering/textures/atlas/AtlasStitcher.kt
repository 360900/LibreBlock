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

import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class StitchingException(message: String) : RuntimeException(message)

interface Stitchable {
    val id: ResourceLocation
    val width: Int
    val height: Int
}

data class StitchedSprite<T : Stitchable>(
    val sprite: T,
    val x: Int,
    val y: Int,
    val padding: Int,
    val atlasWidth: Int,
    val atlasHeight: Int,
) {
    val u0: Float = (x + padding).toFloat() / atlasWidth.toFloat()
    val u1: Float = (x + padding + sprite.width).toFloat() / atlasWidth.toFloat()
    val v0: Float = (y + padding).toFloat() / atlasHeight.toFloat()
    val v1: Float = (y + padding + sprite.height).toFloat() / atlasHeight.toFloat()

    fun u(t: Float): Float = u0 + (u1 - u0) * t
    fun v(t: Float): Float = v0 + (v1 - v0) * t
}

data class StitchResult<T : Stitchable>(
    val width: Int,
    val height: Int,
    val mipLevel: Int,
    val padding: Int,
    val sprites: Map<ResourceLocation, StitchedSprite<T>>,
    val placements: List<StitchedSprite<T>>,
)

object AtlasStitcher {

    /** Effective atlas mip level L (rules 21-22). */
    fun computeMipLevel(mipmapped: Boolean, requestedLevel: Int, sprites: Iterable<Stitchable>): Int {
        if (!mipmapped) return 0
        val r = requestedLevel.coerceIn(0, 4)
        var level = r
        for (s in sprites) {
            val tz = min(Integer.numberOfTrailingZeros(s.width), Integer.numberOfTrailingZeros(s.height))
            if (tz < level) level = tz
        }
        if (level < r) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Lowered atlas mipmap level from $r to $level" }
        }
        return level
    }

    /** Per-sprite edge padding p (rule 23). */
    fun computePadding(mipLevel: Int, filtering: TextureFiltering, anisotropy: Int): Int {
        val a = if (filtering == TextureFiltering.ANISOTROPIC) (anisotropy - 1).coerceIn(0, 4) else 0
        return (1 shl mipLevel) * (1 shl a)
    }

    /** Rounds [value] up to the next multiple of 2^[mipLevel] (rule 24). */
    fun roundUp(value: Int, mipLevel: Int): Int {
        val mask = (1 shl mipLevel) - 1
        return (value + mask) and mask.inv()
    }

    /** Maximum atlas side M (rule 25). */
    fun computeMaxAtlasSide(maxTextureSize: Int, maxSingleAllocationBytes: Long): Int {
        val allocSide = floor(sqrt(maxSingleAllocationBytes.toDouble() / 4.0)).toInt()
        val limit = min(maxTextureSize, allocSide)
        return if (limit <= 0) 0 else Integer.highestOneBit(limit)
    }

    internal fun nextPow2(n: Int): Int {
        if (n <= 0) return 0
        if (n == 1) return 1
        return Integer.highestOneBit(n - 1) shl 1
    }

    private class Holder<T : Stitchable>(
        val sprite: T,
        val slotWidth: Int,
        val slotHeight: Int,
    )

    private class Region<T : Stitchable>(
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int,
    ) {
        var holder: Holder<T>? = null
        var children: MutableList<Region<T>>? = null

        fun add(slot: Holder<T>): Boolean {
            if (holder != null) return false
            if (slot.slotWidth > width || slot.slotHeight > height) return false
            if (slot.slotWidth == width && slot.slotHeight == height) {
                holder = slot
                return true
            }
            if (children == null) {
                val sw = slot.slotWidth
                val sh = slot.slotHeight
                val dw = width - sw
                val dh = height - sh
                val list = ArrayList<Region<T>>(3)
                list += Region(x, y, sw, sh)
                when {
                    dw > 0 && dh > 0 -> {
                        if (max(height, dw) >= max(width, dh)) {
                            list += Region(x, y + sh, sw, dh)
                            list += Region(x + sw, y, dw, height)
                        } else {
                            list += Region(x + sw, y, dw, sh)
                            list += Region(x, y + sh, width, dh)
                        }
                    }
                    dh > 0 -> list += Region(x, y + sh, sw, dh)
                    dw > 0 -> list += Region(x + sw, y, dw, sh)
                }
                children = list
            }
            for (child in children!!) {
                if (child.add(slot)) return true
            }
            return false
        }

        fun visit(consumer: (Region<T>) -> Unit) {
            if (holder != null) {
                consumer(this)
            } else {
                children?.forEach { it.visit(consumer) }
            }
        }
    }

    fun <T : Stitchable> stitch(
        sprites: List<T>,
        mipLevel: Int,
        padding: Int,
        maxSide: Int,
    ): StitchResult<T> {
        val holders = sprites.map { s ->
            Holder(
                sprite = s,
                slotWidth = roundUp(s.width + 2 * padding, mipLevel),
                slotHeight = roundUp(s.height + 2 * padding, mipLevel),
            )
        }.sortedWith(
            Comparator { a, b ->
                val h = b.slotHeight.compareTo(a.slotHeight)
                if (h != 0) return@Comparator h
                val w = b.slotWidth.compareTo(a.slotWidth)
                if (w != 0) return@Comparator w
                TextureAssetAccess.ID_COMPARATOR.compare(a.sprite.id, b.sprite.id)
            }
        )

        var width = 0
        var height = 0
        val regions = mutableListOf<Region<T>>()

        for (slot in holders) {
            var placed = false
            for (region in regions) {
                if (region.add(slot)) {
                    placed = true
                    break
                }
            }
            if (placed) continue

            val cx = nextPow2(width)
            val cy = nextPow2(height)
            val nx = nextPow2(width + slot.slotWidth)
            val ny = nextPow2(height + slot.slotHeight)
            val xCan = nx <= maxSide
            val yCan = ny <= maxSide
            if (!xCan && !yCan) {
                throw StitchingException("Unable to fit ${slot.sprite.id} (${slot.slotWidth}x${slot.slotHeight}) in atlas max side $maxSide")
            }
            val xWill = xCan && cx != nx
            val yWill = yCan && cy != ny
            val growX = if (xWill xor yWill) xWill else (xCan && cx <= cy)

            val newRegion = if (growX) {
                if (height == 0) height = ny
                val r = Region<T>(width, 0, nx - width, height)
                width = nx
                r
            } else {
                val r = Region<T>(0, height, width, ny - height)
                height = ny
                r
            }
            newRegion.add(slot) // may refuse silently if growY and slot wider than width (rule 29)
            regions += newRegion
        }

        val placements = mutableListOf<StitchedSprite<T>>()
        val map = linkedMapOf<ResourceLocation, StitchedSprite<T>>()
        for (region in regions) {
            region.visit { leaf ->
                val h = leaf.holder!!
                val placed = StitchedSprite(h.sprite, leaf.x, leaf.y, padding, width, height)
                placements += placed
                map[h.sprite.id] = placed // rule 32: later depth-first visit wins
            }
        }
        return StitchResult(width, height, mipLevel, padding, map, placements)
    }
}
