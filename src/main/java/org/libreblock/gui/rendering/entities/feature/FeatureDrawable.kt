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

package org.libreblock.gui.rendering.entities.feature

import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.renderer.drawable.Drawable

interface FeatureDrawable : Drawable, Comparable<FeatureDrawable> {
    val layer: EntityLayer get() = EntityLayer.Opaque
    val priority: Int get() = 0

    /** The run of the layer: translucent blocks and items run after every bucket's other drawables, name tags included. */
    val run: Int get() = 0

    /** The order bucket: drawables of a run run in ascending bucket, then by [priority] and [sort]. */
    val order: Int get() = 0
    val sort: Int // sorting purposes
    val distance2: Double

    fun prepare() = Unit

    override fun compareTo(other: FeatureDrawable): Int {
        var compare = run.compareTo(other.run)
        if (compare != 0) return compare

        compare = order.compareTo(other.order)
        if (compare != 0) return compare

        compare = priority.compareTo(other.priority)
        if (compare != 0) return compare

        compare = sort.compareTo(other.sort)
        if (compare != 0) return compare

        return 0
    }
}
