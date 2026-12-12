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
package org.libreblock.data.dialog

/** A string with `$(name)` placeholders (spec ui/dialogs, Template substitution). */
class DialogTemplate private constructor(
    val source: String,
    private val segments: List<String>,
    private val variables: List<String>,
) {

    fun instantiate(values: Map<String, String>): String {
        val builder = StringBuilder()
        for ((index, variable) in variables.withIndex()) {
            builder.append(segments[index])
            builder.append(values[variable] ?: "")
            check(builder.length <= MAX_LENGTH) { "Template output is longer than $MAX_LENGTH" }
        }
        builder.append(segments.last())
        check(builder.length <= MAX_LENGTH) { "Template output is longer than $MAX_LENGTH" }
        return builder.toString()
    }

    override fun equals(other: Any?) = other is DialogTemplate && other.source == source
    override fun hashCode() = source.hashCode()
    override fun toString() = source

    companion object {
        const val MAX_LENGTH = 2_000_000

        fun isValidVariable(name: String) = name.all { Character.isLetterOrDigit(it) || it == '_' }

        fun parse(source: String): DialogTemplate {
            val segments = ArrayList<String>()
            val variables = ArrayList<String>()
            var start = 0
            var index = 0
            while (true) {
                val open = source.indexOf("$(", index)
                if (open < 0) break
                val close = source.indexOf(')', open + 2)
                require(close >= 0) { "Unterminated template variable" }
                val name = source.substring(open + 2, close)
                require(isValidVariable(name)) { "Invalid template variable: $name" }
                segments += source.substring(start, open)
                variables += name
                start = close + 1
                index = start
            }
            require(variables.isNotEmpty()) { "Template has no variable" }
            segments += source.substring(start)
            return DialogTemplate(source, segments, variables)
        }
    }
}
