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

package org.libreblock.gui.rendering.gui.widgets

import org.libreblock.gui.rendering.system.window.CursorShapes

class CursorRequestTracker {
    var requested: CursorShapes = CursorShapes.ARROW
        private set
    private var clickableTextRequested = false

    fun beginFrame() {
        requested = CursorShapes.ARROW
        clickableTextRequested = false
    }

    fun request(shape: CursorShapes?) {
        if (shape != null) requested = shape
    }

    fun requestClickableText() {
        clickableTextRequested = true
    }

    fun finishFrame(allowCursorChanges: Boolean): CursorShapes {
        if (!allowCursorChanges) return CursorShapes.ARROW
        return if (clickableTextRequested) CursorShapes.HAND else requested
    }

    companion object {
        fun buttonCursor(hovered: Boolean, active: Boolean): CursorShapes? =
            if (!hovered) null else if (active) CursorShapes.HAND else CursorShapes.NOT_ALLOWED

        fun sliderCursor(hovered: Boolean, active: Boolean, dragging: Boolean): CursorShapes? =
            if (!hovered) null else when {
                dragging -> CursorShapes.HORIZONTAL_RESIZE
                active -> CursorShapes.HAND
                else -> CursorShapes.NOT_ALLOWED
            }

        fun editBoxCursor(hovered: Boolean, editable: Boolean): CursorShapes? =
            if (!hovered) null else if (editable) CursorShapes.IBEAM else CursorShapes.NOT_ALLOWED

        fun multiLineEditBoxCursor(hovered: Boolean, focused: Boolean, empty: Boolean): CursorShapes? =
            if (hovered && (focused || !empty)) CursorShapes.IBEAM else null

        fun scrollBarCursor(overBar: Boolean, canScroll: Boolean, dragging: Boolean, hasDisabledHandle: Boolean = false): CursorShapes? =
            if (!overBar) null else when {
                canScroll && dragging -> CursorShapes.VERTICAL_RESIZE
                canScroll -> CursorShapes.HAND
                hasDisabledHandle -> CursorShapes.NOT_ALLOWED
                else -> null
            }
    }
}
