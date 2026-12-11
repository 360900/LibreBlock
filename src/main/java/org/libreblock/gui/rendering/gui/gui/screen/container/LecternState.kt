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

package org.libreblock.gui.rendering.gui.gui.screen.container

import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.LecternMenu
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips.tr
import org.libreblock.gui.rendering.gui.gui.screen.edit.BookViewModel
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditScreenSpec
import org.libreblock.protocol.packets.c2s.play.chat.CommandC2SP

/** Lectern book view state and buttons, shared by the lectern book view screen (Animated widgets, Lectern; geometry from ui/book-sign-edit). */
class LecternState(val menu: LecternMenu) {
    var pages: List<ChatComponent> = emptyList()
        private set
    var shownPage: Int = 0
        private set

    private var lastStack: ItemStack? = null
    private var lastDataPage: Int = menu.data[0]

    init {
        readBook()
        shownPage = menu.data[0].coerceIn(0, maxOf(pages.size - 1, 0))
    }

    val pageCount get() = pages.size
    val backVisible get() = shownPage > 0
    val forwardVisible get() = shownPage < pages.size - 1

    fun poll() {
        val current = menu.slots[0].stack
        if (current != lastStack) {
            lastStack = current
            readBook()
            shownPage = shownPage.coerceIn(0, maxOf(pages.size - 1, 0))
        }
        val dataPage = menu.data[0]
        if (dataPage != lastDataPage) {
            lastDataPage = dataPage
            shownPage = dataPage.coerceIn(0, maxOf(pages.size - 1, 0))
        }
    }

    private fun readBook() {
        val stack = menu.slots[0].stack
        if (stack == null) {
            pages = emptyList()
            return
        }
        val session = menu.session
        val written = ItemRules.component(session, stack, WRITTEN_BOOK_CONTENT) as? Map<*, *>
        if (written != null) {
            val rawPages = written["pages"] as? List<*> ?: emptyList<Any?>()
            pages = rawPages.map { parsePage(it, written = true) }
            return
        }
        val writable = ItemRules.component(session, stack, WRITABLE_BOOK_CONTENT) as? Map<*, *>
        if (writable != null) {
            val rawPages = writable["pages"] as? List<*> ?: emptyList<Any?>()
            pages = rawPages.map { parsePage(it, written = false) }
            return
        }
        pages = emptyList()
    }

    private fun parsePage(entry: Any?, written: Boolean): ChatComponent {
        val raw = when (entry) {
            is Map<*, *> -> entry["raw"]
            else -> entry
        }
        return if (written) ChatComponent.of(raw, null) else TextComponent(raw?.toString() ?: "")
    }

    fun currentPageText(): ChatComponent = pages.getOrNull(shownPage) ?: ChatComponent.EMPTY

    fun indicatorArgs(): Pair<Int, Int> = Pair(shownPage + 1, maxOf(pages.size, 1))

    fun pressBack() = menu.button(LecternMenu.PREVIOUS)
    fun pressForward() = menu.button(LecternMenu.NEXT)
    fun pressTakeBook() = menu.button(LecternMenu.TAKE)

    private var closed = false

    /** Closes from the client once (closing rule 1): the container-close packet with the lectern's window id. */
    fun close() {
        if (closed) return
        closed = true
        menu.close()
    }

    /** Presses a control row button: Take Book sends button 3 and keeps the screen, Done closes from the client. Returns whether the screen closes. */
    fun pressControl(id: String): Boolean {
        if (id == "take_book") {
            pressTakeBook()
            return false
        }
        close()
        return true
    }

    /** The page button under the absolute point: "back" or "forward" while visible (Lectern rule 4). */
    fun pageButtonAt(screenWidth: Int, x: Int, y: Int): String? {
        if (backVisible && EditScreenSpec.pageBack(screenWidth).contains(x, y)) return "back"
        if (forwardVisible && EditScreenSpec.pageForward(screenWidth).contains(x, y)) return "forward"
        return null
    }

    /**
     * The book view (Lectern rules 1, 4, 6 and 7): the book image, the visible page buttons (highlighted while [highlighted] names them), then the
     * page indicator right-aligned at book left + 148 and at most [MAX_LINES] page text lines, black without shadow.
     */
    fun plan(screenWidth: Int, highlighted: String?, measure: (ChatComponent) -> Int): List<Draw> {
        val left = bookLeft(screenWidth)
        val plan = arrayListOf<Draw>(Draw.Background("book", left, BOOK_TOP, 0, 0, 192, 192))
        if (backVisible) plan += sprite(if (highlighted == "back") "widget/page_backward_highlighted" else "widget/page_backward", EditScreenSpec.pageBack(screenWidth))
        if (forwardVisible) plan += sprite(if (highlighted == "forward") "widget/page_forward_highlighted" else "widget/page_forward", EditScreenSpec.pageForward(screenWidth))
        val (page, total) = indicatorArgs()
        val indicator = menu.session.language.tr("book.pageIndicator", page, total)
        plan += Draw.Text(indicator, EditScreenSpec.indicatorRight(screenWidth) - measure(indicator), EditScreenSpec.INDICATOR_Y, TEXT_COLOR, false)
        val text = currentPageText()
        if (text.message.isNotEmpty()) {
            for ((i, line) in ContainerTooltips.wrapText(text, EditScreenSpec.PAGE_WIDTH, measure).take(MAX_LINES).withIndex()) {
                plan += Draw.Text(line, EditScreenSpec.pageTextX(screenWidth), EditScreenSpec.PAGE_TEXT_Y + EditScreenSpec.LINE_HEIGHT * i, TEXT_COLOR, false)
            }
        }
        return plan
    }

    /** Handles a change_page click event (Lectern rule 8): sends 100 + p - 1 iff p - 1 != data[0]. */
    fun handleChangePage(page: Int): Boolean {
        if (page < 1) return false
        menu.button(BookViewModel.lecternChangePage(page, menu.page) ?: return false)
        return true
    }

    /** Handles a run_command click event (Lectern rule 8): closes from client first, then runs command without leading '/'. */
    fun handleRunCommand(command: String) {
        close()
        menu.session.connection.send(CommandC2SP(command.removePrefix("/")))
    }

    companion object {
        val WRITTEN_BOOK_CONTENT = minecraft("written_book_content")
        val WRITABLE_BOOK_CONTENT = minecraft("writable_book_content")

        fun bookLeft(screenWidth: Int) = EditScreenSpec.bookLeft(screenWidth)
        const val BOOK_TOP = EditScreenSpec.BOOK_TOP
        const val MAX_LINES = EditScreenSpec.MAX_LINES
        const val TEXT_COLOR = EditScreenSpec.BOOK_TEXT_COLOR

        private fun sprite(path: String, rect: EditScreenSpec.Rect) = Draw.Sprite(path, rect.x, rect.y, rect.width, rect.height)

        private fun EditScreenSpec.Rect.contains(x: Int, y: Int) = x >= this.x && y >= this.y && x < this.x + width && y < this.y + height

        fun controlButtons(screenWidth: Int, mayBuild: Boolean): List<ControlButton> = if (mayBuild) {
            listOf(button("done", "gui.done", EditScreenSpec.leftButton(screenWidth)), button("take_book", "lectern.take_book", EditScreenSpec.rightButton(screenWidth)))
        } else {
            listOf(button("done", "gui.done", EditScreenSpec.wideButton(screenWidth)))
        }

        private fun button(id: String, key: String, rect: EditScreenSpec.Rect) = ControlButton(id, key, rect.x, rect.y, rect.width, rect.height)
    }

    data class ControlButton(val id: String, val key: String, val x: Int, val y: Int, val width: Int, val height: Int)
}
