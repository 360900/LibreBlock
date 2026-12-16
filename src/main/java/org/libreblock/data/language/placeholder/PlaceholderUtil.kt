/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.language.placeholder

import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.EmptyComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.VisitBudget
import org.libreblock.data.text.formatting.FormattingCodes

object PlaceholderUtil {
    private val PLACEHOLDER = Regex("%(?:([0-9]+)\\$)?([A-Za-z%]|$)")

    /** A component argument, resolved at each placeholder that references it. */
    fun interface Argument {
        fun build(parent: TextComponent?, budget: VisitBudget): ChatComponent
    }

    /** Splits [template] into literal strings and argument indices, or null if the template is invalid. */
    fun decompose(template: String, arguments: Int): List<Any>? {
        val parts: MutableList<Any> = mutableListOf()
        var position = 0
        var next = 0
        for (match in PLACEHOLDER.findAll(template)) {
            val start = match.range.first
            if (start > position) {
                val literal = template.substring(position, start)
                if ('%' in literal) return null
                parts += literal
            }
            val digits = match.groups[1]?.value
            when (match.groupValues[2]) {
                "%" -> if (digits == null) parts += "%" else return null
                "s" -> {
                    val index = if (digits == null) next++ else (digits.toIntOrNull() ?: return null) - 1
                    if (index !in 0 until arguments) return null
                    parts += index
                }

                else -> return null
            }
            position = match.range.last + 1
        }
        if (position < template.length) {
            val literal = template.substring(position)
            if ('%' in literal) return null
            parts += literal
        }
        return parts
    }

    fun format(placeholder: String, parent: TextComponent? = null, restricted: Boolean = false, vararg data: Any?): ChatComponent {
        return format(placeholder, parent, restricted, VisitBudget(), *data)
    }

    fun format(template: String, parent: TextComponent?, restricted: Boolean, budget: VisitBudget, vararg data: Any?): ChatComponent {
        val parts = decompose(template, data.size) ?: return literal(template, parent, budget)
        val component = BaseComponent()
        for (part in parts) {
            component += when (part) {
                is String -> ChatComponent.plain(part, parent, restricted, budget)
                else -> argument(data[part as Int], parent, restricted, budget)
            }
        }
        return component.trim() ?: EmptyComponent
    }

    private fun literal(template: String, parent: TextComponent?, budget: VisitBudget): ChatComponent {
        if (template.isEmpty() || !budget.take()) return EmptyComponent
        val text = TextComponent(
            "",
            parent?.color,
            parent?.formatting?.copy() ?: FormattingCodes.set(),
            parent?.font,
            parent?.clickEvent,
            parent?.hoverEvent,
            parent?.shadowColor,
            parent?.insertion,
        )
        text.message = template
        text.raw = template
        text.rawParent = parent
        return text
    }

    private fun argument(argument: Any?, parent: TextComponent?, restricted: Boolean, budget: VisitBudget): ChatComponent = when (argument) {
        is Argument -> argument.build(parent, budget)
        null, is String, is Number, is Boolean, is Char -> {
            val text = argument.toString()
            if (text.isEmpty()) {
                budget.take(); EmptyComponent
            } else {
                ChatComponent.plain(text, parent, restricted, budget)
            }
        }

        else -> if (budget.take()) ChatComponent.of(argument, parent = parent, restricted = restricted) else EmptyComponent
    }
}
