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
 */
object TextVisit {
    const val MAX_PIECES = 65536
    const val MAX_PLAIN_LENGTH = 1048576

    fun styled(text: ChatComponent, limit: Int = MAX_PIECES, action: (TextComponent) -> Boolean) {
        var remaining = limit
        fun visit(component: ChatComponent): Boolean = when {
            remaining <= 0 -> false
            component is EmptyComponent -> true
            component is BaseComponent -> component.parts.all(::visit)
            component is TextComponent -> {
                remaining--
                action(component)
            }
            else -> true
        }
        visit(text)
    }

    fun plain(text: ChatComponent, limit: Int = MAX_PIECES, action: (String) -> Boolean) {
        var remaining = limit
        fun visit(component: ChatComponent): Boolean = when {
            remaining <= 0 -> false
            component is EmptyComponent -> true
            component is BaseComponent -> component.parts.all(::visit)
            component is ObjectComponent -> component.fallbackComponent?.let(::visit) ?: run {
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
        visit(text)
    }

    fun styledPieces(text: ChatComponent, limit: Int = MAX_PIECES) = ArrayList<TextComponent>().also { pieces ->
        styled(text, limit) {
            pieces += it
            true
        }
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
