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

import org.junit.jupiter.api.Test
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.items.book.WritableBookItem
import org.libreblock.data.text.events.click.ChangePageClickEvent
import org.libreblock.data.text.events.click.ClickEvents
import org.libreblock.data.text.events.click.OpenURLClickEvent
import org.libreblock.data.text.events.click.SendMessageClickEvent
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditScreenSpec.Rect
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EditScreenSpecTest {
    private fun width(text: String) = text.sumOf { if (it == ' ') 4 else 6 }

    /** Lines of [text] wrapped at 114 pixels by characters of 6 pixels, a trailing line feed adding no line. */
    private fun lines(text: String): Int {
        val parts = text.split('\n').let { if (text.endsWith('\n')) it.dropLast(1) else it }
        return maxOf(parts.sumOf { maxOf((width(it) + 113) / 114, 1) }, 1)
    }

    @Test
    fun `technical editors need instant build and game master permission`() {
        assertTrue(EditScreenSpec.gameMasterAllowed(true, 2))
        assertFalse(EditScreenSpec.gameMasterAllowed(true, 1))
        assertFalse(EditScreenSpec.gameMasterAllowed(false, 4))
    }

    @Test
    fun `writable book editor layout at width 400`() {
        assertEquals(104, EditScreenSpec.bookLeft(400))
        assertEquals(252, EditScreenSpec.indicatorRight(400))
        assertEquals(Rect(135, 28, 122, 134), EditScreenSpec.pageEditBox(400))
        assertEquals(139, EditScreenSpec.pageEditBox(400).x + 4)
        assertEquals(32, EditScreenSpec.pageEditBox(400).y + 4)
        assertEquals(2, EditScreenSpec.BOOK_TOP)
        assertEquals(18, EditScreenSpec.INDICATOR_Y)
        assertEquals(Rect(147, 159, 23, 13), EditScreenSpec.pageBack(400))
        assertEquals(Rect(220, 159, 23, 13), EditScreenSpec.pageForward(400))
        assertEquals(Rect(100, 196, 98, 20), EditScreenSpec.leftButton(400))
        assertEquals(Rect(202, 196, 98, 20), EditScreenSpec.rightButton(400))
        assertEquals(Rect(100, 196, 200, 20), EditScreenSpec.wideButton(400))
    }

    @Test
    fun `book editor starts with one page and filters typed characters`() {
        assertEquals(listOf(""), BookEditModel(emptyList()).pages)
        assertEquals("ab\ncd", EditScreenSpec.filterPage("a§b\n\u0001c\u007fd"))
    }

    @Test
    fun `page edits truncate to the remaining capacity before replacing the selection`() {
        val full = "a".repeat(1024)
        assertEquals("a".repeat(1014), EditScreenSpec.insertPage(full, 0, 10, "b") { 1 })
        assertEquals("ab", EditScreenSpec.insertPage("a", 1, 1, "b", ::lines))
    }

    @Test
    fun `page edits beyond fourteen lines are rejected`() {
        val thirteen = "a\n".repeat(13) + "a"
        assertEquals(14, EditScreenSpec.pageLines(thirteen, ::lines))
        assertNull(EditScreenSpec.insertPage(thirteen, thirteen.length, thirteen.length, "\n", ::lines))
        assertEquals(thirteen + "b", EditScreenSpec.insertPage(thirteen, thirteen.length, thirteen.length, "b", ::lines))
        assertEquals("x".repeat(1024), EditScreenSpec.loadPage("x".repeat(2000)))
    }

    @Test
    fun `done trims trailing empty pages and uses slot 40 for the off hand`() {
        val book = BookEditModel(listOf("a", "", ""))
        assertEquals(listOf("a"), book.donePages())
        assertEquals(40, EditScreenSpec.editSlot(true, 3))
        assertEquals(emptyList(), BookEditModel(listOf("", "")).donePages())
    }

    @Test
    fun `signing keeps all pages and trims the title`() {
        val book = BookEditModel(listOf("a", ""))
        assertEquals(listOf("a", ""), book.pages)
        assertEquals(3, EditScreenSpec.editSlot(false, 3))
        assertEquals("My Book", EditScreenSpec.trimTitle(" My Book "))
    }

    @Test
    fun `a blank title disables signing but enter still sends an empty title`() {
        assertTrue(EditScreenSpec.isBlank(" "))
        assertTrue(EditScreenSpec.isBlank(" "))
        assertFalse(EditScreenSpec.isBlank("a"))
        assertEquals("", EditScreenSpec.trimTitle(" "))
    }

    @Test
    fun `title box is limited to fifteen units`() {
        assertEquals("123456789012345", "1234567890123456".take(EditScreenSpec.TITLE_LENGTH))
        assertEquals(Rect(140, 50, 114, 20), EditScreenSpec.titleBox(400))
        assertEquals(104 + 36 + (114 - 60) / 2, EditScreenSpec.centeredOnPage(400, 60))
    }

    @Test
    fun `page down stops at page 99 without a 101st page`() {
        val book = BookEditModel(List(100) { "" })
        repeat(99) { book.forward() }
        assertEquals(99, book.page)
        assertFalse(book.forwardVisible)
        book.forward()
        assertEquals(99, book.page)
        assertEquals(100, book.pages.size)
    }

    @Test
    fun `next appends a page and previous stops at zero`() {
        val book = BookEditModel(listOf("a"))
        assertFalse(book.backVisible)
        book.forward()
        assertEquals(listOf("a", ""), book.pages)
        assertEquals(1, book.page)
        book.back()
        book.back()
        assertEquals(0, book.page)
    }

    @Test
    fun `standalone change page clamps`() {
        val view = BookViewModel(5)
        view.changePage(99)
        assertEquals(4, view.page)
        view.changePage(2)
        assertEquals(1, view.page)
    }

    @Test
    fun `lectern change page sends unclamped buttons only for other pages`() {
        assertNull(BookViewModel.lecternChangePage(1, 0))
        assertEquals(109, BookViewModel.lecternChangePage(10, 0))
        assertEquals(149, BookViewModel.lecternChangePage(50, 0))
    }

    @Test
    fun `reader indicator and button visibility`() {
        val view = BookViewModel(0)
        assertEquals(Pair(1, 1), view.indicator)
        assertFalse(view.backVisible)
        assertFalse(view.forwardVisible)
        view.setContent(3)
        view.show(5)
        assertEquals(2, view.page)
        assertEquals(Pair(3, 3), view.indicator)
        assertTrue(view.backVisible)
        assertFalse(view.forwardVisible)
        view.setContent(2)
        assertEquals(1, view.page)
        assertEquals("say hi", BookViewModel.command("/say hi"))
        assertEquals("/say", BookViewModel.command("//say"))
    }

    @Test
    fun `plain sign editor layout and color`() {
        assertEquals(104, EditScreenSpec.signStackTop(300, false))
        assertEquals(10, EditScreenSpec.signLineHeight(false))
        assertEquals(Rect(85, 274, 150, 20), EditScreenSpec.signDone(320, 300))
        assertEquals(Rect(-12, -13, 24, 26), EditScreenSpec.signSprite(false, false))
        assertEquals(Rect(-12, -13, 24, 12), EditScreenSpec.signSprite(false, true))
        assertEquals("gui/signs/oak", EditScreenSpec.signTexture(false, "oak"))
        assertEquals(3.9f, EditScreenSpec.signScale(false))
        assertEquals(0xFF66290C.toInt(), EditScreenSpec.signTextColor(DyeColors.ORANGE, false))
    }

    @Test
    fun `hanging sign editor layout and color`() {
        assertEquals(110, EditScreenSpec.signStackTop(300, true))
        assertEquals(9, EditScreenSpec.signLineHeight(true))
        assertEquals(60, EditScreenSpec.signMaxWidth(true))
        assertEquals(Rect(-8, -16, 16, 16), EditScreenSpec.signSprite(true, false))
        assertEquals(4.5f, EditScreenSpec.signScale(true))
        assertEquals(0xFFFF681F.toInt(), EditScreenSpec.signTextColor(DyeColors.ORANGE, true))
    }

    @Test
    fun `sign paste strips formatting then section signs`() {
        val inserted = EditScreenSpec.filterSignInsert("§aabcde§xgh")
        assertEquals("abcdexgh", inserted)
        assertTrue(EditScreenSpec.acceptSignLine("", inserted, 90, ::width))
        assertEquals("hix!", EditScreenSpec.filterSignInsert("§ahi§x!"))
    }

    @Test
    fun `over wide sign lines may shrink but not grow`() {
        val old = "a".repeat(20)
        assertTrue(EditScreenSpec.acceptSignLine(old, "b".repeat(19), 90, ::width))
        assertTrue(EditScreenSpec.acceptSignLine(old, "b".repeat(20), 90, ::width))
        assertFalse(EditScreenSpec.acceptSignLine(old, "b".repeat(21), 90, ::width))
        assertEquals(90, EditScreenSpec.signBoxWidth(30, 90, 400))
        assertEquals(120, EditScreenSpec.signBoxWidth(120, 90, 400))
        assertEquals(400, EditScreenSpec.signBoxWidth(500, 90, 400))
        assertEquals(0, EditScreenSpec.nextSignLine(3))
    }

    @Test
    fun `sign editor closes out of reach`() {
        assertFalse(EditScreenSpec.signInRange(0.5, 1.62, 0.5, 9, 0, 0, 4.5))
        assertFalse(EditScreenSpec.signInRange(0.5, 1.0, 0.5, 9, 0, 0, 4.5))
        assertTrue(EditScreenSpec.signInRange(0.6, 1.0, 0.5, 9, 0, 0, 4.5))
        assertTrue(EditScreenSpec.signSide(1))
        assertFalse(EditScreenSpec.signSide(5))
    }

    @Test
    fun `command block editor layout`() {
        assertEquals(Rect(50, 50, 300, 20), EditScreenSpec.commandBox(400))
        assertEquals(Rect(50, 135, 276, 20), EditScreenSpec.previousOutputBox(400, false))
        assertEquals(Rect(330, 135, 20, 20), EditScreenSpec.trackOutputButton(400, false))
        assertEquals(Rect(46, 165, 100, 20), EditScreenSpec.commandModeButton(400))
        assertEquals(Rect(150, 165, 100, 20), EditScreenSpec.conditionalButton(400))
        assertEquals(Rect(254, 165, 100, 20), EditScreenSpec.automaticButton(400))
        assertEquals(150, EditScreenSpec.previousOutputY(true))
        assertEquals(7, EditScreenSpec.commandFlags(true, true, true))
        assertEquals(Rect(46, 207, 150, 20), EditScreenSpec.commandDone(400, 300))
    }

    @Test
    fun `command suggestion placement and scrolling`() {
        val x = EditScreenSpec.clampSuggestionX(400, 300, 80)
        assertEquals(262, x)
        assertEquals(Rect(262, 71, 81, 84), EditScreenSpec.suggestionList(x, 80, 10))
        assertEquals(0, EditScreenSpec.suggestionOffset(7, 0, 10))
        assertEquals(1, EditScreenSpec.suggestionOffset(8, 0, 10))
        assertEquals(2, EditScreenSpec.suggestionOffset(2, 3, 10))
        assertEquals(72, EditScreenSpec.usageLineY(0))
        assertEquals(50 + 18, EditScreenSpec.suggestionX(400, 3, "say", ::width))
        assertEquals(50, EditScreenSpec.suggestionX(400, 4, "say", ::width))
    }

    @Test
    fun `command suggestion threshold follows the leading slash`() {
        assertTrue(EditScreenSpec.computesSuggestions("", 0))
        assertTrue(EditScreenSpec.computesSuggestions("say hi", 0))
        assertFalse(EditScreenSpec.computesSuggestions("/say hi", 0))
        assertTrue(EditScreenSpec.computesSuggestions("/say hi", 1))
    }

    @Test
    fun `tab falls through to focus cycling while suggestions are hidden`() {
        assertFalse(EditScreenSpec.suggestionsConsume(false, KeyCodes.KEY_TAB))
        assertTrue(EditScreenSpec.suggestionsConsume(true, KeyCodes.KEY_TAB))
        assertFalse(EditScreenSpec.suggestionsConsume(true, KeyCodes.KEY_ENTER))
    }

    @Test
    fun `jigsaw levels and priorities`() {
        assertEquals(listOf(0, 0, 1, 10, 19, 20), listOf(0.0, 0.049, 0.05, 0.5, 0.999, 1.0).map(EditScreenSpec::jigsawLevels))
        assertEquals(listOf(-5, 0, 12), listOf("-5", "abc", "12").map(EditScreenSpec::parseInt))
        assertTrue(EditScreenSpec.validIdentifier(""))
        assertTrue(EditScreenSpec.validIdentifier("minecraft:empty"))
        assertFalse(EditScreenSpec.validIdentifier("Bad"))
        assertFalse(EditScreenSpec.validIdentifier("a:b:c"))
        assertFalse(EditScreenSpec.validIdentifier("..:a"))
    }

    @Test
    fun `structure name colon filter`() {
        assertTrue(EditScreenSpec.structureNameChar("foo/bar", 3, ':'))
        assertFalse(EditScreenSpec.structureNameChar("foo/bar", 4, ':'))
        assertFalse(EditScreenSpec.structureNameChar("a:b", 3, ':'))
        assertFalse(EditScreenSpec.structureNameChar("ab", 0, 'A'))
    }

    @Test
    fun `structure name slash filter`() {
        assertFalse(EditScreenSpec.structureNameChar("ns:path", 2, '/'))
        assertTrue(EditScreenSpec.structureNameChar("ns:path", 3, '/'))
        assertTrue(EditScreenSpec.structureNameChar("path", 0, '/'))
    }

    @Test
    fun `structure integrity formatting and parsing`() {
        assertEquals("0.5", EditScreenSpec.formatIntegrity(0.5f))
        assertEquals("0.1234", EditScreenSpec.formatIntegrity(0.12344f))
        assertEquals("0.1235", EditScreenSpec.formatIntegrity(0.12346f))
        assertEquals("1.0", EditScreenSpec.formatIntegrity(1.0f))
        assertEquals(1.0f, EditScreenSpec.parseIntegrity("bad"))
        assertEquals(5L, EditScreenSpec.parseSeed("5"))
        assertEquals(0L, EditScreenSpec.parseSeed("x"))
    }

    @Test
    fun `structure offsets are sent as low bytes`() {
        assertEquals(listOf<Byte>(44, -56, -5), listOf("300", "200", "-5").map(EditScreenSpec::wireByte))
        assertEquals(15, EditScreenSpec.structureFlags(true, true, true, true))
        assertEquals(listOf(98, 139, 221, 262), (0..3).map { EditScreenSpec.structureRotationX(400, it) })
    }

    @Test
    fun `test instance rows`() {
        assertEquals(82, EditScreenSpec.testLeft(480))
        assertEquals(56, EditScreenSpec.testRowWidth(5))
        assertEquals(listOf(82, 146, 211, 276, 341), (0 until 5).map { EditScreenSpec.testRowX(480, 5, it) })
        assertEquals(154, EditScreenSpec.testRowWidth(2))
        assertEquals(listOf(82, 244), (0 until 2).map { EditScreenSpec.testRowX(480, 2, it) })
        assertEquals(100, EditScreenSpec.testRowWidth(3))
        assertEquals(listOf(82, 190, 298), (0 until 3).map { EditScreenSpec.testRowX(480, 3, it) })
    }

    @Test
    fun `test instance sizes clamp`() {
        assertEquals(listOf(1, 48, 12, 1), listOf("0", "49", "12", "x").map(EditScreenSpec::parseTestSize))
    }

    @Test
    fun `identifier parsing normalizes default namespace and rejects invalid inputs`() {
        assertEquals(ResourceLocation("minecraft", ""), EditScreenSpec.parseIdentifier(""))
        assertEquals(ResourceLocation("minecraft", "foo"), EditScreenSpec.parseIdentifier("foo"))
        assertEquals(ResourceLocation("minecraft", "foo"), EditScreenSpec.parseIdentifier(":foo"))
        assertEquals(ResourceLocation("ns", "a/b"), EditScreenSpec.parseIdentifier("ns:a/b"))
        assertNull(EditScreenSpec.parseIdentifier("..:a"))
        assertNull(EditScreenSpec.parseIdentifier("Bad"))
        assertNull(EditScreenSpec.parseIdentifier("a:b:c"))
    }

    @Test
    fun `writable book default component, removal, filtering and local update`() {
        val fresh = ItemStack(WritableBookItem())
        assertEquals(emptyList(), BookContent.writable(fresh, false))

        val removed = ItemStack(WritableBookItem(), components = ItemComponents(removed = setOf(WritableBookItem.CONTENT)))
        assertNull(BookContent.writable(removed, false))

        val other = ItemStack(object : Item(minecraft("stick")) {})
        assertNull(BookContent.writable(other, false))

        val filteredStack = ItemStack(
            WritableBookItem(),
            components = ItemComponents(added = mapOf(WritableBookItem.CONTENT to mapOf("pages" to listOf(mapOf("raw" to "bad", "filtered" to "###"), mapOf("raw" to "ok", "filtered" to null))))),
        )
        assertEquals(listOf("bad", "ok"), BookContent.writable(filteredStack, false))
        assertEquals(listOf("###", "ok"), BookContent.writable(filteredStack, true))

        val updated = BookContent.withPages(removed, listOf("hello"))
        assertEquals(listOf("hello"), BookContent.writable(updated, false))
        assertFalse(WritableBookItem.CONTENT in updated.components.removed)
    }

    @Test
    fun `book click events parse 26_4 fields`() {
        val changePage = ClickEvents.build(mapOf("action" to "change_page", "page" to 3), false)
        assertEquals(ChangePageClickEvent(3), changePage)

        val runCmd = ClickEvents.build(mapOf("action" to "run_command", "command" to "/say hi"), false)
        assertEquals(SendMessageClickEvent("/say hi"), runCmd)

        val openUrl = ClickEvents.build(mapOf("action" to "open_url", "url" to "https://example.com"), true)
        assertEquals("https://example.com", (openUrl as OpenURLClickEvent).url.toString())
    }

    @Test
    fun `word boundaries, scrolling and book narration helpers`() {
        assertEquals(0, EditScreenSpec.wordBoundaryLeft("hello world", 5))
        assertEquals(6, EditScreenSpec.wordBoundaryLeft("hello world", 11))
        assertEquals(6, EditScreenSpec.wordBoundaryRight("hello world", 0))
        assertEquals(11, EditScreenSpec.wordBoundaryRight("hello world", 6))
        assertEquals(0, EditScreenSpec.scrollOffset(-2, 20, 14))
        assertEquals(6, EditScreenSpec.scrollOffset(10, 20, 14))
        assertEquals(0, EditScreenSpec.scrollOffset(3, 10, 14))
        assertEquals("Edit Book. Page 1 of 2", EditScreenSpec.bookNarration("Edit Book", "Page 1 of 2"))
        assertEquals("Book\nPage 1 of 2\nHello", EditScreenSpec.bookViewNarration("Book", "Page 1 of 2", "Hello"))
    }
}
