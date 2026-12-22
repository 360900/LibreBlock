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

package org.libreblock.gui.rendering.gui.gui.screen.edit

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.primitive.AtlasImageElement
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.window.CursorShapes

/** 23 × 13 book page turn button (statement 12); [sound] plays the page turn sound on press. */
class PageButtonElement(guiRenderer: GUIRenderer, val forward: Boolean, val sound: Boolean, val action: () -> Unit) : Element(guiRenderer), NarratableWidget {
    private var hovered = false
    var isFocused = false
        set(value) {
            if (field == value) return
            field = value
            refresh()
        }
    val highlighted get() = guiRenderer.widgetInput.isHighlighted(hovered, isFocused)

    private fun refresh() {
        cacheUpToDate = false
        parent?.onChildChange(this)
    }

    init {
        _size = Vec2f(23, 13)
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val name = (if (forward) "page_forward" else "page_backward") + if (highlighted) "_highlighted" else ""
        val sprite = EditScreenSprites[guiRenderer, name] ?: return
        AtlasImageElement(guiRenderer, sprite, size = Vec2f(23, 13)).render(offset, consumer, options)
    }

    override fun forceSilentApply() {
        cacheUpToDate = false
    }

    override val canFocus get() = true

    override fun narrate(output: NarrationOutput, focused: Boolean) {
        WidgetNarration.button(output, WidgetNarration.buttonTitle(output, output.tr(if (forward) "book.page_button.next" else "book.page_button.previous")), true, focused)
    }

    fun press() {
        if (sound) (guiRenderer.context.rendering.audioPlayer ?: guiRenderer.context.session?.world?.audio)?.play2D(PAGE_TURN, 0.25f, 1.0f)
        action()
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button == MouseButtons.LEFT && action == MouseActions.PRESS) press()
        return true
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        hovered = true
        refresh()
        guiRenderer.requestCursor(this, CursorShapes.HAND)
        return true
    }

    override fun onMouseLeave(): Boolean {
        hovered = false
        refresh()
        guiRenderer.releaseCursor(this)
        return true
    }

    companion object {
        val PAGE_TURN = minecraft("item.book.page_turn")
    }
}
