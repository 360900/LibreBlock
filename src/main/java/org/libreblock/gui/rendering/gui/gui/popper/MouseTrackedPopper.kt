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

package org.libreblock.gui.rendering.gui.gui.popper

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.widgets.Rect


abstract class MouseTrackedPopper(
    guiRenderer: GUIRenderer,
    position: Vec2f,
    background: Boolean = true,
    trackMouse: Boolean = true,
    widget: Rect? = null,
) : Popper(guiRenderer, position, background, widget) {
    var trackMouse = trackMouse
        set(value) {
            field = value
            if (value) {
                onMouseMove(guiRenderer.currentMousePosition, guiRenderer.currentMousePosition)
            }
        }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        if (trackMouse) {
            this.position = position
        }
        return super.onMouseMove(position, absolute)
    }
}
