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
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.LecternMenu
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.item.items.book.WritableBookItem
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.click.ChangePageClickEvent
import org.libreblock.data.text.events.click.ClickEvent
import org.libreblock.data.text.events.click.SendMessageClickEvent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.primitive.AtlasImageElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.screen.container.LecternState
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditScreenSpec.Rect
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.item.BookC2SP

/** Book pages of an item stack (statement 16): written pages, else writable pages as literal text, else null. */
object BookContent {
    private fun page(entry: Any?, filtering: Boolean): Any? {
        val map = entry as? Map<*, *> ?: return entry
        return (if (filtering) map["filtered"] else null) ?: map["raw"]
    }

    fun writable(stack: ItemStack?, filtering: Boolean): List<String>? {
        if (stack == null || WritableBookItem.CONTENT in stack.components.removed) return null
        val content = stack.components[WritableBookItem.CONTENT] as? Map<*, *>
        if (content != null) return (content["pages"] as? List<*>)?.map { page(it, filtering)?.toString() ?: "" } ?: emptyList()
        return if (stack.item.identifier == WritableBookItem.identifier) emptyList() else null
    }

    fun pages(session: PlaySession, stack: ItemStack?, filtering: Boolean): List<ChatComponent>? {
        val written = stack?.components?.get(WritableBookItem.WRITTEN_CONTENT) as? Map<*, *>
        if (written != null) return (written["pages"] as? List<*>)?.map { ChatComponent.of(page(it, filtering), translator = session.language) } ?: emptyList()
        return writable(stack, filtering)?.map { TextComponent(it) }
    }

    fun withPages(stack: ItemStack, pages: List<String>) = stack.copy(
        components = stack.components.copy(
            added = stack.components.added + (WritableBookItem.CONTENT to mapOf("pages" to pages.map { mapOf("raw" to it, "filtered" to null) })),
            removed = stack.components.removed - WritableBookItem.CONTENT,
        ),
    )
}

private val BOOK_TEXT = TextRenderProperties(shadow = false, charSpacing = EditScreen.COMPACT_SPACING, fallbackColor = EditScreen.argb(EditScreenSpec.BOOK_TEXT_COLOR))

private fun EditScreen.drawBook(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
    val book = EditScreenSprites[guiRenderer, "book"] ?: return
    AtlasImageElement(guiRenderer, book, size = Vec2f(EditScreenSpec.BOOK_SIZE, EditScreenSpec.BOOK_SIZE)).render(offset + Vec2f(EditScreenSpec.bookLeft(width), EditScreenSpec.BOOK_TOP), consumer, options)
}

private fun EditScreen.drawIndicator(page: Int, count: Int, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
    val text = translate("book.pageIndicator", page, count)
    drawText(text, EditScreenSpec.indicatorRight(width) - textWidth(text), EditScreenSpec.INDICATOR_Y, EditScreenSpec.BOOK_TEXT_COLOR, consumer, options, offset)
}

/** Writable book editor (statements 7 to 13). */
class BookEditScreen(guiRenderer: GUIRenderer, val hand: Hands, pages: List<String>) : EditScreen(guiRenderer) {
    val model = BookEditModel(pages)
    val signing = BookSignScreen(guiRenderer, this)
    val slot get() = EditScreenSpec.editSlot(hand == Hands.OFF, session.player.items.hotbar)
    private lateinit var page: EditTextInput
    private lateinit var back: Widget
    private lateinit var forward: Widget

    override fun layout(width: Int, height: Int, resize: Boolean) {
        clearWidgets()
        val page = EditTextInput(guiRenderer, EditScreenSpec.loadPage(model.current), EditScreenSpec.PAGE_LENGTH, BOOK_TEXT, multiline = true,
            insertion = { text, start, end, insert -> EditScreenSpec.insertPage(text, start, end, insert) { wrappedLines(it, EditScreenSpec.PAGE_WIDTH) } },
            onChange = { model.current = this.page.value },
        )
        page.prefMaxSize = Vec2f(EditScreenSpec.PAGE_WIDTH.toFloat(), -1.0f)
        this.page = page
        val box = add(page, EditScreenSpec.pageEditBox(width))
        back = add(PageButtonElement(guiRenderer, false, true) { previous() }, EditScreenSpec.pageBack(width), focusOnClick = false)
        forward = add(PageButtonElement(guiRenderer, true, true) { next() }, EditScreenSpec.pageForward(width), focusOnClick = false)
        button(translate("book.signButton"), EditScreenSpec.leftButton(width)) { replace(signing) }
        button(translate("gui.done"), EditScreenSpec.rightButton(width)) { done() }
        focusField(box)
        update()
    }

    override fun onOpen() {
        resetLayout()
        super.onOpen()
    }

    override fun narration() = EditScreenSpec.bookNarration(translate("book.edit.title").plain, translate("book.pageIndicator", model.page + 1, model.pages.size).plain)

    private fun update() {
        back.visible = model.backVisible
        forward.visible = model.forwardVisible
        if (focused?.visible == false) focus(null)
        cacheUpToDate = false
    }

    private fun reload() {
        page.replace(EditScreenSpec.loadPage(model.current))
        update()
    }

    fun previous() {
        model.back()
        reload()
    }

    fun next() {
        model.forward()
        reload()
    }

    private fun done() {
        close()
        val pages = model.donePages()
        session.player.items.inventory[hand]?.let { session.player.items.inventory[hand] = BookContent.withPages(it, pages) }
        session.connection.send(BookC2SP(slot, pages.toTypedArray(), null))
    }

    override fun keyBefore(key: KeyCodes): Boolean {
        when (key) {
            KeyCodes.KEY_PAGE_UP -> previous()
            KeyCodes.KEY_PAGE_DOWN -> next()
            else -> return false
        }
        return true
    }

    override fun drawBackground(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) = drawBook(offset, consumer, options)

    override fun drawForeground(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) = drawIndicator(model.page + 1, model.pages.size, offset, consumer, options)
}

/** Book signing screen paired with [editor] (statements 14 and 15). */
class BookSignScreen(guiRenderer: GUIRenderer, val editor: BookEditScreen) : EditScreen(guiRenderer) {
    override fun narration() = translate("book.sign.title").plain
    var savedTitle = ""
        private set
    private lateinit var title: EditTextInput
    private lateinit var titleBox: Widget
    private lateinit var sign: ButtonElement

    override fun layout(width: Int, height: Int, resize: Boolean) {
        clearWidgets()
        title = EditTextInput(guiRenderer, savedTitle, EditScreenSpec.TITLE_LENGTH, BOOK_TEXT, onChange = { update() }, narration = "book.sign.titlebox")
        titleBox = add(title, EditScreenSpec.titleBox(width), centered = true)
        sign = button(translate("book.finalizeButton"), EditScreenSpec.leftButton(width)) { sign() }.element as ButtonElement
        button(translate("gui.cancel"), EditScreenSpec.rightButton(width)) { cancel() }
        focusField(titleBox)
        update()
    }

    override fun onOpen() {
        resetLayout()
        super.onOpen()
    }

    private fun update() {
        sign.disabled = EditScreenSpec.isBlank(title.value)
        cacheUpToDate = false
    }

    private fun cancel() {
        savedTitle = title.value
        replace(editor)
    }

    private fun sign() {
        close()
        session.connection.send(BookC2SP(editor.slot, editor.model.pages.toTypedArray(), EditScreenSpec.trimTitle(title.value)))
    }

    override fun keyAfter(key: KeyCodes): Boolean {
        if ((key != KeyCodes.KEY_ENTER && key != KeyCodes.KEY_KP_ENTER) || focused !== titleBox || title.value.isEmpty()) return false
        sign()
        return true
    }

    override fun drawBackground(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) = drawBook(offset, consumer, options)

    override fun drawForeground(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val edit = translate("book.editTitle")
        drawText(edit, EditScreenSpec.centeredOnPage(width, textWidth(edit)), 34, EditScreenSpec.BOOK_TEXT_COLOR, consumer, options, offset)
        val author = translate("book.byAuthor", TextComponent(session.player.additional.name).color(ChatColors.DARK_GRAY))
        drawText(author, EditScreenSpec.centeredOnPage(width, textWidth(author)), 60, EditScreenSpec.AUTHOR_COLOR, consumer, options, offset)
        drawText(translate("book.finalizeWarning"), EditScreenSpec.pageTextX(width), 82, EditScreenSpec.BOOK_TEXT_COLOR, consumer, options, offset, maxWidth = EditScreenSpec.PAGE_WIDTH)
    }
}

/** Written book reader (statements 16 to 19); the lectern overrides navigation, controls and click events. */
open class BookViewScreen(guiRenderer: GUIRenderer, pages: List<ChatComponent>, private val sound: Boolean = true) : EditScreen(guiRenderer) {
    protected var pages = pages
        private set
    val model = BookViewModel(pages.size)
    private val text = TextElement(guiRenderer, ChatComponent.EMPTY, background = null, properties = BOOK_TEXT)
    private lateinit var back: Widget
    private lateinit var forward: Widget

    override fun layout(width: Int, height: Int, resize: Boolean) {
        clearWidgets()
        back = add(PageButtonElement(guiRenderer, false, sound) { previous() }, EditScreenSpec.pageBack(width), focusOnClick = false)
        forward = add(PageButtonElement(guiRenderer, true, sound) { next() }, EditScreenSpec.pageForward(width), focusOnClick = false)
        add(text, pageRect(), focusable = false)
        text.ignoreDisplaySize = true
        text.prefMaxSize = Vec2f(EditScreenSpec.PAGE_WIDTH.toFloat(), (EditScreenSpec.MAX_LINES * EditScreenSpec.LINE_HEIGHT).toFloat())
        controls(width)
        show()
        initialFocus()
    }

    override fun narration(): String {
        val (page, count) = model.indicator
        return EditScreenSpec.bookViewNarration(translate("book.view.title").plain, translate("book.pageIndicator", page, count).plain, (pages.getOrNull(model.page) ?: ChatComponent.EMPTY).plain)
    }

    private fun pageRect() = Rect(EditScreenSpec.pageTextX(width), EditScreenSpec.PAGE_TEXT_Y, EditScreenSpec.PAGE_WIDTH, EditScreenSpec.MAX_LINES * EditScreenSpec.LINE_HEIGHT)

    protected open fun controls(width: Int) {
        button(translate("gui.done"), EditScreenSpec.wideButton(width)) { close() }
    }

    protected fun setPages(pages: List<ChatComponent>) {
        this.pages = pages
        model.setContent(pages.size)
        update()
    }

    private fun show() {
        back.visible = model.backVisible
        forward.visible = model.forwardVisible
        if (focused?.visible == false) focus(null)
        text.text = pages.getOrNull(model.page) ?: ChatComponent.EMPTY
        cacheUpToDate = false
    }

    /** Shows the current page and hovers what it has below the resting pointer. */
    protected fun update() {
        if (!::back.isInitialized) return
        show()
        guiRenderer.hover()
    }

    protected open fun previous() {
        model.back()
        update()
    }

    protected open fun next() {
        model.forward()
        update()
    }

    override fun keyAfter(key: KeyCodes): Boolean {
        when (key) {
            KeyCodes.KEY_PAGE_UP -> previous()
            KeyCodes.KEY_PAGE_DOWN -> next()
            else -> return false
        }
        return true
    }

    override fun clickBefore(x: Int, y: Int, button: MouseButtons): Boolean {
        if (button != MouseButtons.LEFT) return false
        val rect = pageRect()
        if (x < rect.x || y < rect.y || x >= rect.x + rect.width || y >= rect.y + rect.height) return false
        val event = text.getTextComponentAt(Vec2f(x - rect.x, y - rect.y)) { it.clickEvent != null }?.first?.clickEvent ?: return false
        click(event)
        return true
    }

    protected open fun click(event: ClickEvent) {
        when (event) {
            is ChangePageClickEvent -> {
                model.changePage(event.page)
                update()
            }

            is SendMessageClickEvent -> runCommand(event.message)
            else -> event.onClick(guiRenderer, Vec2f.EMPTY, MouseButtons.LEFT, MouseActions.PRESS)
        }
    }

    protected fun runCommand(command: String) {
        close()
        SendMessageClickEvent.run(guiRenderer, command)
    }

    override fun drawBackground(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) = drawBook(offset, consumer, options)

    override fun drawForeground(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val (page, count) = model.indicator
        drawIndicator(page, count, offset, consumer, options)
    }
}

/** Lectern book view (statements 16 to 19; inventory/containers, Lectern). */
class LecternScreen(guiRenderer: GUIRenderer, val container: LecternMenu) : BookViewScreen(guiRenderer, emptyList(), false), EscapeHandler {
    override val pausesGame: Boolean get() = false
    private val state = LecternState(container)
    private var book: ItemStack? = null
    private var changes = -1
    private val chosenAt = session.player.items.serverChanges
    private var stale = false

    override fun layout(width: Int, height: Int, resize: Boolean) {
        refresh()
        super.layout(width, height, resize)
    }

    override fun onEscape() {
        container.close()
        close()
    }

    override fun controls(width: Int) {
        if (!session.player.abilities.mayBuild) {
            button(translate("gui.done"), EditScreenSpec.wideButton(width)) { onEscape() }
            return
        }
        button(translate("gui.done"), EditScreenSpec.leftButton(width)) { onEscape() }
        button(translate("lectern.take_book"), EditScreenSpec.rightButton(width)) { state.pressTakeBook() }
    }

    private fun refresh() {
        if (container.pageChanges != changes) {
            changes = container.pageChanges
            read(container.pageBook)
            model.show(container.page)
            update()
        }
        read(container.book)
    }

    private fun read(stack: ItemStack?) {
        if (stack === book) return
        book = stack
        setPages(BookContent.pages(session, stack, session.account.textFiltering) ?: emptyList())
    }

    override fun tick() {
        refresh()
        super.tick()
    }

    override fun previous() = state.pressBack()
    override fun next() = state.pressForward()

    override fun click(event: ClickEvent) {
        when (event) {
            is ChangePageClickEvent -> state.handleChangePage(event.page)
            is SendMessageClickEvent -> {
                container.close()
                runCommand(event.message)
            }

            else -> super.click(event)
        }
    }

    override fun onOpen() {
        super.onOpen()
        if (stale || !session.player.items.activate(container, chosenAt)) {
            stale = true
            guiRenderer.context.queue += { close() }
        }
    }
}
