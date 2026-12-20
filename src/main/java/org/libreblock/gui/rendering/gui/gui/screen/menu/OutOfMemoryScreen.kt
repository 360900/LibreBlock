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

package org.libreblock.gui.rendering.gui.gui.screen.menu

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.shutdown.ShutdownManager
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.GlyphWidths
import org.libreblock.gui.rendering.gui.widgets.TextWrap
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

/** The out-of-memory screen of spec other/gaps-8 Part 1; the message is LibreBlock's own text (Open questions 5). */
class OutOfMemoryScreen(guiRenderer: GUIRenderer) : SpecScreen(guiRenderer) {
    private val panel = add(Panel(guiRenderer, IntegratedLanguage.LANGUAGE.forceTranslate(libreblock(MESSAGE)).message))
    private val toTitle = button(tr("gui.toTitle")) { guiRenderer.gui.open(TitleScreen) }
    private val quit = button(tr("menu.quit")) { ShutdownManager.shutdown() }

    override val narrationTitle get() = tr("outOfMemory.title").plain

    init {
        canPop = false
    }

    override fun layout(width: Int, height: Int) {
        val layout = layout(width, height, panel.lines.size)
        move(panel, layout.panel.x, layout.panel.y)
        move(toTitle, layout.toTitle.x, layout.toTitle.y)
        move(quit, layout.quit.x, layout.quit.y)
    }

    override fun drawForeground(canvas: HudCanvas) {
        val title = tr("outOfMemory.title")
        canvas.text(title, ScreenSpec.alignX(width, canvas.width(title)), ScreenSpec.HeaderFooter(width, height).titleY)
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (key == KeyCodes.KEY_ESCAPE) return true
        return super.onKey(key, type)
    }

    /** The focusable text panel of other/gaps-6 statement 24.1 with this screen's values (statement 3.2). */
    private class Panel(guiRenderer: GUIRenderer, private val text: String) : Element(guiRenderer), NarratableWidget {
        val lines = TextWrap.wrap(text, WRAP, GlyphWidths { guiRenderer.context.font.default[it]?.advance ?: 0.0f }).map { text.substring(it.begin, it.end) }
        private var focused = false
        override val canFocus get() = true

        init {
            _size = Vec2f(WIDTH, panelHeight(lines.size))
        }

        override fun narrate(output: NarrationOutput, focused: Boolean) = WidgetNarration.text(output, text)

        override fun onFocusChange(focused: Boolean) {
            this.focused = focused
            cacheUpToDate = false
        }

        override fun forceSilentApply() {
            cacheUpToDate = false
        }

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            val canvas = HudCanvas(guiRenderer, offset, consumer, options)
            val height = size.y.toInt()
            val outline = if (focused) HudCanvas.WHITE else OUTLINE
            canvas.fill(1, 0, WIDTH, height, BLACK)
            canvas.fill(0, 0, WIDTH, 1, outline)
            canvas.fill(0, height - 1, WIDTH, height, outline)
            canvas.fill(0, 0, 1, height, outline)
            canvas.fill(WIDTH - 1, 0, WIDTH, height, outline)
            for ((index, line) in lines.withIndex()) {
                val text = TextComponent(line)
                canvas.text(text, ScreenSpec.centeredLeft(WIDTH / 2, canvas.width(text)), PADDING + index * ScreenSpec.FONT_HEIGHT)
            }
        }
    }

    data class Layout(val panel: ScreenSpec.Point, val panelHeight: Int, val toTitle: ScreenSpec.Point, val quit: ScreenSpec.Point)

    companion object : GUIBuilder<LayoutedGUIElement<OutOfMemoryScreen>> {
        const val WIDTH = 300
        const val WRAP = 292
        const val PADDING = 4
        const val SPACING = 8
        const val MESSAGE = "out_of_memory.message"
        private const val BLACK = 0xFF000000.toInt()
        private const val OUTLINE = 0xFFA0A0A0.toInt()

        fun panelHeight(lines: Int) = ScreenSpec.FONT_HEIGHT * lines + 2 * PADDING

        /** Statement 3 for a [width] by [height] GUI and a message of [lines] lines. */
        fun layout(width: Int, height: Int, lines: Int): Layout {
            val frame = ScreenSpec.HeaderFooter(width, height)
            val panelHeight = panelHeight(lines)
            val row = ScreenSpec.alignX(width, 2 * ScreenSpec.BUTTON_WIDTH + SPACING)
            val y = frame.footerButtonY
            return Layout(ScreenSpec.Point(ScreenSpec.alignX(width, WIDTH), frame.contentTop(panelHeight)), panelHeight, ScreenSpec.Point(row, y), ScreenSpec.Point(row + ScreenSpec.BUTTON_WIDTH + SPACING, y))
        }

        override fun build(guiRenderer: GUIRenderer) = LayoutedGUIElement(OutOfMemoryScreen(guiRenderer))
    }
}
