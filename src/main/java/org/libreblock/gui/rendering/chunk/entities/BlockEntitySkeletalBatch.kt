/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.chunk.entities

import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.skeletal.SkeletalBatch
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import java.util.TreeMap

/** Reuses the packed uniform data of a block entity draw across frames. */
class PackedInstance {
    var data: FloatArray? = null
        private set
    private var queued: Any? = null

    internal fun pack(material: SkeletalBatch.Material, source: SkeletalInstance, light: LightLevel, tint: RGBColor, run: Any): FloatArray {
        val previous = data.takeUnless { queued === run }
        return material.pack(source, light, tint, 1.0f, OverlayTexture.NO_OVERLAY, previous).also {
            data = it
            queued = run
        }
    }
}

/** Collects skeletal block entity draws of one layer and draws equal materials together. */
class BlockEntitySkeletalBatch(private val context: RenderContext) {
    private class Batch(val material: SkeletalBatch.Material) {
        val packed = ArrayList<FloatArray>()
    }

    private val opaque = LinkedHashMap<SkeletalBatch.Material, Batch>()
    private val ordered = TreeMap<Int, LinkedHashMap<SkeletalBatch.Material, Batch>>()
    var active = false
        private set
    private var run = Any()

    /** Whether [flush] has queued draws to issue. */
    val pending: Boolean get() = opaque.isNotEmpty() || ordered.isNotEmpty()

    fun begin() {
        check(!active) { "Block entity batch already active" }
        active = true
    }

    /** Queues a posed [source] with [material] while batching; returns false outside the block entity layer. */
    fun submit(
        material: SkeletalBatch.Material,
        source: SkeletalInstance,
        packed: PackedInstance,
        light: LightLevel,
        tint: RGBColor,
        order: Int = 0,
    ): Boolean {
        if (!active) return false
        if (material.transforms >= SkeletalBatch.MATRICES) {
            flush()
            return false
        }
        val layer = if (material.pattern) ordered.getOrPut(order) { LinkedHashMap() } else opaque
        layer.getOrPut(material) { Batch(material) }.packed += packed.pack(material, source, light, tint, run)
        return true
    }

    /** Draws what is queued, keeping the batch open for later entities. */
    fun flush() {
        if (!active || !pending) return
        try {
            val batch = context.skeletal.batch
            for (entry in opaque.values) batch.drawPacked(entry.material, entry.packed)
            for (layer in ordered.values) {
                for (entry in layer.values) batch.drawPacked(entry.material, entry.packed)
            }
        } finally {
            opaque.clear()
            ordered.clear()
            run = Any()
        }
    }

    fun end() {
        try {
            flush()
        } finally {
            active = false
        }
    }

    companion object {
        fun material(instance: SkeletalInstance, texture: SkeletalInstance.TextureOverride? = null, culled: Boolean = false, solid: Boolean = false, pattern: Boolean = false) =
            SkeletalBatch.Material(instance, blending = false, glint = 0, texture = texture, decal = false, eyes = false, emissive = false, culled = culled, pattern = pattern, solid = solid)
    }
}
