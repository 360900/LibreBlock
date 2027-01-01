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

package org.libreblock.util.crash

import java.text.Normalizer
import java.util.Arrays
import java.util.BitSet

/** The names in a report that are replaced before it is given out: those of [players] and [worlds]. The [addresses] of servers stay as they are. */
data class ReportNames(
    val players: Set<String> = emptySet(),
    val worlds: Set<String> = emptySet(),
    val addresses: Set<String> = emptySet(),
) {
    /**
     * [text] without the names, however a path or an address writes them. A name that says little by itself, see [Names.plain], is only replaced where a
     * name stands, see [Places]. Some lines stay, see [KEPT].
     */
    fun hide(text: String): String {
        val names = HashMap<String, Name>()
        fun add(name: String, replacement: String?) {
            if (name.isBlank()) return
            // macOS takes the letters of files apart
            for (form in setOf(name, Normalizer.normalize(name, Normalizer.Form.NFC), Normalizer.normalize(name, Normalizer.Form.NFD))) {
                val entry = names.getOrPut(Written(form).toString(), ::Name)
                if (replacement == null) entry.address = true else entry.replacement = replacement
            }
        }
        for (address in addresses) add(address, null)
        for (player in players) add(player, PLAYER)
        for (listed in LISTED.findAll(text)) add(listed.groupValues[1], PLAYER)
        for (world in worlds) add(world, WORLD)
        if (names.isEmpty()) return text
        val written = Written(text)
        return hide(text, written, Names(names, written))
    }

    private fun hide(text: String, written: Written, names: Names): String {
        val places = Places(written)
        val kept = KEPT.findAll(text).iterator()
        var line = if (kept.hasNext()) kept.next().range else null
        val hidden = StringBuilder(text.length)
        var copied = 0
        var index = 0
        while (index < written.size) {
            while (line != null && line.last < written.starts[index]) line = if (kept.hasNext()) kept.next().range else null
            if (line != null && written.starts[index] >= line.first) {
                index++
                continue
            }
            val found = names.find(places, index)
            if (found < 0) {
                index++
                continue
            }
            val end = index + names.length
            val replacement = names.replacement(found, places, index, end)
            if (replacement != null) {
                hidden.append(text, copied, written.starts[index]).append(replacement)
                copied = written.starts[end]
            }
            index = end
        }
        return hidden.append(text, copied, text.length).toString()
    }

    /** [text] with the escapes of paths, addresses and strings undone, also those that were escaped again. */
    private class Written(private val text: String) {
        val chars = CharArray(text.length)

        /** Where each of the [chars] begins in the text; the one after the last ends it. */
        val starts = IntArray(text.length + 1)
        var size = 0
            private set

        /** How many backslashes are between two folders of the path of Windows that was read last, 0 for none: there they escape nothing. */
        private var separator = 0

        init {
            var at = 0
            while (at < text.length) at = when (text[at]) {
                '%' -> percent(at)
                '\\' -> backslash(at)
                else -> add(text[at], at, at + 1)
            }
            starts[size] = text.length
        }

        /** Whether the letter at [index] is a plus that was not escaped: addresses write a space so. */
        fun plus(index: Int) = text[starts[index]] == '+'

        /** Whether [word] ends before [end]. */
        fun before(end: Int, word: String, ignoreCase: Boolean = false) = after(end - word.length, word, ignoreCase)

        /** Whether [word] begins at [start]. */
        fun after(start: Int, word: String, ignoreCase: Boolean = false) =
            start >= 0 && start + word.length <= size && word.indices.all { chars[start + it].equals(word[it], ignoreCase) }

        override fun toString() = String(chars, 0, size)

        private fun add(char: Char, at: Int, end: Int): Int {
            if (char in PATH_ENDS) separator = 0
            chars[size] = char
            starts[size++] = at
            return end
        }

        private fun hex(at: Int, digits: Int): Int {
            if (at + digits > text.length) return -1
            var value = 0
            for (index in at until at + digits) {
                val digit = HEX.indexOf(text[index].lowercaseChar())
                if (digit < 0) return -1
                value = value * 16 + digit
            }
            return value
        }

        /** Where the last two digits of `%20`, or `%2520`, begin. */
        private fun digits(at: Int): Int {
            var start = at + 1
            while (text.startsWith("25", start) && hex(start + 2, 2) >= 0) start += 2
            return start
        }

        /** Whether a path of Windows begins before [at]. */
        private fun drive(at: Int) = at >= 2 && text[at - 1] == ':' && text[at - 2].let { it in 'a'..'z' || it in 'A'..'Z' } && !(at > 2 && text[at - 3].isLetterOrDigit())

        private fun letter(index: Int) = index >= 0 && chars[index].isLetterOrDigit()

        /** The bytes of one letter in UTF-8. */
        private fun percent(at: Int): Int {
            var digits = digits(at)
            val first = hex(digits, 2)
            val more = when (first) {
                in 0x00..0x7F -> 0
                in 0xC2..0xDF -> 1
                in 0xE0..0xEF -> 2
                in 0xF0..0xF4 -> 3
                else -> return add('%', at, at + 1)
            }
            var code = if (more == 0) first else first and (0x3F shr more)
            repeat(more) {
                val next = digits + 2
                if (next >= text.length || text[next] != '%') return add('%', at, at + 1)
                digits = digits(next)
                val byte = hex(digits, 2)
                if (byte !in 0x80..0xBF) return add('%', at, at + 1)
                code = (code shl 6) or (byte and 0x3F)
            }
            if (!Character.isValidCodePoint(code)) return add('%', at, at + 1)
            for (char in Character.toChars(code)) add(char, at, at)
            return digits + 2
        }

        /** Many are as one: a letter in digits, before a sign that is escaped, or between the folders of a path. */
        private fun backslash(at: Int): Int {
            var end = at
            while (end < text.length && text[end] == '\\') end++
            if (end == text.length) return add('\\', at, end)
            if (separator == 0 && (drive(at) || !text[end].isWhitespace() && FOLDERS.any { before(size, it) && !letter(size - it.length - 1) })) separator = end - at
            if (separator != 0 && end - at >= separator) return add('\\', at, end - (end - at) % separator)
            val next = text[end]
            if (next == 'u') hex(end + 1, 4).let { if (it >= 0) return add(it.toChar(), at, end + 5) }
            if (next.isLetterOrDigit() || next == '%' || next == '\n' || next == '\r') return add('\\', at, end)
            return add(next, at, end + 1)
        }
    }

    private class Name(var replacement: String? = null, var address: Boolean = false)

    /**
     * Finds the longest of [words] that stands at a place of a text. They are sorted, and only their letters are kept: a tree of thousands of long names
     * would not fit into the memory of a window. For the search no name has more letters than [cut], which depends on all of them; one that is longer
     * counts where its beginning stands, and as far as the text goes on like any of those with that beginning.
     */
    private class Words(words: Collection<String>) {
        private val words = words.toTypedArray().apply { sort() }
        private val cut = cut(words)

        /** Where the letters of each word begin in [letters]. */
        private val begins = IntArray(this.words.size + 1)
        private val letters: CharArray

        /** For each word the longest other one it begins with, or -1. */
        private val shorter = IntArray(this.words.size) { -1 }

        /** Another one further on that way, so that it takes few steps to go down to any length. */
        private val jumps = IntArray(this.words.size) { -1 }

        init {
            for (index in this.words.indices) begins[index + 1] = begins[index] + minOf(this.words[index].length, cut)
            letters = CharArray(begins.last())
            val depths = IntArray(this.words.size)
            fun depth(index: Int) = if (index < 0) 0 else depths[index]
            fun jump(index: Int) = if (index < 0) -1 else jumps[index]
            for (index in this.words.indices) {
                this.words[index].toCharArray(letters, begins[index], 0, size(index))
                var before = index - 1
                while (before >= 0 && !(size(before) < size(index) && same(letters, begins[index], before, 0) == size(before))) before = shorter[before]
                shorter[index] = before
                depths[index] = depth(before) + 1
                val far = jump(before)
                jumps[index] = if (depth(before) - depth(far) == depth(far) - depth(jump(far))) jump(far) else before
            }
        }

        val size get() = words.size
        operator fun get(index: Int) = words[index]
        fun size(index: Int) = begins[index + 1] - begins[index]
        fun isCut(index: Int) = words[index].length > cut
        fun letter(index: Int, at: Int) = letters[begins[index] + at]
        fun shorter(index: Int) = shorter[index]

        /** How many letters the word [index] and the [text] from [start] have in common, if the first [known] are. */
        private fun same(text: CharArray, start: Int, index: Int, known: Int, end: Int = text.size): Int {
            val size = minOf(size(index), end - start)
            val other = Arrays.mismatch(letters, begins[index] + known, begins[index] + size, text, start + known, start + size)
            return if (other < 0) size else known + other
        }

        /** The longest word, as far as it is not cut, that the [text] up to [end] has at [start]; -1 without one. */
        fun find(text: CharArray, start: Int, end: Int): Int {
            var low = -1 // the last one that is not behind the text
            var high = words.size
            var lowSame = 0
            var highSame = 0
            while (high - low > 1) {
                val middle = (low + high) ushr 1
                val same = same(text, start, middle, minOf(lowSame, highSame), end)
                if (same == size(middle) || start + same < end && letter(middle, same) < text[start + same]) {
                    low = middle
                    lowSame = same
                } else {
                    high = middle
                    highSame = same
                }
            }
            while (low >= 0 && size(low) > lowSame) low = if (jumps[low].let { it >= 0 && size(it) > lowSame }) jumps[low] else shorter[low]
            return low
        }

        /** The word with the beginning of the cut one [index] that the [text] follows for the most letters from [start], and how many these are. */
        fun follow(text: CharArray, start: Int, end: Int, index: Int): Pair<Int, Int> {
            fun same(word: String): Int {
                var size = cut
                while (size < word.length && start + size < end && word[size] == text[start + size]) size++
                return size
            }
            // all with that beginning are beside each other, the best one is next to where the text belongs
            var low = index
            var high = index + 1
            var step = 1
            while (low >= 0 && begins(low, index)) { low -= step; step *= 2 }
            low = maxOf(low, -1)
            while (high - low > 1) {
                val middle = (low + high) ushr 1
                val word = words[middle]
                val same = if (begins(middle, index)) same(word) else -1
                if (same < 0 || same == word.length || start + same < end && word[same] < text[start + same]) low = middle else high = middle
            }
            return listOf(low, high).filter { it in 0..index && begins(it, index) }.map { it to same(words[it]) }.maxBy { it.second }
        }

        /** Whether the word [index] is as long as the cut one [other] and begins like it. */
        private fun begins(index: Int, other: Int) = size(index) == size(other) && same(letters, begins[other], index, 0, begins[other + 1]) == size(other)

        private companion object {
            /** The most letters of a name for the search: more than a folder can have. */
            const val LONGEST = 2048

            /** The most letters of all names together for the search. */
            const val ALL = 1 shl 22

            fun cut(words: Collection<String>): Int {
                var cut = LONGEST
                while (cut > 1 && words.sumOf { minOf(it.length, cut).toLong() } > ALL) cut /= 2
                return cut
            }
        }
    }

    /** The [names] in [text]. */
    private class Names(names: Map<String, Name>, private val text: Written) {
        private val words = Words(names.keys)
        private val names = Array(words.size) { names.getValue(words[it]) }
        private val plain = BooleanArray(words.size).also(::mark)

        /** The names of players that are one word with the underscores beside them. */
        private val underscored = BooleanArray(words.size) { index ->
            this.names[index].run { replacement == PLAYER && !address } && words[index].all { it == '_' || it.isLetterOrDigit() }
        }

        /**
         * The next shorter name for one that was refused, by what is refused at that place, see [refused]. What follows a name within a longer one does not
         * depend on the text, so those that end in the middle of a word are left out here.
         */
        private val next = Array(4) { refused ->
            val next = IntArray(words.size)
            for (index in next.indices) {
                val other = words.shorter(index)
                next[index] = if (other < 0) -1 else if (allowed(other, refused) && ends(index, other)) other else next[other]
            }
            next
        }

        /** The text with each space that an address wrote as a plus, and no other ones. */
        private val pluses = if (names.keys.any { ' ' in it } && (0 until text.size).any(text::plus)) CharArray(text.size) {
            if (text.plus(it)) ' ' else if (text.chars[it] == ' ') '\uFFFF' else text.chars[it]
        } else null

        /** How many letters the name has that [find] found last. */
        var length = 0
            private set

        private fun allowed(index: Int, refused: Int) = !(refused and PLAIN != 0 && plain[index] || refused and UNDERSCORED != 0 && underscored[index])

        /** Whether the name [index] can end where [longer] goes on, which begins like it. */
        private fun ends(longer: Int, index: Int): Boolean {
            val size = words.size(index)
            fun letter(at: Int) = words.letter(longer, at).let { it.isLetterOrDigit() && spaced(it) || underscored[index] && it == '_' }
            return !(letter(size - 1) && letter(size))
        }

        /**
         * Names that only count where a name stands, being part of too much else: shorter than three letters, without any letter, or an ordinary word,
         * which is one that the texts of the client or its reports have.
         */
        private fun mark(plain: BooleanArray) {
            val ordinary = HashMap<String, MutableList<Int>>()
            for (index in plain.indices) {
                val name = words[index]
                plain[index] = name.length < MIN_LENGTH && name.all(::spaced) || name.all { it.code < 0x80 && !it.isLetter() }
                if (!plain[index] && names[index].replacement != null && name.length <= ORDINARY) ordinary.getOrPut(name.lowercase()) { ArrayList(1) } += index
            }
            if (ordinary.isEmpty()) return
            val lower = Words(ordinary.keys)
            val texts = Written(texts())
            for (start in 0 until texts.size) {
                if (start > 0 && letter(texts, start, false) && letter(texts, start - 1, false)) continue
                var found = lower.find(texts.chars, start, texts.size)
                while (found >= 0) { // the shorter ones too
                    val word = lower[found]
                    if (whole(texts, start, start + word.length, false)) for (index in ordinary.getValue(word)) plain[index] = true
                    found = lower.shorter(found)
                }
            }
        }

        /** The longest name that stands at [start], none is negative. It has [length] letters. */
        fun find(places: Places, start: Int): Int {
            if (start > 0 && letter(text, start, false) && letter(text, start - 1, false)) return -1
            val found = find(text.chars, places, start)
            if (pluses == null) return found
            val length = length
            val other = find(pluses, places, start)
            if (other >= 0 && (found < 0 || this.length > length)) return other
            this.length = length
            return found
        }

        private fun find(chars: CharArray, places: Places, start: Int): Int {
            var found = words.find(chars, start, text.size)
            if (found < 0) return -1
            val refused = (if (places.names(start)) 0 else PLAIN) or
                (if (start > 0 && letter(text, start, true) && letter(text, start - 1, true)) UNDERSCORED else 0)
            if (!allowed(found, refused)) found = next[refused][found]
            var tries = 0
            while (found >= 0) {
                if (words.isCut(found)) {
                    val (word, size) = words.follow(chars, start, text.size, found)
                    length = size
                    return word
                }
                // rather too much is hidden than searched without an end
                if (stands(found, places, start) || ++tries > MOST) {
                    length = words.size(found)
                    return found
                }
                found = next[refused][found]
            }
            return -1
        }

        private fun stands(index: Int, places: Places, start: Int): Boolean {
            val name = names[index]
            val end = start + words.size(index)
            if (name.address && whole(text, start, end, false) && (name.replacement == null || places.address(start, end))) return true
            if (name.replacement == null) return false
            if (!whole(text, start, end, underscored[index])) return false
            return !plain[index] || places.name(start, end)
        }

        /** What goes in place of the name that was found; null where it is the address of a server. */
        fun replacement(index: Int, places: Places, start: Int, end: Int) = names[index].run { if (address && places.address(start, end)) null else replacement }

        /** Not in the middle of a word, where the script has spaces. */
        private fun whole(text: Written, start: Int, end: Int, underscore: Boolean) =
            !(letter(text, start, underscore) && letter(text, start - 1, underscore)) && !(letter(text, end - 1, underscore) && letter(text, end, underscore))

        private fun letter(text: Written, index: Int, underscore: Boolean) =
            index in 0 until text.size && text.chars[index].let { it.isLetterOrDigit() && spaced(it) || underscore && it == '_' }

        /** Of a script that sets spaces between its words. */
        private fun spaced(char: Char) = char < '\u3000'

        private companion object {
            // why names are refused at a place, as bits
            const val PLAIN = 1
            const val UNDERSCORED = 2

            /** The most letters of an ordinary word. */
            const val ORDINARY = 64

            /** The most names that are looked at for one place. */
            const val MOST = 1024
        }
    }

    /** Where in a text names and addresses stand, as far as the text around them tells. */
    private class Places(private val text: Written) {
        /** The slashes in paths behind a folder of worlds. */
        private val worlds = BitSet(text.size)

        init {
            var inside = false
            for (index in 0 until text.size) when (text.chars[index]) {
                '/', '\\' -> {
                    if (index == 0 || text.chars[index - 1].let { it.isWhitespace() || it in "\"'=([,:;" }) inside = false // another path begins
                    else if (FOLDERS.any { text.before(index, it) && !letter(index - it.length - 1) }) inside = true
                    worlds[index] = inside
                }
                in PATH_ENDS -> inside = false
            }
        }

        private fun letter(index: Int) = index in 0 until text.size && text.chars[index].isLetterOrDigit()
        private fun at(index: Int) = if (index in 0 until text.size) text.chars[index] else '\n'

        /** Whether an address stands there: before the usual port, or after what names it. */
        fun address(start: Int, end: Int) = text.after(end, PORT) && !letter(end + PORT.length) || ADDRESSES.any { labelled(start, it) }

        fun name(start: Int, end: Int) = quoted(start, end) || NAMES.any { labelled(start, it) } || dimension(start) || path(start, end) || told(start, end)

        /** Whether any name can stand at [start], whatever comes after it. */
        fun names(start: Int) = at(start - 1).let { it in "\"'<\n" } || slash(start) >= 0 || sentence(start) ||
            listOf(NAMES, TITLES, DEEDS).any { labels -> labels.any { labelled(start, it) } } || dimension(start)

        private fun labelled(start: Int, label: String) =
            text.before(start, label, ignoreCase = true) && !letter(start - label.length - 1) && at(start - label.length - 1) != '.'

        /** Behind the namespace of a world, if it has one. */
        private fun dimension(start: Int): Boolean {
            var first = start
            if (at(start - 1) == ':') {
                first--
                while (start - first < NAMESPACE && at(first - 1).let { it in 'a'..'z' || it in '0'..'9' || it in "_-." }) first--
            }
            return labelled(first, DIMENSION)
        }

        private fun quoted(start: Int, end: Int) = at(start - 1).let { it in "\"'" && it == at(end) }

        /** The one before a world, also behind the time of a backup; negative without one. */
        private fun slash(start: Int): Int {
            var slash = start - 1
            if (at(slash) == '_') while (start - slash < TIME && at(slash).let { it.isDigit() || it in "-_" }) slash--
            return if (slash >= 0 && worlds[slash]) slash else -1
        }

        /** The folder or the file of a world. */
        private fun path(start: Int, end: Int): Boolean {
            if (slash(start) < 0) return false
            return at(end).let { it.isWhitespace() || it in "/\\\"',;:)]" || it == '.' && !at(end + 1).isDigit() }
        }

        private fun sentence(start: Int) = at(start - 1) == '\n' || text.before(start, ": ") || text.before(start, "] ")

        /** In a sentence about a player, as the client, servers and the chat write them. */
        private fun told(start: Int, end: Int): Boolean {
            if (at(end) != ':' && TITLES.any { labelled(start, it) } || DEEDS.any { labelled(start, it) }) return true
            val chat = at(start - 1) == '<' && at(end) == '>' && at(end + 1) == ' '
            val first = if (chat) start - 1 else start
            if (!sentence(first)) return false
            return chat || EVENTS.any { text.after(end, it) && !letter(end + it.length) }
        }
    }

    companion object {
        const val PLAYER = "<player>"
        const val WORLD = "<world>"

        private const val MIN_LENGTH = 3
        private const val HEX = "0123456789abcdef"
        private const val PORT = ":25565"
        private val ADDRESSES = labels("--address", "--quickPlayMultiplayer") + "address: "
        private val NAMES = labels("--account", "--username", "--quickPlaySingleplayer") +
            listOf("account: ", "player: ", "user: ", "username: ", "player name: ", "world: ", "world name: ", "level name: ", "name=", "player=", "username=", "world=")
        private const val DIMENSION = "dimension: "
        private const val NAMESPACE = 64
        private val TITLES = listOf("player ")
        private val DEEDS = listOf("kicked by ", "banned by ", "killed by ", "slain by ", "shot by ", "sent by ", "owned by ", "opened by ")
        private val EVENTS = listOf(" joined", " left the", " disconnected", " lost connection", " was kicked", " was banned", " was slain", " was shot", " was killed")

        /** The folders whose content has the names of worlds. */
        private val FOLDERS = listOf("worlds", "backups", "saves")

        /** What no path has in it. */
        private const val PATH_ENDS = "\n\r\"<>|"

        /** The most letters of a time before the name of a backup. */
        private const val TIME = 32

        /** What names nobody here: the lines of a stack trace, and the one in memory of a player. */
        private val KEPT = Regex("""^[ \t]*(?:at [^\s(]+\([^)\n]*\).*|(?://[ \t]*)?${CrashReportUtil.MEMORY}[ \t]*)$""", RegexOption.MULTILINE)

        /** As crash reports list the players of a world. */
        private val LISTED = Regex("""\{name=(.{1,64}?), id=""")

        /** An option in a command line and in the list of a report. */
        private fun labels(vararg options: String) = options.flatMap { listOf("$it ", "$it=", "$it, ") }

        /** What the texts of the client have ordinary words for, and reports more of. */
        private const val TEXTS = "/assets_defaults/minecraft/lang/en_us.json"
        private const val OWN = "affected architecture branch brand buffers cards commit compression cpu cpus crash debug details device deviceid dirty drivers " +
            "elevated encoding encrypted environment extensions flags frequency general ghz git glfw gpu graphic home info information " +
            "initialization integrated java jdk jna jvm launched level libraries library libreblock linux locale logical lwjgl mac main memory " +
            "mib microarchitecture mods modules native netty network opengl operating org os overflow packages phase physical platform problem " +
            "processor profiles render resident runtime sdl sessions sharedlibraryextractpath skippable stacktrace start state storage system " +
            "temp terminal thread threshold tmpdir tracked txt universe unobtainable uptime vendor versioninfo virtual vram vulkan watchdog " +
            "wayland windows workdir worker"

        private fun texts() = OWN + "\n" + ReportNames::class.java.getResourceAsStream(TEXTS)?.use { it.readBytes().decodeToString() }.orEmpty().lowercase()
    }
}
