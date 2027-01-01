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
 * This software is not affiliated with Mojang AB.
 */

package org.libreblock.data.language

/**
 * Finds the text keys that Kotlin code really asks for: those in the key argument of a function that looks texts up, directly, through a constant
 * of any file or through a variable of the same file. Any other quoted string, also one that is only put into a text, is no use of a key.
 */
class TextLookups(sources: Iterable<String>) {
    /** A quoted string, with the variable or constant it is the value of; [key]: a lookup gets it as its key, [top]: it stands in no class. */
    private class Literal(val text: String, val key: Boolean, val variable: String?, val constant: Boolean, val top: Boolean)

    /** A name as the key of a lookup, of the class [owner] if that is named. */
    private class Use(val owner: String?, val name: String)

    /** An open bracket: what was called with it and the argument the scanner is in. */
    private class Call(val name: String, var start: Int) {
        var argument = 0
        var skipped = 0
        var label: String? = null

        val key get() = (label == null || label in LABELS) && argument - skipped in LOOKUPS.getValue(name)
    }

    private val files = sources.map { Scanner(it).apply { code(null) } }

    /** The keys without `libreblock:`; groups of texts like `NAME.title` are not among them. */
    val asked: Set<String> = buildSet {
        for (file in files) {
            val texts = file.literals.filter { it.key }.map { it.text } + file.uses.flatMap { values(file, it.owner, it.name) }
            for (text in texts) for (key in filled(file, text)) if (KEY.matches(key)) this += key.removePrefix("libreblock:")
        }
    }

    private fun Scanner.named(name: String, constant: Boolean = false) = literals.filter { it.variable == name && (it.constant || !constant) }.map { it.text }
    private fun of(owner: String, name: String) = files.filter { owner in it.classes }.flatMap { it.named(name, constant = true) }

    /** The strings that [name] can stand for in [file]. */
    private fun values(file: Scanner, owner: String?, name: String): List<String> {
        if (owner != null && owner !in file.classes) return of(owner, name)
        return file.named(name).ifEmpty {
            file.imports[name]?.let { of(it, name) } ?: files.filter { it.folder == file.folder }.flatMap { it.literals }.filter { it.top && it.constant && it.variable == name }.map { it.text }
        }
    }

    /** [text] with its constants filled in, nothing when a part of it is only known at run time. */
    private fun filled(file: Scanner, text: String, depth: Int = 0): List<String> {
        val part = PART.find(text) ?: return listOf(text)
        if (depth > 3) return emptyList()
        return file.named(part.groupValues[1], constant = true).flatMap { filled(file, text.replaceRange(part.range, it), depth + 1) }
    }

    private class Scanner(private val source: String) {
        val literals = ArrayList<Literal>()
        val uses = ArrayList<Use>()
        val classes = HashSet<String>()

        val folder = PACKAGE.find(source)?.value

        /** Names taken from a class, with that class. */
        val imports = IMPORT.findAll(source).associate { it.groupValues[2] to it.groupValues[1] }
        private val calls = ArrayList<Call>()
        private var index = 0

        /** Whether the innermost call that is known looks a text up and is at its key. Conditions, indices and other calls in between are no keys. */
        private val inKey get() = calls.lastOrNull { it.name.isNotEmpty() && it.name !in WRAPPERS }?.let { it.name in LOOKUPS && it.key } == true

        private fun at(text: String) = source.startsWith(text, index)

        private fun skipTo(end: String) {
            index = source.indexOf(end, index).let { if (it < 0) source.length else it + end.length }
        }

        private fun nextLabel() = LABEL.matchAt(source, index + 1)?.groupValues?.get(1)

        /** Reads code up to the end or, in a string template, up to its closing bracket. */
        fun code(end: Char?) {
            val depth = calls.size
            var word = ""
            var variable: String? = null
            var constant = false
            while (index < source.length) {
                val char = source[index]
                when {
                    at("//") -> index = source.indexOf('\n', index).let { if (it < 0) source.length else it }
                    at("/*") -> skipTo("*/")
                    char == '"' -> {
                        val text = string()
                        val key = at(".i18n()") || inKey && BRANCH.matchAt(source, index) == null
                        if (text != null) literals += Literal(text, key, variable, constant, calls.isEmpty())
                        word = ""
                    }

                    char == '\'' -> index = source.indexOf('\'', index + if (source.getOrNull(index + 1) == '\\') 3 else 2) + 1
                    char.isLetter() || char == '_' -> {
                        val start = index
                        while (index < source.length && (source[index].isLetterOrDigit() || source[index] == '_')) index++
                        val previous = word
                        word = source.substring(start, index)
                        if (previous == "val" || previous == "var") variable = word
                        if (previous == "const") constant = true
                        if (previous == "class" || previous == "object" || previous == "interface") classes += word
                        if (at(".i18n()") || inKey && !at("(") && !at(".")) name(start, word)
                    }

                    else -> {
                        when (char) {
                            '(', '[', '{' -> calls += Call(if (char == '[') "[" else if (char == '(' && (word in CONDITIONS || source[maxOf(index - 1, 0)].isLetterOrDigit())) word else "", index + 1).apply { if (char == '(') label = nextLabel() }
                            ')', ']', '}' -> if (calls.size > depth) calls.removeLast() else if (char == end) return
                            ',' -> if (calls.size > depth) calls.last().apply {
                                if (argument == skipped && CARRIER.matches(source.substring(start, index).trim())) skipped++
                                argument++
                                start = index + 1
                                label = nextLabel()
                            }

                            '\n' -> {
                                variable = null
                                constant = false
                            }
                        }
                        if (!char.isWhitespace()) word = ""
                        index++
                    }
                }
            }
        }

        private fun name(start: Int, name: String) {
            if (source.getOrNull(start - 1) != '.') uses += Use(null, name)
            else OWNER.find(source.substring(maxOf(0, start - 60), start))?.let { uses += Use(it.groupValues[1], name) }
        }

        /** Reads a string and returns it, null when code puts it together. */
        private fun string(): String? {
            val quote = if (at("\"\"\"")) "\"\"\"" else "\""
            index += quote.length
            val start = index
            var plain = true
            while (index < source.length && !at(quote)) {
                when {
                    quote.length == 1 && source[index] == '\\' -> index += 2
                    at("\${") -> {
                        plain = false
                        index += 2
                        calls += Call("$", index)
                        code('}')
                        calls.removeLast()
                        index++
                    }

                    else -> index++
                }
            }
            val text = source.substring(start, minOf(index, source.length))
            index += quote.length
            return text.takeIf { plain }
        }
    }

    companion object {
        private val KEY = Regex("(?:libreblock:)?[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+")
        private val PART = Regex("\\$([A-Za-z_][A-Za-z0-9_]*)")
        private val PACKAGE = Regex("(?m)^package .+$")
        private val IMPORT = Regex("(?m)^import [\\w.]*?(\\w+)\\.(?:Companion\\.)?(\\w+)$")
        private val OWNER = Regex("(\\w+)\\.$")
        private val LABEL = Regex("\\s*(\\w+)\\s*=(?!=)")
        private val BRANCH = Regex("\\s*->")

        /** What a lookup can get in front of its key. */
        private val CARRIER = Regex("(?:\\w+\\.)*(?:context|guiRenderer|gui|session|translator|language)|SingleplayerState\\.\\w+")

        /** The names of a key argument. */
        private val LABELS = setOf("key", "path", "titleKey")

        private val CONDITIONS = setOf("if", "when", "while")

        /** What makes a name of a key and stands in the key argument itself. */
        private val WRAPPERS = setOf("minecraft")

        /** What takes the key of a text, and at which place; a [CARRIER] does not count. */
        val LOOKUPS = listOf(
            "tr", "trButton", "trOrNull", "translate", "translated", "forceTranslate", "template", "current", "text", "own", "ownText", "gameText", "OwnText", "PackText",
            "libreblock", "report", "state", "label", "tabLabel", "enabled", "toggleKey", "OptionsListScreen",
        ).associateWith { setOf(0) } + ("toast" to setOf(0, 1))
    }
}
