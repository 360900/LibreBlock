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

package org.libreblock.gui.rendering.gui.hud

import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.mesh.GuiCacheCheck

/** The texts drawn by [HudCanvas], kept laid out while the same text is drawn again. */
class TextCache(private val gui: GUIRenderer) {
    private val texts = Kept<Key, TextElement>(TEXTS)
    private val widths = Kept<ChatComponent, Int>(WIDTHS)
    private var fonts = -1
    private var size = gui.scaledSize

    private class Kept<K, V>(private val limit: Int) : LinkedHashMap<K, V>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>) = size > limit
    }

    /** [line]: one unbounded line; else at most [maxWidth] wide, or the GUI width when null. */
    private data class Key(val text: ChatComponent, val properties: TextRenderProperties, val line: Boolean, val maxWidth: Float?)

    private fun refresh() {
        val fonts = gui.context.fontRevision
        val size = gui.scaledSize
        if (fonts == this.fonts && size == this.size) return
        texts.clear()
        widths.clear()
        this.fonts = fonts
        this.size = size
    }

    /** Runs [draw] with the element of [text]; one at a time, as the HUD elements and screens are prepared on several threads. */
    fun <T> use(text: ChatComponent, properties: TextRenderProperties, line: Boolean, maxWidth: Float?, draw: (TextElement) -> T): T {
        fun create() = if (line) HudCanvas.line(gui, text, properties) else HudCanvas.textElement(gui, text, properties, maxWidth)
        if (wraps(text) || GuiCacheCheck.bypass) return draw(create())
        synchronized(this) {
            refresh()
            val key = Key(text, properties, line, maxWidth)
            // the key holds a copy: a text that is changed later is another text
            val element = texts[key] ?: create().also { texts[key.copy(text = text.copy())] = it }
            return draw(element)
        }
    }

    fun width(text: ChatComponent): Int {
        if (wraps(text) || GuiCacheCheck.bypass) return TextLayout.width(text, gui.context.font)
        synchronized(this) {
            refresh()
            return widths[text] ?: TextLayout.width(text, gui.context.font).also { widths[text.copy()] = it }
        }
    }

    companion object {
        private const val TEXTS = 512
        private const val WIDTHS = 1024

        /** Whether [text] holds pieces of an already split text, whose line style equality leaves out. */
        private fun wraps(text: ChatComponent): Boolean = when (text) {
            is TextComponent -> text.wrap != null || text.continuation
            is BaseComponent -> text.parts.any(::wraps)
            else -> false
        }
    }
}
