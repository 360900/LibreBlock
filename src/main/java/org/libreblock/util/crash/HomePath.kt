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

import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.text.Normalizer
import java.util.regex.Pattern

/** Writes the home folder of the user as `~` in reports: its path mostly has their name, and reports are made public. */
object HomePath {
    const val SHORT = "~"

    /** A slash of either kind, also as JSON, a properties file or an address writes it, and escaped more than once. */
    private const val SEPARATOR = """(?:[\\/]{1,16}|%(?:25){0,4}(?:2F|5C)|\\{1,8}u00(?:2F|5C))"""

    /** One slash only, so that those of `file:///` stay. */
    private const val FIRST = """(?:\\{0,8}/|\\{1,8}u00(?:2F|5C)|\\|%(?:25){0,4}(?:2F|5C))"""

    /** Not in the middle of a name: `/home/user2` is not the folder of `user`. */
    private const val END = """(?![\p{L}\p{N}\p{M}_-]|\.[\p{L}\p{N}])"""

    /** What may lie in the home folder, and may name it in another way: through a link, or by the short names of Windows. */
    private val INSIDE = listOf("TEMP", "TMP", "TMPDIR", "APPDATA", "LOCALAPPDATA", "XDG_DATA_HOME", "XDG_CONFIG_HOME", "XDG_CACHE_HOME", "PWD")
    private val PROPERTIES = listOf("java.io.tmpdir", "user.dir", "java.home")

    private val pattern: Pattern? by lazy { pattern(homes(System.getenv(), System::getProperty)) }

    /** Reads what [hide] needs while there is memory. */
    fun prepare() {
        hide("")
    }

    /** Never fails: a report must not get lost here, also when memory ran out before [prepare]. */
    fun hide(text: String): String = try {
        hide(text, pattern)
    } catch (_: Throwable) {
        plain(text)
    }

    /** Without a pattern: the folder as it is and as an address writes it. */
    internal fun plain(text: String, home: String? = System.getProperty("user.home")): String {
        if (home == null || home.length < 2) return text
        val encoded = try {
            URI(null, null, home, null).rawPath
        } catch (_: Exception) {
            home
        }
        return text.replace(home, SHORT).replace(encoded, SHORT)
    }

    internal fun hide(text: String, pattern: Pattern?): String = pattern?.matcher(text)?.replaceAll(SHORT) ?: text

    /** Every path that means the home folder. */
    internal fun homes(environment: Map<String, String>, property: (String) -> String?): Set<String> {
        val homes = LinkedHashSet<String>()
        for (home in listOf(property("user.home"), environment["HOME"], environment["USERPROFILE"])) {
            val path = path(home) ?: continue
            homes += home!!
            real(path)?.let { homes += it }
        }
        val folders = homes.mapNotNull(::path)
        for (inside in INSIDE.map(environment::get) + PROPERTIES.map(property)) {
            var path = path(inside)
            while (path != null) {
                if (path.toString() !in homes && folders.any { same(it, path!!) }) homes += path.toString()
                path = path.parent
            }
        }
        return homes
    }

    private fun path(text: String?): Path? = try {
        text?.takeIf { it.isNotBlank() }?.let(Path::of)?.takeIf { it.isAbsolute }
    } catch (_: Exception) {
        null
    }

    private fun real(path: Path): String? = try {
        path.toRealPath().toString()
    } catch (_: Exception) {
        null
    }

    private fun same(first: Path, second: Path) = try {
        Files.isSameFile(first, second)
    } catch (_: Exception) {
        false
    }

    internal fun pattern(homes: Collection<String>): Pattern? {
        val written = listOf(Normalizer.Form.NFC, Normalizer.Form.NFD)
        val forms = homes.flatMap { home -> listOf(home) + written.map { Normalizer.normalize(home, it) } }
            .distinct().sortedByDescending { it.length }.mapNotNull(::form)
        if (forms.isEmpty()) return null
        // Windows and macOS do not tell large and small letters apart
        return Pattern.compile("(?:${forms.joinToString("|")})$END", Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE)
    }

    /** Null for the root of a drive: everything is in it, and it names nobody. */
    private fun form(home: String): String? {
        val drive = home.length >= 2 && home[1] == ':' && home[0].isLetter()
        val names = home.drop(if (drive) 2 else 0).split('/', '\\').filter { it.isNotEmpty() }
        if (names.isEmpty()) return null
        val first = when {
            drive -> "(?:${home[0]}${char(':'.code)}$SEPARATOR|$FIRST)" // without a drive in the paths of a shell: /c/Users
            home.startsWith("\\\\") || home.startsWith("//") -> SEPARATOR // a share
            else -> FIRST
        }
        return first + names.joinToString(SEPARATOR) { name -> name.codePoints().toArray().joinToString("", transform = ::char) }
    }

    /** One letter of a name, in the ways it is written in texts. */
    private fun char(code: Int): String {
        val text = String(Character.toChars(code))
        if (code < 0x80 && Character.isLetterOrDigit(code)) return text
        val bytes = text.toByteArray().joinToString("") { "%(?:25){0,4}" + "%02X".format(it) }
        val units = text.map { """\\{1,8}u""" + "%04X".format(it.code) }.joinToString("")
        val other = if (code >= 0x80) """|[?\uFFFD]{1,4}""" else if (code == ' '.code) """|\+""" else "" // an encoding without the letter
        return """(?:\\{0,8}""" + Pattern.quote(text) + "|$bytes|$units$other)"
    }
}
