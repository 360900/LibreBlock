/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.container

import org.libreblock.config.key.KeyCodes
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.widgets.EditBoxModel
import org.libreblock.gui.rendering.gui.widgets.GlyphWidths
import org.libreblock.gui.rendering.gui.widgets.WidgetKeys

/** An unbordered single-line edit box of a container screen (ui/widgets statements 49 to 58), drawn onto the screen canvas. */
class ContainerEditBox(width: Int, height: Int, maxLength: Int, glyphs: GlyphWidths, clock: () -> Long = System::currentTimeMillis) {
    val model = EditBoxModel(0, 0, width, height, glyphs, clock).apply {
        bordered = false
        this.maxLength = maxLength
    }

    val value get() = model.value
    private var dragging = false

    /** A press on the box places the cursor, or with [count] 2 or more selects the word; later drags extend the selection (ui/widgets statements 5, 12 and 56). */
    fun press(x: Double, shift: Boolean, count: Int) {
        model.onClick(x, shift, count >= 2)
        dragging = true
    }

    fun drag(x: Double) {
        if (dragging) model.onDrag(x)
    }

    fun release() {
        dragging = false
    }

    /** [layoutKey] is the key the keyboard layout puts on [key]; the shortcuts use it, the shortcut modifier is Command on Mac ([isMac]). */
    fun key(key: KeyCodes, repeat: Boolean, mods: ContainerInput.Modifiers, layoutKey: KeyCodes, isMac: Boolean): Boolean {
        var flags = 0
        if (mods.shift) flags = flags or WidgetKeys.MOD_SHIFT
        if (mods.control) flags = flags or WidgetKeys.MOD_CTRL
        if (mods.alt) flags = flags or WidgetKeys.MOD_ALT
        if (mods.command) flags = flags or WidgetKeys.MOD_CMD
        return model.onKey(WidgetKeys.fromKeyCode(key, flags, repeat, isMac, layoutKey))
    }

    fun selectAll() {
        model.moveCursor(model.value.length, false)
        model.setAnchor(0)
    }

    /** Statement 57 at (x, y): the text, the selection, then the cursor, all in [color]. */
    fun draw(hud: HudCanvas, x: Int, y: Int, color: Int) {
        model.x = x
        model.y = y
        val layout = model.layout()
        val top = model.textTop
        for ((left, piece) in layout.pieces) hud.text(TextComponent(piece), left, top, color)
        layout.selection?.let { hud.selection(it.x, it.y, it.width, it.height, model.invert) }
        val cursorX = hud.offset.x + layout.cursorX
        val cursorY = hud.offset.y + top
        val layer = hud.gui.preedit
        if (model.preedit.composition != null) layer.register(model.preedit, cursorX, cursorY)
        else if (model.active && model.focused && model.editable) layer.report(model.preedit, cursorX, cursorY)
        if (!layout.cursorShown) return
        if (layout.insertMode) hud.fill(layout.cursorX, top - 1, layout.cursorX + 1, top + 10, color) else hud.text(TextComponent("_"), layout.cursorX, top, color)
    }
}
