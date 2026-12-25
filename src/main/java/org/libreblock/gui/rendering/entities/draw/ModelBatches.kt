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

package org.libreblock.gui.rendering.entities.draw

import org.libreblock.gui.rendering.entities.model.code.ModelDrawFeature
import org.libreblock.gui.rendering.skeletal.SkeletalBatch

/** Draws a run of code models with as few draws as their order allows. */
object ModelBatches {
    /** Draws taken together, or a [single] one that has no material. */
    class Batch(val material: SkeletalBatch.Material?, val single: (() -> Unit)?) {
        val instances = ArrayList<SkeletalBatch.Instance>()
    }

    private fun instance(posed: ModelDrawFeature.Posed) = posed.draw.let { SkeletalBatch.Instance(posed.instance, it.light, it.tint, it.alpha, it.overlay, posed.data!!) }

    /**
     * Blended models keep the order of [buckets] and their draws, so only neighbours join. Others hide each other by depth: all first draws go
     * first, then all second ones, as only the layers of one model are drawn over each other. Depth-only draws come last, they hide nothing of the run.
     */
    fun batches(buckets: List<ModelDrawFeature.Bucket>, ordered: Boolean): List<Batch> {
        val batches = ArrayList<Batch>()
        if (ordered) {
            for (bucket in buckets) for (posed in bucket.pose()) {
                val material = posed.material
                if (material == null) {
                    batches += Batch(null) { bucket.draw(posed) }
                    continue
                }
                val last = batches.lastOrNull()?.takeIf { it.material == material } ?: Batch(material, null).also { batches += it }
                last.instances += instance(posed)
            }
            return batches
        }
        val masks = ArrayList<Batch>()
        val open = HashMap<SkeletalBatch.Material, Batch>()
        var level = 0
        var left = buckets
        while (left.isNotEmpty()) {
            open.clear()
            for (bucket in left) {
                val posed = bucket.pose().getOrNull(level) ?: continue
                val material = posed.material
                if (material == null) {
                    (if (posed.draw.mode == ModelDrawFeature.Mode.DEPTH) masks else batches) += Batch(null) { bucket.draw(posed) }
                    continue
                }
                open.getOrPut(material) { Batch(material, null).also { batches += it } }.instances += instance(posed)
            }
            level++
            left = left.filter { it.pose().size > level }
        }
        return batches + masks
    }

    fun draw(buckets: List<ModelDrawFeature.Bucket>, ordered: Boolean) {
        val batch = buckets.first().renderer.renderer.context.skeletal.batch
        for (entry in batches(buckets, ordered)) {
            val material = entry.material
            if (material == null) entry.single!!() else batch.draw(material, entry.instances)
        }
    }
}
