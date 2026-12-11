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

package org.libreblock.gui.rendering.gui.gui.screen

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.BookSignSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.modding.event.events.OpenBookEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen

/** Book reading (spec ui/screens statement 62). */
class BookScreen(guiRenderer: GUIRenderer, val pages: List<ChatComponent>) : SpecScreen(guiRenderer, Backgrounds.IN_GAME) {
    var page = 0
        private set
    private val text = add(TextElement(guiRenderer, pages.firstOrNull() ?: ChatComponent.EMPTY, background = null, properties = TEXT))
    private val next = add(PageButton("widget/page_forward") { turn(1) })
    private val previous = add(PageButton("widget/page_backward") { turn(-1) })
    private val done = button(tr("gui.done"), 200) { guiRenderer.gui.pop() }

    init {
        text.prefMaxSize = Vec2f(BookSignSpec.TEXT_WIDTH, BookSignSpec.LINES * 9)
    }

    fun turn(delta: Int) {
        val target = (page + delta).coerceIn(0, maxOf(0, pages.size - 1))
        if (target == page) return
        page = target
        text.text = pages[page]
        context.session?.world?.audio?.play2D(PAGE_TURN)
        forceSilentApply()
    }

    override fun layout(width: Int, height: Int) {
        val (back, forward) = BookSignSpec.pageButtons(page, pages.size)
        BookSignSpec.next(width).let { move(next, it.x, it.y, forward) }
        BookSignSpec.previous(width).let { move(previous, it.x, it.y, back) }
        BookSignSpec.readingDone(width).let { move(done, it.x, it.y) }
        move(text, BookSignSpec.textX(width), BookSignSpec.lineY(0))
    }

    override fun drawBackground(canvas: HudCanvas) {
        super.drawBackground(canvas)
        val left = BookSignSpec.bookLeft(width).toFloat()
        canvas.sprite(ScreenSprites[guiRenderer, ScreenSprites.BOOK], left, 2.0f, BookSignSpec.BOOK_SIZE.toFloat(), BookSignSpec.BOOK_SIZE.toFloat())
        val indicator = tr("book.pageIndicator", page + 1, maxOf(1, pages.size))
        canvas.text(indicator, BookSignSpec.indicatorRight(width) - canvas.width(indicator), BookSignSpec.INDICATOR_Y, BLACK, shadow = false)
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type == KeyChangeTypes.PRESS) when (key) {
            KeyCodes.KEY_PAGE_UP -> return true.also { turn(-1) }
            KeyCodes.KEY_PAGE_DOWN -> return true.also { turn(1) }
            else -> Unit
        }
        return super.onKey(key, type)
    }

    private inner class PageButton(private val sprite: String, private val onClick: () -> Unit) : Element(guiRenderer) {
        private var hovered = false

        init {
            _size = Vec2f(BookSignSpec.PAGE_BUTTON_WIDTH, BookSignSpec.PAGE_BUTTON_HEIGHT)
        }

        override fun forceSilentApply() = Unit

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            HudCanvas(guiRenderer, offset, consumer, options).sprite(ScreenSprites[guiRenderer, if (hovered) sprite + "_highlighted" else sprite], 0.0f, 0.0f, size.x, size.y)
        }

        override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
            hovered = true
            cacheUpToDate = false
            return true
        }

        override fun onMouseLeave(): Boolean {
            hovered = false
            cacheUpToDate = false
            return true
        }

        override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
            if (button == MouseButtons.LEFT && action == MouseActions.PRESS) onClick()
            return true
        }
    }

    companion object {
        private val PAGE_TURN = minecraft("item.book.page_turn")
        private val CONTENT = minecraft("written_book_content")
        private const val BLACK = 0xFF000000.toInt()
        private val TEXT = TextRenderProperties(charSpacing = CharSpacing(0.0f, 1.0f), shadow = false, fallbackColor = HudCanvas.argb(BLACK))

        /** Pages of a written book's raw page texts. */
        fun pages(stack: ItemStack?): List<ChatComponent> {
            val content = stack?.components?.get(CONTENT)?.unsafeCast<Map<String, Any?>>() ?: return emptyList()
            val pages = content["pages"]?.unsafeCast<List<Map<String, Any?>>>() ?: return emptyList()
            return pages.map { ChatComponent.of(it["raw"]) }
        }

        fun register(guiRenderer: GUIRenderer) {
            guiRenderer.context.requireSession().events.listen<OpenBookEvent> { event ->
                val stack = event.session.player.items.inventory[event.hand]
                guiRenderer.context.queue += { guiRenderer.gui.push(BookScreen(guiRenderer, pages(stack))) }
            }
        }
    }
}
