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

import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.ChatComponent

/** One of LibreBlock's own texts: the player reads [text], logs and reports take [english]. An argument can be another one. */
data class OwnText private constructor(private val arguments: List<Any?>, private val key: String?) {
    constructor(key: String, vararg arguments: Any?) : this(arguments.toList(), key)

    val english: String get() = when (key) {
        null -> arguments.single().toString()
        else -> IntegratedLanguage.englishOwn.formatPlain(libreblock(key), *Array(arguments.size) { index -> arguments[index].let { if (it is OwnText) it.english else it } })
    }

    fun text(): ChatComponent = when (key) {
        null -> ChatComponent.of(arguments.single())
        else -> IntegratedLanguage.ownText(key, *Array(arguments.size) { index -> arguments[index].let { if (it is OwnText) it.text() else it } })
    }

    override fun toString() = english

    companion object {
        /** A text of someone else, the same in every language. */
        fun plain(text: String) = OwnText(listOf(text), null)

        /** What [error] says, null when it says nothing. */
        fun of(error: Throwable): OwnText? = (error as? OwnTextError)?.text ?: error.message?.let(::plain)
    }
}

/** An error whose message the player reads. */
interface OwnTextError {
    val text: OwnText
}
