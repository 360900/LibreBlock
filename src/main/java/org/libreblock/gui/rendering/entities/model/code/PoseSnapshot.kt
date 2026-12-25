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

package org.libreblock.gui.rendering.entities.model.code

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelRenderer.PartPose

/** The pose of all parts at one moment, nine [data] each (rotation, scale, translation) in the order of [layout]. */
class PoseSnapshot(val layout: Layout, val data: FloatArray) : AbstractMap<String, PartPose>() {

    /** Where the parts of a model have their values. */
    class Layout(val model: BlockEntityModel, val paths: Array<String>) {
        private val indices = HashMap<String, Int>(paths.size * 2).apply { for ((index, path) in paths.withIndex()) this[path] = index }

        /** The offset of the values of each part of [BlockEntityModel.flat], -1 for one without a pose. */
        val flat = IntArray(model.flat.size) { index -> indices[model.flat[index].path]?.let { it * SIZE } ?: -1 }

        fun index(path: String) = indices[path] ?: -1
    }

    override val entries: Set<Map.Entry<String, PartPose>> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val poses = LinkedHashMap<String, PartPose>(layout.paths.size * 2)
        for ((index, path) in layout.paths.withIndex()) poses[path] = pose(index)
        poses.entries
    }

    override val size get() = layout.paths.size
    override fun isEmpty() = layout.paths.isEmpty()
    override fun containsKey(key: String) = layout.index(key) >= 0

    override fun get(key: String): PartPose? {
        val index = layout.index(key)
        return if (index < 0) null else pose(index)
    }

    private fun pose(index: Int): PartPose {
        val start = index * SIZE
        return PartPose(
            rotation = Vec3f(data[start], data[start + 1], data[start + 2]),
            scale = Vec3f(data[start + 3], data[start + 4], data[start + 5]),
            translation = Vec3f(data[start + 6], data[start + 7], data[start + 8]),
        )
    }

    companion object {
        const val SIZE = 9
    }
}
