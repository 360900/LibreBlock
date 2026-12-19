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

package org.libreblock.gui.rendering.entities.visibility

import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.system.base.layer.LayerTransparency
import org.libreblock.gui.rendering.system.base.layer.OpaqueLayer
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.layer.TranslucentLayer

interface EntityLayer : RenderLayer {
    val sort get() = EntitySortOrders.NEAREST_FIRST

    object Opaque : EntityLayer {
        override val settings = OpaqueLayer.settings.copy(faceCulling = false)
        override val priority: Int get() = OpaqueLayer.priority + 1 // entities are mostly more expensive to render, let the gpu clip all fragments first
    }

    /** Opaque world text: after the other solid geometry, before the sky blit. */
    object OpaqueText : EntityLayer {
        override val settings = OpaqueLayer.settings.copy(faceCulling = false)
        override val priority: Int get() = 1440
    }

    /** Translucent models of the order buckets below 0: before the shadows and every other translucent entity drawable of bucket 0, in ascending bucket. */
    object TranslucentBelow : EntityLayer {
        override val settings = TranslucentLayer.settings.copy(faceCulling = false)
        override val priority: Int get() = TranslucentLayer.priority - 8
        override val transparency get() = LayerTransparency.TRANSLUCENT
        override val sort get() = EntitySortOrders.FURTHEST_FIRST
    }

    /** rendering/entity-light-shadows B11 and B12: after all opaque entities, before translucent entities and terrain; no depth write, back faces culled. */
    object Shadow : EntityLayer {
        override val settings = TranslucentLayer.settings.copy(depthMask = false)
        override val priority: Int get() = TranslucentLayer.priority - 7
        override val transparency get() = LayerTransparency.TRANSLUCENT
        override val sort get() = EntitySortOrders.SUBMISSION
    }

    object Translucent : EntityLayer {
        override val settings = TranslucentLayer.settings.copy(faceCulling = false)
        override val priority: Int get() = TranslucentLayer.priority - 6 // otherwise not visible through water, etc
        override val transparency get() = LayerTransparency.TRANSLUCENT
        override val sort get() = EntitySortOrders.FURTHEST_FIRST
    }

    /** Translucent blocks and items: after the translucent models, the shape outlines, the gizmos and the transient blocks; before the breaking overlay of translucent blocks and translucent terrain. */
    object TranslucentBlocks : EntityLayer {
        override val settings = Translucent.settings
        override val priority: Int get() = TranslucentLayer.priority - 2
        override val transparency get() = LayerTransparency.TRANSLUCENT
        override val sort get() = EntitySortOrders.FURTHEST_FIRST
    }

    /** Translucent item-pickup animations: after the translucent particle billboards, before the elder guardians. */
    object Pickup : EntityLayer {
        override val settings = Translucent.settings
        override val priority: Int get() = TranslucentLayer.priority + 1
        override val transparency get() = LayerTransparency.TRANSLUCENT
        override val sort get() = EntitySortOrders.FURTHEST_FIRST
    }

    /** other/gaps-14 statements 7 and 11: every see-through world text, after all world geometry, clouds, weather and the world border; colour only, farthest first. */
    object SeeThrough : EntityLayer {
        override val settings = TranslucentLayer.settings.copy(faceCulling = false, depthMask = false, depth = DepthFunctions.ALWAYS)
        override val priority: Int get() = 3500
        override val oitPhase get() = RenderLayer.OitPhase.SEE_THROUGH
        override val sort get() = EntitySortOrders.FURTHEST_FIRST

        /** The priority and sort key every drawable of this layer shares, so the distance alone orders them. */
        const val KEY = 0
    }

    enum class EntitySortOrders(val sign: Int) {
        NEAREST_FIRST(+1),
        FURTHEST_FIRST(-1),
        SUBMISSION(0),
    }

    companion object {
        val LAYERS by lazy { arrayOf(Opaque, OpaqueText, TranslucentBelow, Shadow, Translucent, TranslucentBlocks, Pickup, SeeThrough) } // This is screwed, the companion instance is null during initialization since kotlin 2.3
    }
}
