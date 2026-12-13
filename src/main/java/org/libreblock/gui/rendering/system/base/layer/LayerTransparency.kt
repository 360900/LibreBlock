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

package org.libreblock.gui.rendering.system.base.layer

/** Where a layer's elements draw with classic and with improved transparency (rendering/terrain rules 85 and 86) */
enum class LayerTransparency {
    /** In priority order in both modes */
    OPAQUE,

    /** In priority order with classic transparency, through the pass with improved transparency */
    TRANSLUCENT,

    /** In priority order with classic transparency, not at all with improved transparency */
    CLASSIC,

    /** Through the pass with improved transparency, not at all with classic transparency */
    IMPROVED,
    ;

    /** Whether the layer draws in priority order when improved transparency is [active] */
    fun inOrder(active: Boolean) = when (this) {
        OPAQUE -> true
        TRANSLUCENT, CLASSIC -> !active
        IMPROVED -> false
    }

    /** Whether the layer draws through the improved transparency pass when it is [active] */
    fun inPass(active: Boolean) = active && (this == TRANSLUCENT || this == IMPROVED)
}
