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

import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import kotlin.time.Duration

abstract class EntityRenderFeature(val renderer: EntityRenderer<*>) {
    var visibility = EntityVisibilityLevels.OUT_OF_VIEW_DISTANCE
        private set

    var enabled = true

    open fun updateVisibility(level: EntityVisibilityLevels) {
        this.visibility = level
    }

    open fun enqueueUnload() = Unit

    @Deprecated("What, why and how?")
    open fun invalidate() = Unit
    open fun update(delta: Duration) = Unit
    open fun unload() = Unit

    /** Computes what [collect] submits, on a worker after the renderer's own update, so render offsets of this frame apply. */
    open fun compute() = Unit

    open fun isVisible() = this.visibility >= EntityVisibilityLevels.VISIBLE && enabled


    abstract fun collect(drawer: EntityDrawer)
}
