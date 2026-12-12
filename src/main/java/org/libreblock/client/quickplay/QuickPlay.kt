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

package org.libreblock.client.quickplay

/** Quick play launch options (spec ui/world-options-remote statements 25, 26 and 29). */
object QuickPlay {
    sealed interface Variant {
        data object Off : Variant
        data class Singleplayer(val world: String) : Variant
        data class Multiplayer(val address: String) : Variant
        data class Realms(val realm: String) : Variant
    }

    /** The variant of this process's launch options. */
    @Volatile
    var requested: Variant = Variant.Off

    class QuickPlayException(message: String) : IllegalArgumentException(message)

    /** The variant from every value given per option; [singleplayer] holds an empty string for a use without a value. */
    fun variant(path: List<String>, singleplayer: List<String>, multiplayer: List<String>, realms: List<String>): Variant {
        for ((name, values) in listOf("quickPlayPath" to path, "quickPlayMultiplayer" to multiplayer, "quickPlayRealms" to realms, "quickPlaySingleplayer" to singleplayer.filter { it.isNotEmpty() })) {
            if (values.size > 1) throw QuickPlayException("--$name was given more than once")
        }
        if (listOf(singleplayer, multiplayer, realms).count { it.isNotEmpty() } > 1) throw QuickPlayException("Only one quick play option can be used")
        singleplayer.firstOrNull()?.let { return Variant.Singleplayer(unescape(it)) }
        multiplayer.firstOrNull()?.let { return unescape(it).let { address -> if (blank(address)) Variant.Off else Variant.Multiplayer(address) } }
        realms.firstOrNull()?.let { return unescape(it).let { realm -> if (blank(realm)) Variant.Off else Variant.Realms(realm) } }
        return Variant.Off
    }

    /** Empty, or every UTF-16 unit a Java whitespace or Unicode space separator. */
    fun blank(text: String) = text.all { Character.isWhitespace(it) || Character.getType(it) == Character.SPACE_SEPARATOR.toInt() }

    /** Java string escapes: backslash sequences, octal escapes and Unicode escapes with one or more `u`. */
    fun unescape(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val char = text[i]
            if (char != '\\' || i + 1 >= text.length) {
                out.append(char)
                i++
                continue
            }
            val next = text[i + 1]
            when (next) {
                'b' -> out.append('\b')
                't' -> out.append('\t')
                'n' -> out.append('\n')
                'f' -> out.append('\u000C')
                'r' -> out.append('\r')
                '"', '\'', '\\' -> out.append(next)
                'u' -> {
                    var start = i + 1
                    while (start < text.length && text[start] == 'u') start++
                    val hex = text.substring(start, minOf(start + 4, text.length))
                    if (hex.length < 4 || hex.any { Character.digit(it, 16) < 0 }) throw IllegalArgumentException("Unable to parse unicode value: $hex")
                    out.append(hex.toInt(16).toChar())
                    i = start + 4
                    continue
                }

                in '0'..'7' -> {
                    var end = i + 2
                    val limit = if (next <= '3') 3 else 2
                    while (end < text.length && end < i + 1 + limit && text[end] in '0'..'7') end++
                    out.append(text.substring(i + 1, end).toInt(8).toChar())
                    i = end
                    continue
                }

                else -> out.append(char).append(next)
            }
            i += 2
        }
        return out.toString()
    }

    /** Statement 29 step 1: the most recently played world folder, ties by folder name. */
    fun mostRecent(worlds: List<Pair<String, Long>>): String? = worlds.sortedWith(compareByDescending<Pair<String, Long>> { it.second }.thenBy { it.first }).firstOrNull()?.first
}
