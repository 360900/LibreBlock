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

package org.libreblock.gui.rendering.gui.gui

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.gui.dragged.Dragged
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.util.vec.vec2.Vec2Util.isGreater
import org.libreblock.gui.rendering.util.vec.vec2.Vec2Util.isSmaller

open class LayoutedGUIElement<T : LayoutedElement>(
    val layout: T,
) : GUIMeshElement<Element>(layout.unsafeCast()) {

    override fun prepareAsync() {
        prepareAsync(layout.layoutOffset)
    }

    protected open fun getOffset(position: Vec2f): Vec2f? {
        val layoutOffset = layout.layoutOffset
        val size = element.size
        if (position isSmaller layoutOffset) {
            return null
        }
        val offset = position - layoutOffset
        if (offset isGreater size) {
            return null
        }
        return offset
    }

    /** The buttons pressed over the element and still down: the pointer stays with the element beyond its bounds, also outside the window, until their release. */
    private val pressed = HashSet<KeyCodes>()
    private val held get() = pressed.isNotEmpty()

    override fun onMouseMove(position: Vec2f): Boolean {
        val lastPosition = lastPosition
        val offset = getOffset(position) ?: if (held && lastPosition != null) position - layout.layoutOffset else null
        if (offset == null) {
            if (lastPosition == null) {
                return false
            }
            // move out
            this.lastPosition = null
            return element.onMouseLeave().also { redraw() }
        }

        val previousOutside = lastPosition == null
        this.lastPosition = offset

        if (previousOutside) {
            return element.onMouseEnter(offset, position).also { redraw() }
        }

        return element.onMouseMove(offset, position).also { redraw() }
    }

    /** The content moved under a still pointer; a held button places it on its release. */
    fun placeMouse() {
        if (!held && guiRenderer.pointerShown && state == ElementStates.OPENED) onMouseMove(guiRenderer.currentMousePosition)
    }

    /** The reload overlay shows the pointer again: hovers what is below it, whatever is held continues from there. */
    fun hover() {
        if (guiRenderer.widgetInput.releaseMissed) pressed.clear()
        if (state == ElementStates.OPENED) onMouseMove(guiRenderer.currentMousePosition)
    }

    override fun onKey(code: KeyCodes, change: KeyChangeTypes): Boolean {
        if (MouseButtons[code] == null) return super.onKey(code, change)
        if (change == KeyChangeTypes.PRESS && lastPosition != null) pressed += code
        val consumed = super.onKey(code, change)
        if (change == KeyChangeTypes.RELEASE && pressed.remove(code)) placeMouse()
        return consumed
    }

    override fun onClose() {
        pressed.clear()
        super.onClose()
    }

    override fun onHide() {
        pressed.clear()
        super.onHide()
    }

    override fun onDragMove(position: Vec2f, dragged: Dragged): Element? {
        val lastDragPosition = lastDragPosition
        val offset = getOffset(position)
        if (offset == null) {
            if (this.lastDragPosition == null) {
                return null
            }
            // move out
            this.lastDragPosition = null
            return element.onDragLeave(dragged)
        }

        val previousOutside = lastDragPosition == null
        this.lastDragPosition = offset

        if (previousOutside) {
            return element.onDragEnter(offset, position, dragged)
        }

        return element.onDragMove(offset, position, dragged)
    }
}
