/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.data.text

/**
 * Bounded component visits: every emitted piece (including the empty arguments) counts until the limit.
 * A [TextComponent.continuation] piece is free only right after an emitted sibling; anywhere else it counts like any piece.
 */
object TextVisit {
    const val MAX_PIECES = 65536
    const val MAX_PLAIN_LENGTH = 1048576

    private inline fun BaseComponent.visitParts(visit: (ChatComponent, Boolean) -> Boolean): Boolean {
        var chained = false
        for (part in parts) {
            if (!visit(part, chained)) return false
            chained = part is TextComponent
        }
        return true
    }

    fun styled(text: ChatComponent, limit: Int = MAX_PIECES, action: (TextComponent) -> Boolean) {
        var remaining = limit
        fun visit(component: ChatComponent, chained: Boolean): Boolean = when {
            chained && component is TextComponent && component.continuation -> action(component)
            remaining <= 0 -> false
            component is EmptyComponent -> true
            component is BaseComponent -> component.visitParts(::visit)
            component is TextComponent -> {
                remaining--
                action(component)
            }
            else -> true
        }
        visit(text, false)
    }

    fun plain(text: ChatComponent, limit: Int = MAX_PIECES, action: (String) -> Boolean) {
        var remaining = limit
        fun visit(component: ChatComponent, chained: Boolean): Boolean = when {
            chained && component is TextComponent && component.continuation -> action(component.raw ?: component.message)
            remaining <= 0 -> false
            component is EmptyComponent -> true
            component is BaseComponent -> component.visitParts(::visit)
            component is ObjectComponent -> component.fallbackComponent?.let { visit(it, false) } ?: run {
                remaining--
                action(component.fallbackText)
            }
            component is TextComponent -> {
                remaining--
                action(component.raw ?: component.message)
            }
            else -> {
                remaining--
                action(component.plain)
            }
        }
        visit(text, false)
    }

    fun styledPieces(text: ChatComponent, limit: Int = MAX_PIECES) = ArrayList<TextComponent>().also { pieces ->
        styled(text, limit) {
            pieces += it
            true
        }
    }

    /** The text as it reads now, which no later language change reaches */
    fun ChatComponent.fixed(): ChatComponent {
        val pieces = styledPieces(this)
        return if (pieces.isEmpty()) ChatComponent.EMPTY else BaseComponent(pieces.toMutableList<ChatComponent>())
    }

    /** [lines] joined by line feeds, each line within its own budget: every piece after the first line shares the slot of the piece before it */
    fun lines(lines: List<ChatComponent>): List<ChatComponent> {
        val parts = ArrayList<ChatComponent>()
        for ((index, line) in lines.withIndex()) {
            if (index > 0) parts += TextComponent("\n").apply { continuation = true }
            for (piece in styledPieces(line)) parts += if (index == 0 || piece is ObjectComponent) piece else piece.copy(message = piece.message).apply { continuation = true }
        }
        return parts
    }

    private fun extract(text: ChatComponent, asStyled: Boolean): String {
        val builder = StringBuilder()
        val max = MAX_PLAIN_LENGTH
        val action = { value: String ->
            val remaining = max - builder.length
            if (remaining >= 0) builder.append(value, 0, minOf(value.length, remaining))
            builder.length < max
        }
        if (asStyled) styled(text) { action(it.message) } else plain(text, action = action)
        return builder.toString()
    }

    fun styledText(text: ChatComponent) = extract(text, true)
    fun plainText(text: ChatComponent) = extract(text, false)
}
