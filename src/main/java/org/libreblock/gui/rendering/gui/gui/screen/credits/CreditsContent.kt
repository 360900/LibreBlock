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

package org.libreblock.gui.rendering.gui.gui.screen.credits

import java.util.Random

/** Lines and scrolling of the End poem and credits screen (spec ui/title-loading, statements 27 to 29). */
object CreditsContent {
    const val LINE_HEIGHT = 12
    const val WRAP_WIDTH = 256
    const val OBFUSCATED = "§f§k§a§b"
    const val SEED = 8124371L
    const val WHITE = 0xFFFFFFFF.toInt()
    const val YELLOW = 0xFFFFFF55.toInt()
    const val GRAY = 0xFFAAAAAA.toInt()
    private val PLAYER_NAME = Regex("PLAYERNAME")
    private const val RULE = "============"
    private const val INDENT = "           "

    data class Line(val text: String, val centered: Boolean = false, val color: Int = WHITE) {
        companion object {
            val EMPTY = Line("")
        }
    }

    /** Replaces the leftmost obfuscation token with 3 to 6 obfuscated characters until none is left. */
    fun obfuscate(line: String, random: Random): String {
        var line = line
        while (true) {
            val index = line.indexOf(OBFUSCATED)
            if (index < 0) return line
            line = line.substring(0, index) + "§f§k" + "X".repeat(3 + random.nextInt(4)) + line.substring(index + OBFUSCATED.length)
        }
    }

    private val FORMATTING = Regex("§.?")

    /** One poem file; [wrap] splits text into visual lines of at most [WRAP_WIDTH] pixels, [narration] takes the narrated lines. */
    fun poem(text: String, username: String, wrap: (String) -> List<String>, narration: MutableList<String> = ArrayList()): List<Line> {
        val random = Random(SEED)
        val lines = ArrayList<Line>()
        for (input in text.reader().readLines()) {
            val line = obfuscate(input.replace(PLAYER_NAME, username), random)
            for (visual in wrap(line)) lines += Line(visual)
            narration += line.replace(FORMATTING, "")
            lines += Line.EMPTY
            narration += ""
        }
        repeat(8) { lines += Line.EMPTY }
        return lines
    }

    /** The lines of a credits JSON array of sections; [narration] takes the narrated ones. */
    fun credits(sections: List<Map<String, Any?>>, narration: MutableList<String> = ArrayList(), translate: (String) -> String = { it }): List<Line> {
        val lines = ArrayList<Line>()
        fun narrated(label: String, centered: Boolean = false, color: Int = WHITE, indent: String = "") {
            val text = translate(label)
            lines += Line(indent + text, centered, color)
            narration += text
        }
        for (section in sections) {
            lines += Line(RULE, centered = true)
            narrated(section["section"] as String, centered = true, color = YELLOW)
            lines += Line(RULE, centered = true)
            lines += Line.EMPTY; lines += Line.EMPTY
            for (discipline in section.list("disciplines")) {
                val name = discipline["discipline"] as String
                if (name.isNotEmpty()) {
                    narrated(name, centered = true, color = YELLOW)
                    lines += Line.EMPTY; lines += Line.EMPTY
                }
                for (title in discipline.list("titles")) {
                    narrated(title["title"] as String, color = GRAY)
                    for (person in title["names"] as List<*>) narrated(person as String, indent = INDENT)
                    lines += Line.EMPTY; lines += Line.EMPTY
                }
            }
        }
        return lines
    }

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.list(key: String) = this[key] as List<Map<String, Any?>>

    /** Greedy word wrap that carries formatting codes over to the following lines; empty text gives no lines. */
    fun wrap(text: String, width: Int, measure: (String) -> Int): List<String> {
        if (text.isEmpty()) return emptyList()
        val lines = ArrayList<String>()
        var current = ""
        var prefix = ""
        for (word in text.split(' ')) {
            val candidate = if (current.isEmpty() || current == prefix) current + word else "$current $word"
            if (measure(candidate) <= width || current.isEmpty() || current == prefix) {
                current = candidate
                continue
            }
            lines += current
            prefix = formatting(prefix + current)
            current = prefix + word
        }
        lines += current
        return lines
    }

    /** Formatting codes active at the end of [text]. */
    fun formatting(text: String): String {
        val codes = StringBuilder()
        var index = text.indexOf('§')
        while (index >= 0 && index + 1 < text.length) {
            val code = text[index + 1].lowercaseChar()
            if (code in "0123456789abcdefr") codes.clear()
            if (code != 'r') codes.append('§').append(code)
            index = text.indexOf('§', index + 2)
        }
        return codes.toString()
    }

    fun speed(base: Float, direction: Int, speedup: Boolean, controls: Int) = if (speedup) base * (5.0f + 15.0f * controls) * direction else base * direction

    fun scroll(scroll: Float, deltaTicks: Float, speed: Float) = (scroll + deltaTicks * speed).coerceAtLeast(0.0f)

    fun finished(scroll: Float, lines: Int, height: Int) = scroll > lines * LINE_HEIGHT + 2 * height + 24

    /** Screen y of line [index], null if culled; the last line pins at H / 2 - 6 once scrolled past it (statement 29). */
    fun lineY(index: Int, lines: Int, scroll: Float, height: Int): Float? {
        val y = height + 150 + index * LINE_HEIGHT
        val screen = y - scroll
        if (screen + 20 <= 0 || screen >= height) return null
        if (index != lines - 1) return screen
        val diff = screen - (height / 2 - 6)
        return if (diff < 0) screen - diff else screen
    }
}
