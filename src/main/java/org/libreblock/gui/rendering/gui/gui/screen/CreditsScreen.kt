/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.IntegratedAssets
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

/** LibreBlock credits screen: header "LibreBlock", bundled Credits.md and the GPL-3.0 notice; the Attribution page of Credits & Attribution. */
class CreditsScreen(guiRenderer: GUIRenderer) : SpecScreen(guiRenderer) {
    data class Entry(val text: String, val heading: Boolean = false)
    private data class Line(val text: ChatComponent, val color: Int, val y: Int)

    val headerText = HEADER_TEXT
    val entries: List<Entry> = loadCredits(context.environmentOrNull?.assets ?: IntegratedAssets.DEFAULT)
    private val headerElement = TextElement(guiRenderer, headerText, background = null, properties = HEADER_PROPERTIES, parent = this)
    private val done = button(tr("gui.done"), 200) { guiRenderer.gui.pop() }
    private var lines: List<Line> = emptyList()
    private var contentHeight = 0
    private var scroll = 0

    override fun layout(width: Int, height: Int) {
        val header = HEADER_HEIGHT
        val footer = ScreenSpec.HeaderFooter(width, height, header = header)
        move(done, footer.centerX(200), footer.footerButtonY)

        val maxLineWidth = minOf(width - 40, MAX_TEXT_WIDTH).coerceAtLeast(100)
        val built = ArrayList<Line>()
        var y = PADDING_TOP
        for ((index, entry) in entries.withIndex()) {
            if (entry.heading) {
                if (index > 0) y += SECTION_GAP
                for (wrapped in wrap(entry.text, maxLineWidth)) {
                    built += Line(ChatComponent.of(wrapped), HEADING_COLOR, y)
                    y += LINE_HEIGHT
                }
                y += HEADING_GAP
            } else {
                for (wrapped in wrap(entry.text, maxLineWidth)) {
                    built += Line(ChatComponent.of(wrapped), BODY_COLOR, y)
                    y += LINE_HEIGHT
                }
                y += ITEM_GAP
            }
        }
        lines = built
        contentHeight = y + PADDING_TOP
        clampScroll(height)
    }

    private fun wrap(text: String, maxWidth: Int): List<String> {
        val words = text.split(WHITESPACE).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val result = ArrayList<String>()
        var current = words[0]
        for (i in 1 until words.size) {
            val candidate = "$current ${words[i]}"
            if (HudCanvas.width(guiRenderer, ChatComponent.of(candidate)) <= maxWidth) {
                current = candidate
            } else {
                result += current
                current = words[i]
            }
        }
        result += current
        return result
    }

    private fun clampScroll(height: Int) {
        val visible = (height - HEADER_HEIGHT - ScreenSpec.FOOTER).coerceAtLeast(0)
        scroll = scroll.coerceIn(0, (contentHeight - visible).coerceAtLeast(0))
    }

    override fun drawForeground(canvas: HudCanvas) {
        val top = HEADER_HEIGHT
        val bottom = height - ScreenSpec.FOOTER
        val left = (width - minOf(width - 40, MAX_TEXT_WIDTH).coerceAtLeast(100)) / 2

        canvas.element(headerElement, ((width - headerElement.size.x) / 2.0f).toInt().toFloat(), ((top - headerElement.size.y) / 2.0f).toInt().toFloat())
        canvas.sprite(ScreenSprites[guiRenderer, ScreenSprites.HEADER_SEPARATOR], 0.0f, (top - 2).toFloat(), width.toFloat(), 2.0f)
        canvas.sprite(ScreenSprites[guiRenderer, ScreenSprites.FOOTER_SEPARATOR], 0.0f, bottom.toFloat(), width.toFloat(), 2.0f)

        for (line in lines) {
            val drawY = top + line.y - scroll
            if (drawY < top || drawY + LINE_HEIGHT > bottom) continue
            canvas.text(line.text, left, drawY, line.color)
        }
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        scroll -= (scrollOffset.y * OptionsSpec.WHEEL_STEP * 2).toInt()
        clampScroll(height)
        cacheUpToDate = false
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type != KeyChangeTypes.RELEASE) {
            val step = when (key) {
                KeyCodes.KEY_UP -> -LINE_HEIGHT * 2
                KeyCodes.KEY_DOWN -> LINE_HEIGHT * 2
                KeyCodes.KEY_PAGE_UP -> -(height - HEADER_HEIGHT - ScreenSpec.FOOTER)
                KeyCodes.KEY_PAGE_DOWN -> height - HEADER_HEIGHT - ScreenSpec.FOOTER
                else -> 0
            }
            if (step != 0) {
                scroll += step
                clampScroll(height)
                cacheUpToDate = false
                return true
            }
        }
        return super.onKey(key, type)
    }

    companion object {
        const val HEADER_TEXT = "LibreBlock"
        val CREDITS_ASSET = libreblock("texts/credits.md")
        private const val HEADER_HEIGHT = 40
        private const val MAX_TEXT_WIDTH = 340
        private const val LINE_HEIGHT = 11
        private const val PADDING_TOP = 8
        private const val SECTION_GAP = 10
        private const val HEADING_GAP = 4
        private const val ITEM_GAP = 4
        private const val HEADING_COLOR = 0xFFFFFF55.toInt()
        private const val BODY_COLOR = 0xFFFFFFFF.toInt()
        private val HEADER_PROPERTIES = TextRenderProperties(charSpacing = CharSpacing.VERTICAL, scale = 3.0f, shadow = true)
        private val LINK = Regex("""\[([^]]+)]\([^)]+\)""")
        private val WHITESPACE = Regex("""\s+""")

        /** The licence notice itself is the English original in every language. */
        fun notice(): List<Entry> = listOf(
            Entry(IntegratedLanguage.ownText("credits.license").message, heading = true),
            Entry("LibreBlock is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version."),
            Entry("This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details."),
            Entry("You should have received a copy of the GNU General Public License along with this program. If not, see https://www.gnu.org/licenses/."),
            Entry(IntegratedLanguage.ownText("credits.license.texts").message),
        )

        fun cleanMarkdown(text: String): String = LINK.replace(text, "$1").replace("`", "").trim()

        fun parseCredits(markdown: String): List<Entry> {
            val entries = ArrayList<Entry>()
            val current = StringBuilder()

            fun flush() {
                val text = cleanMarkdown(current.toString())
                current.setLength(0)
                if (text.isNotEmpty()) entries += Entry(text)
            }

            for (raw in markdown.lineSequence()) {
                val trimmed = raw.trim()
                when {
                    trimmed.isEmpty() -> flush()
                    trimmed.startsWith("#") -> {
                        flush()
                        val heading = cleanMarkdown(trimmed.trimStart('#'))
                        if (heading.isNotEmpty()) entries += Entry(heading, heading = true)
                    }
                    trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                        flush()
                        current.append("• ").append(trimmed.substring(2).trim())
                    }
                    else -> {
                        if (current.isNotEmpty()) current.append(' ')
                        current.append(trimmed)
                    }
                }
            }
            flush()
            return entries + notice()
        }

        fun loadCredits(assets: AssetsManager): List<Entry> {
            val stream = assets.getOrNull(CREDITS_ASSET) ?: IntegratedAssets.DEFAULT.getOrNull(CREDITS_ASSET)
            val markdown = stream?.bufferedReader()?.use { it.readText() } ?: ""
            return parseCredits(markdown)
        }

        fun open(guiRenderer: GUIRenderer) {
            guiRenderer.gui.push(CreditsScreen(guiRenderer))
        }
    }
}
