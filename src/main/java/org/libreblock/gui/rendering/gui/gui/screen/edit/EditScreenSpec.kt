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

import org.libreblock.config.key.KeyCodes
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.floor

/** Pure layout and input rules of the book, sign and technical block editor screens (spec ui/book-sign-edit). */
object EditScreenSpec {
    data class Rect(val x: Int, val y: Int, val width: Int, val height: Int)

    const val BACKGROUND_TOP = 0xC0101010.toInt()
    const val BACKGROUND_BOTTOM = 0xD0101010.toInt()
    const val LABEL_COLOR = 0xFFA0A0A0.toInt()
    const val TITLE_COLOR = 0xFFFFFFFF.toInt()
    const val BOOK_TEXT_COLOR = 0xFF000000.toInt()
    const val AUTHOR_COLOR = 0xFF555555.toInt()
    const val INVALID_COLOR = 0xFFFF5555.toInt()

    fun gameMasterAllowed(instantBuild: Boolean, permissionLevel: Int) = instantBuild && permissionLevel >= 2

    // books

    const val BOOK_SIZE = 192
    const val BOOK_TOP = 2
    const val PAGE_WIDTH = 114
    const val LINE_HEIGHT = 9
    const val MAX_LINES = 14
    const val MAX_PAGES = 100
    const val PAGE_LENGTH = 1024
    const val TITLE_LENGTH = 15
    const val OFFHAND_SLOT = 40
    const val INDICATOR_Y = 18
    const val PAGE_TEXT_Y = 32
    const val BUTTON_Y = 196

    fun bookLeft(width: Int) = (width - BOOK_SIZE) / 2
    fun pageBack(width: Int) = Rect(bookLeft(width) + 43, 159, 23, 13)
    fun pageForward(width: Int) = Rect(bookLeft(width) + 116, 159, 23, 13)
    fun indicatorRight(width: Int) = bookLeft(width) + 148
    fun pageTextX(width: Int) = bookLeft(width) + 36
    fun pageEditBox(width: Int) = Rect((width - PAGE_WIDTH) / 2 - 8, 28, 122, 134)
    fun leftButton(width: Int) = Rect(width / 2 - 100, BUTTON_Y, 98, 20)
    fun rightButton(width: Int) = Rect(width / 2 + 2, BUTTON_Y, 98, 20)
    fun wideButton(width: Int) = Rect((width - 200) / 2, BUTTON_Y, 200, 20)
    fun titleBox(width: Int) = Rect((width - PAGE_WIDTH) / 2 - 3, 50, PAGE_WIDTH, 20)
    fun centeredOnPage(width: Int, textWidth: Int) = pageTextX(width) + (PAGE_WIDTH - textWidth) / 2

    fun editSlot(offhand: Boolean, selected: Int) = if (offhand) OFFHAND_SLOT else selected

    fun allowedChar(char: Char) = char != '§' && char >= ' ' && char != '\u007f'

    fun filterPage(text: String) = text.filter { it == '\n' || allowedChar(it) }

    fun filterLine(text: String) = text.filter { allowedChar(it) }

    fun trimTrailingEmpty(pages: List<String>): List<String> {
        var end = pages.size
        while (end > 0 && pages[end - 1].isEmpty()) end--
        return pages.subList(0, end).toList()
    }

    fun isBlank(text: String) = text.codePoints().allMatch { Character.isWhitespace(it) || Character.getType(it) == Character.SPACE_SEPARATOR.toInt() }

    fun trimTitle(text: String) = text.trim { it <= ' ' }

    /** Wrapped line count used for the page limit, [lines] counting wrapped lines of the text. */
    fun pageLines(text: String, lines: (String) -> Int) = lines(text) + if (text.endsWith('\n')) 1 else 0

    /** The page after typing or pasting [insertion] over [start]..[end], or null when it would exceed [MAX_LINES] lines. */
    fun insertPage(text: String, start: Int, end: Int, insertion: String, lines: (String) -> Int): String? {
        val filtered = filterPage(insertion)
        val capacity = maxOf(PAGE_LENGTH - text.length, 0)
        val inserted = if (filtered.length > capacity) filtered.substring(0, capacity) else filtered
        val result = text.substring(0, start) + inserted + text.substring(end)
        return if (pageLines(result, lines) > MAX_LINES) null else result
    }

    fun loadPage(text: String) = if (text.length > PAGE_LENGTH) text.substring(0, PAGE_LENGTH) else text

    fun bookNarration(title: String, indicator: String) = "$title. $indicator"
    fun bookViewNarration(title: String, indicator: String, pageText: String) = "$title\n$indicator\n$pageText"

    fun wordBoundaryLeft(text: String, cursor: Int): Int {
        var i = cursor.coerceIn(0, text.length)
        while (i > 0 && Character.isWhitespace(text[i - 1])) i--
        while (i > 0 && !Character.isWhitespace(text[i - 1])) i--
        return i
    }

    fun wordBoundaryRight(text: String, cursor: Int): Int {
        var i = cursor.coerceIn(0, text.length)
        while (i < text.length && !Character.isWhitespace(text[i])) i++
        while (i < text.length && Character.isWhitespace(text[i])) i++
        return i
    }

    fun scrollOffset(scroll: Int, totalLines: Int, visibleLines: Int) = clamp(scroll, 0, maxOf(totalLines - visibleLines, 0))

    // signs

    private val FORMATTING = Regex("§[0-9a-fk-or]", RegexOption.IGNORE_CASE)
    const val SIGN_LINE_LENGTH = 384
    const val SIGN_RANGE_BUFFER = 4.0
    const val SIGN_SCALE = 3.9f
    const val HANGING_SIGN_SCALE = 4.5f

    fun signLineHeight(hanging: Boolean) = if (hanging) 9 else 10
    fun signMaxWidth(hanging: Boolean) = if (hanging) 60 else 90
    fun signStackTop(height: Int, hanging: Boolean) = if (hanging) height / 2 - 18 - 22 else height / 2 - 20 - 26
    fun signScale(hanging: Boolean) = if (hanging) HANGING_SIGN_SCALE else SIGN_SCALE
    fun signSprite(hanging: Boolean, wall: Boolean) = if (hanging) Rect(-8, -16, 16, 16) else Rect(-12, -13, 24, if (wall) 12 else 26)
    fun signTexture(hanging: Boolean, wood: String) = if (hanging) "gui/hanging_signs/$wood" else "gui/signs/$wood"
    fun signSide(id: Int) = id == 1
    fun signDone(width: Int, height: Int) = Rect((width - 150) / 2, height - 26, 150, 20)

    fun signTextColor(dye: DyeColors, glowing: Boolean) = BlockEntityRenderLogic.signText(dye, glowing, false).color

    fun filterSignInsert(text: String) = filterLine(text.replace(FORMATTING, ""))

    fun acceptSignLine(old: String, new: String, maxWidth: Int, width: (String) -> Int): Boolean {
        val newWidth = width(new)
        return newWidth <= maxWidth || newWidth <= width(old)
    }

    fun signBoxWidth(textWidth: Int, maxWidth: Int, screenWidth: Int) = clamp(textWidth, maxWidth, screenWidth)

    fun signInRange(eyeX: Double, eyeY: Double, eyeZ: Double, x: Int, y: Int, z: Int, range: Double): Boolean {
        val dx = maxOf(x - eyeX, 0.0, eyeX - (x + 1.0))
        val dy = maxOf(y - eyeY, 0.0, eyeY - (y + 1.0))
        val dz = maxOf(z - eyeZ, 0.0, eyeZ - (z + 1.0))
        val reach = range + SIGN_RANGE_BUFFER
        return dx * dx + dy * dy + dz * dz < reach * reach
    }

    fun nextSignLine(line: Int) = (line + 1) % 4

    // command blocks

    const val COMMAND_LENGTH = 32500
    const val SUGGESTION_ROWS = 7
    const val SUGGESTION_HEIGHT = 12
    const val SUGGESTION_FILL = 0x80000000.toInt()

    fun previousOutputY(minecart: Boolean) = if (minecart) 150 else 135
    fun commandBox(width: Int) = Rect(width / 2 - 150, 50, 300, 20)
    fun previousOutputBox(width: Int, minecart: Boolean) = Rect(width / 2 - 150, previousOutputY(minecart), 276, 20)
    fun trackOutputButton(width: Int, minecart: Boolean) = Rect(width / 2 + 130, previousOutputY(minecart), 20, 20)
    fun commandModeButton(width: Int) = Rect(width / 2 - 154, 165, 100, 20)
    fun conditionalButton(width: Int) = Rect(width / 2 - 50, 165, 100, 20)
    fun automaticButton(width: Int) = Rect(width / 2 + 54, 165, 100, 20)
    fun commandDone(width: Int, height: Int) = Rect(width / 2 - 154, height / 4 + 132, 150, 20)
    fun commandCancel(width: Int, height: Int) = Rect(width / 2 + 4, height / 4 + 132, 150, 20)

    fun commandFlags(trackOutput: Boolean, conditional: Boolean, automatic: Boolean) = (if (trackOutput) 1 else 0) or (if (conditional) 2 else 0) or (if (automatic) 4 else 0)

    /** Whether the suggestion list takes [key] before the screen and its widgets; a hidden list takes nothing, so Tab cycles focus. */
    fun suggestionsConsume(listOpen: Boolean, key: KeyCodes) = listOpen && key in SUGGESTION_KEYS
    private val SUGGESTION_KEYS = setOf(KeyCodes.KEY_UP, KeyCodes.KEY_DOWN, KeyCodes.KEY_TAB, KeyCodes.KEY_ESCAPE)

    fun suggestionStart(input: String) = if (input.startsWith('/')) 1 else 0
    fun computesSuggestions(input: String, cursor: Int) = cursor >= suggestionStart(input)

    fun suggestionX(width: Int, start: Int, input: String, textWidth: (String) -> Int): Int {
        val left = width / 2 - 150
        return if (start > input.length) left else left + textWidth(input.substring(0, start))
    }

    fun clampSuggestionX(width: Int, x: Int, maxWidth: Int) = clamp(x, 0, maxOf(width / 2 - 150 + 292 - maxWidth, 0))
    fun suggestionList(x: Int, maxWidth: Int, size: Int) = Rect(x, 71, maxWidth + 1, minOf(size, SUGGESTION_ROWS) * SUGGESTION_HEIGHT)
    fun usageLineY(index: Int) = 72 + SUGGESTION_HEIGHT * index

    fun suggestionOffset(current: Int, offset: Int, size: Int): Int {
        val max = maxOf(size - SUGGESTION_ROWS, 0)
        return when {
            current < offset -> clamp(current, 0, max)
            current > offset + SUGGESTION_ROWS - 1 -> clamp(current - SUGGESTION_ROWS, 0, max)
            else -> offset
        }
    }

    // jigsaw

    fun jigsawLevels(value: Double) = floor(value.coerceIn(0.0, 1.0) * 20.0).toInt()
    fun parseInt(text: String) = text.toIntOrNull() ?: 0

    fun parseIdentifier(text: String): ResourceLocation? {
        val colon = text.indexOf(':')
        val rawNamespace = if (colon < 0) "minecraft" else text.substring(0, colon)
        val namespace = rawNamespace.ifEmpty { "minecraft" }
        val path = if (colon < 0) text else text.substring(colon + 1)
        if (namespace == "..") return null
        if (!namespace.all { it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '.' || it == '-' }) return null
        if (!path.all { it in 'a'..'z' || it in '0'..'9' || it == '/' || it == '_' || it == '.' || it == '-' }) return null
        return ResourceLocation(namespace, path)
    }

    fun validIdentifier(text: String) = parseIdentifier(text) != null

    fun jigsawField(width: Int, y: Int) = Rect(width / 2 - 153, y, 300, 20)
    fun jigsawSelectionPriority(width: Int) = Rect(width / 2 - 153, 160, 98, 20)
    fun jigsawPlacementPriority(width: Int) = Rect(width / 2 - 50, 160, 98, 20)
    fun jigsawJoint(width: Int) = Rect(width / 2 + 54, 160, 100, 20)
    fun jigsawLevelsSlider(width: Int) = Rect(width / 2 - 154, 185, 100, 20)
    fun jigsawKeep(width: Int) = Rect(width / 2 - 50, 185, 100, 20)
    fun jigsawGenerate(width: Int) = Rect(width / 2 + 54, 185, 100, 20)

    fun technicalDone(width: Int) = Rect(width / 2 - 154, 210, 150, 20)
    fun technicalCancel(width: Int) = Rect(width / 2 + 4, 210, 150, 20)
    fun technicalModeButton(width: Int) = Rect(width / 2 - 154, 185, 50, 20)

    // structure blocks

    fun structureNameChar(text: String, cursor: Int, char: Char): Boolean {
        if (char in 'a'..'z' || char in '0'..'9' || char == '_' || char == '-' || char == '.') return true
        val colon = text.indexOf(':')
        val slash = text.indexOf('/')
        return when (char) {
            ':' -> colon < 0 && (slash < 0 || cursor <= slash)
            '/' -> cursor > colon
            else -> false
        }
    }

    fun formatIntegrity(value: Float): String = DecimalFormat("0.0###", DecimalFormatSymbols.getInstance(Locale.ROOT)).format(value.toDouble())
    fun parseIntegrity(text: String) = runCatching { java.lang.Float.parseFloat(text) }.getOrDefault(1.0f)
    fun parseSeed(text: String) = text.toLongOrNull() ?: 0L
    fun wireByte(text: String) = parseInt(text).toByte()

    fun structureFlags(ignoreEntities: Boolean, showAir: Boolean, showBoundingBox: Boolean, strict: Boolean) =
        (if (ignoreEntities) 1 else 0) or (if (showAir) 2 else 0) or (if (showBoundingBox) 4 else 0) or (if (strict) 8 else 0)

    fun structureColumnX(width: Int, index: Int) = width / 2 - 152 + 80 * index
    fun structureRotationX(width: Int, rotation: Int) = width / 2 + intArrayOf(-102, -61, 21, 62)[rotation]

    // test instance blocks

    const val TEST_WIDTH = 316
    const val TEST_GAP = 8

    fun testLeft(width: Int) = width / 2 - 158
    fun testRowWidth(count: Int) = ((TEST_WIDTH - TEST_GAP * (count - 1)).toFloat() / count).toInt()
    fun testRowX(width: Int, count: Int, index: Int): Int {
        val exact = (TEST_WIDTH - TEST_GAP * (count - 1)).toFloat() / count
        return (testLeft(width) + index * (TEST_GAP + exact)).toInt()
    }

    fun parseTestSize(text: String) = (text.toIntOrNull() ?: 1).coerceIn(1, 48)

    fun clamp(value: Int, min: Int, max: Int) = if (value < min) min else if (value > max) max else value
}

/** Page list, current page and navigation of the writable book editor (statements 7 to 13). */
class BookEditModel(pages: List<String>) {
    val pages: MutableList<String> = pages.toMutableList().apply { if (isEmpty()) add("") }
    var page = 0
        private set

    val backVisible get() = page > 0
    val forwardVisible get() = page < EditScreenSpec.MAX_PAGES - 1

    var current: String
        get() = pages.getOrElse(page) { "" }
        set(value) {
            pages[page] = value
        }

    fun back() {
        if (page > 0) page--
    }

    fun forward() {
        if (page < pages.size - 1) {
            page++
        } else if (pages.size < EditScreenSpec.MAX_PAGES) {
            pages += ""
            page++
        }
    }

    fun donePages() = EditScreenSpec.trimTrailingEmpty(pages)
}

/** Shown page and navigation of the written book reader and the lectern (statements 16 to 19). */
class BookViewModel(pageCount: Int = 0) {
    var pageCount = pageCount
        private set
    var page = 0
        private set

    val indicator get() = Pair(page + 1, maxOf(pageCount, 1))
    val backVisible get() = page > 0
    val forwardVisible get() = page < pageCount - 1

    private fun clamp(page: Int) = EditScreenSpec.clamp(page, 0, maxOf(pageCount - 1, 0))

    fun setContent(pageCount: Int) {
        this.pageCount = pageCount
        page = clamp(page)
    }

    fun back() {
        if (page > 0) page--
    }

    fun forward() {
        if (page < pageCount - 1) page++
    }

    fun show(page: Int) {
        this.page = clamp(page)
    }

    /** Standalone change_page click event to 1-based [target]. */
    fun changePage(target: Int) = show(target - 1)

    companion object {
        /** Lectern button sent for a change_page click event to 1-based [target], or null when it equals data slot 0. */
        fun lecternChangePage(target: Int, dataSlot: Int) = if (target - 1 != dataSlot) 100 + target - 1 else null

        fun command(command: String) = command.removePrefix("/")
    }
}
