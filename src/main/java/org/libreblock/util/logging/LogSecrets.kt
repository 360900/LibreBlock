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

package org.libreblock.util.logging

import de.bixilon.kutil.uuid.UUIDUtil.trim
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet

/** What no log line shows, whoever logs it: sign-in codes, tokens and the ids of online accounts, which also come in error texts and packets. */
object LogSecrets {
    const val HIDDEN = "<hidden>"

    /** A shorter text could be an ordinary word. */
    private const val MIN_LENGTH = 8

    /** One with one or two letters is part of too many names and places. */
    internal const val MIN_WORD_LENGTH = 3

    /** What launchers give an account without a token, among others: hidden everywhere, it would take the counts and the errors out of a report. */
    private val PLACEHOLDERS = setOf("0", "-", "null", "none", "true", "false", "undefined", "unknown", "hidden", "token")
    private val secrets = CopyOnWriteArraySet<String>()
    private val words = ConcurrentHashMap<String, Regex>()

    fun add(vararg secrets: String) {
        for (secret in secrets) if (secret.length >= MIN_LENGTH && secret.lowercase() !in PLACEHOLDERS) this.secrets += secret
    }

    /** Also hides a short [secret], where it stands alone: a password somebody chose can be short, a token never is. */
    fun addChosen(secret: String) {
        if (secret.length >= MIN_LENGTH) return add(secret)
        if (secret.isBlank() || secret.lowercase() in PLACEHOLDERS) return
        words.computeIfAbsent(secret) {
            val word = Regex.escape(it)
            if (it.length < MIN_WORD_LENGTH) Regex("""(?<![^\s"'=])$word(?![^\s"',;:.!?)@])""") else Regex("""(?<![\p{L}\p{N}_])$word(?![\p{L}\p{N}_])""")
        }
    }

    fun add(uuid: UUID) = add(uuid.toString(), uuid.trim())

    /** All are looked for in [text] itself: one that is hidden first must not leave the end of another. */
    fun hide(text: String): String {
        val found = ArrayList<IntRange>()
        for (secret in secrets) {
            var start = text.indexOf(secret, ignoreCase = true)
            while (start >= 0) {
                found += start until start + secret.length
                start = text.indexOf(secret, start + 1, ignoreCase = true)
            }
        }
        for (word in words.values) word.findAll(text).mapTo(found) { it.range }
        if (found.isEmpty()) return text
        found.sortBy { it.first }
        val hidden = StringBuilder()
        var end = 0
        for (range in found) {
            if (range.first >= end) hidden.append(text, end, range.first).append(HIDDEN)
            end = maxOf(end, range.last + 1)
        }
        return hidden.append(text, end, text.length).toString()
    }
}
