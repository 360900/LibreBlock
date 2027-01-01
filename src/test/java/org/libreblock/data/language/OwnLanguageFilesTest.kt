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

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.assets.IntegratedAssets
import org.libreblock.config.SettingsNotices
import org.libreblock.config.profile.manager.ProfileManagers
import org.libreblock.data.accounts.AccountStates
import org.libreblock.data.chat.signature.SigningChoices
import org.libreblock.data.language.LanguageUtil.normalizeFormat
import org.libreblock.data.language.placeholder.PlaceholderUtil
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.world.environment.EnvironmentLayerKinds
import org.libreblock.gui.narrator.NarratorWarning
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.EnvironmentAttributeOptionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Title
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.window.CursorModes
import org.libreblock.input.controls.KeyBindTable
import org.libreblock.singleplayer.CrashKind
import org.libreblock.singleplayer.process.WorldUpgrade
import org.libreblock.singleplayer.server.FabricServer
import org.libreblock.util.json.Jackson
import java.io.IOException
import java.nio.file.Path
import java.time.LocalDate
import java.util.TreeSet
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.readLines
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * LibreBlock's own texts in every language of the game. `python3 util/lang/own.py CODE` checks one language the same way without Gradle.
 *
 * - `language/unfinished.txt`: the languages that may still lack texts
 * - `language/same/CODE.txt`: the words of a language that are rightly the same as in English, `all.txt`: those of every language
 */
class OwnLanguageFilesTest {
    private val own = Files(Path.of(""))
    private val english = own.english

    /** The texts below [root], checked as own.py does it. */
    private class Files(root: Path) {
        val own: Path = root.resolve("src/main/resources/assets/libreblock")
        val game: Path = root.resolve("src/main/resources/assets_defaults/minecraft/lang")
        val data: Path = root.resolve("src/test/resources/language")
        val english = texts("en_us", ArrayList())
        val everywhere = list("same/all.txt").toSet()
        val unfinished = list("unfinished.txt")
        private val outdated = list("outdated.tsv").map { it.split('\t') }
        private val brands = list("brands.txt").joinToString("|").toRegex(RegexOption.IGNORE_CASE)

        fun list(name: String) = lines(data.resolve(name))
        private fun lines(path: Path) = path.takeIf { it.exists() }?.readLines().orEmpty().filter { it.isNotBlank() && !it.startsWith("#") }

        /** The own texts of [code] without those of the crash window, which WindowTextsTest covers. */
        fun texts(code: String, problems: MutableList<String>): Map<String, String> {
            val (lines, broken) = lines(own.resolve("language/$code.lang")).partition { it.startsWith("libreblock:") && '=' in it }
            for (line in broken) problems += "$code: $line is no text"
            val texts = lines.joinToString("\n").reader().buffered().use(LanguageUtil::loadLanguage)
            if (texts.size != lines.size) problems += "$code: a key is in the file twice"
            return texts.filterKeys { !it.startsWith("crash.") }
        }

        private fun gameTexts(code: String) = Jackson.MAPPER.readTree(game.resolve("$code.json").toFile())

        /** What is wrong with the texts and files of [code]; [complete] also for texts that are missing. */
        fun problems(code: String, complete: Boolean = code !in unfinished): List<String> {
            val problems = ArrayList<String>()
            val texts = texts(code, problems)
            val same = list("same/$code.txt")
            for ((key, text) in texts) {
                val original = english[key]
                if (original == null) {
                    problems += "$code: $key does not exist"
                    continue
                }
                if (padded(text)) problems += "$code: $key is empty or has a space at an end"
                if (places(text) != places(original)) problems += "$code: $key has other places than English"
                if (text.count { it == '\n' } != original.count { it == '\n' }) problems += "$code: $key has other line breaks than English"
                if (text.count { it == '\\' } != original.count { it == '\\' }) problems += "$code: $key shows a backslash"
                if (plain(text) == plain(original) && key !in same && key !in everywhere) problems += "$code: $key is English; if that is right, add it to same/$code.txt"
                if (brands.containsMatchIn(text)) problems += "$code: $key names a brand"
            }
            for (key in same) if (key !in english || texts[key]?.let(::plain) != plain(english.getValue(key))) problems += "$code: $key is in same/$code.txt and is not the English text"
            val missing = TreeSet(english.keys - texts.keys - everywhere)
            for ((folder, source) in CREATIVE) {
                val lines = own.resolve("texts/$folder/$code.txt").takeIf { it.exists() }?.readLines()
                if (lines == null) {
                    missing += "texts/$folder/$code.txt"
                    continue
                }
                val original = own.resolve(source).readLines()
                val fits = if (folder == "splashes") lines.size == original.size && lines.none { plain(it).isEmpty() } else lines.map { plain(it).isEmpty() } == original.map { plain(it).isEmpty() }
                if (!fits) problems += "$code: $folder has other lines than English"
                val words = lines.map(::plain).filter(String::isNotEmpty)
                val copies = original.map(::plain).toSet()
                if (2 * words.count { it in copies } >= maxOf(words.size, 1)) problems += "$code: $folder is English"
                if (lines.sumOf { PLAYER.findAll(it).count() } != original.sumOf { PLAYER.findAll(it).count() }) problems += "$code: $folder names the player another number of times than English"
                if (lines.any(brands::containsMatchIn)) problems += "$code: $folder names a brand"
            }
            for ((key, _, old) in outdated.filter { it[1] == code }) {
                val text = gameTexts(code)[key]?.asText()
                val original = gameTexts("en_us")[key].asText()
                if (text == null || plain(text) == plain(old)) missing += key
                else if (plain(text).isEmpty() || plain(text) == plain(original) || places(text) != places(original) || brands.containsMatchIn(text)) problems += "$code: $key is not a translation"
            }
            if (!complete) {
                if (missing.isEmpty()) problems += "$code is complete: remove it from unfinished.txt"
            } else if (missing.isNotEmpty()) {
                problems += "$code lacks $missing"
            }
            return problems
        }

        /** [text] to compare with another one: without spaces and line breaks, each place as %1$s. */
        private fun plain(text: String): String {
            val template = text.replace("\\n", "\n").normalizeFormat()
            return SPACE.replace(PlaceholderUtil.decompose(template, Int.MAX_VALUE)?.joinToString("") { if (it is Int) "%${it + 1}\$s" else it as String } ?: template, "")
        }

        /** Empty, or with a space or line break at an end. */
        private fun padded(text: String) = plain(text).isEmpty() || SPACE.matches(text.take(1)) || SPACE.matches(text.takeLast(1))

        /** The places of [template] and its percent signs, null when they do not work. */
        private fun places(template: String): Pair<List<Int>, Int>? {
            val parts = PlaceholderUtil.decompose(template.normalizeFormat(), Int.MAX_VALUE) ?: return null
            return parts.filterIsInstance<Int>().sorted() to parts.filterIsInstance<String>().sumOf { part -> part.count { it == '%' } }
        }
    }

    private val codes = own.game.listDirectoryEntries("*.json").map { it.nameWithoutExtension }.filter { it !in ENGLISH }.sorted()

    @Test
    fun `every language has all own texts or is listed as unfinished`() {
        assertTrue(codes.size > 100)
        assertEquals(emptyList(), codes.flatMap { own.problems(it) })
    }

    @Test
    fun `the lists and files name languages of the game only`() {
        assertEquals(emptySet(), own.unfinished.toSet() - codes.toSet())
        assertEquals(own.unfinished.distinct(), own.unfinished)
        assertEquals(emptySet(), own.everywhere - english.keys)
        fun names(folder: Path) = folder.listDirectoryEntries().map { it.nameWithoutExtension }.toSet()
        assertEquals(emptySet(), names(own.data.resolve("same")) - codes.toSet() - "all")
        for (folder in listOf("language") + CREATIVE.map { "texts/${it.first}" }) assertEquals(emptySet(), names(own.own.resolve(folder)) - codes.toSet() - "en_us", folder)
    }

    /** Every game language but the English ones has the sentence, and its old translations are recorded: none of them counts as complete. */
    @Test
    fun `a game text with a new meaning keeps a language unfinished until it is translated again`() {
        val key = "gui.friends.my_profile_name.narration"
        val old = own.list("outdated.tsv").map { it.split('\t') }.filter { it[0] == key }.associate { it[1] to it[2] }
        assertEquals(codes.toSet() - setOf("en_pt", "en_ud", "enp", "enws"), old.keys)
        assertTrue("%1\$s" in old.getValue("de_de"))
        val waiting = codes.filter { code -> Jackson.MAPPER.readTree(own.game.resolve("$code.json").toFile())[key].asText() == old[code] }
        assertEquals(emptyList(), waiting - own.unfinished.toSet())
        for (code in waiting) assertTrue(key in own.problems(code, complete = true).last(), code)
    }

    /** A copy of the files for two languages, and a mistake in it. */
    private class Workshop(private val root: Path) {
        private val files = Files(Path.of(""))

        init {
            copy(files.own.resolve("language/en_us.lang"))
            copy(files.own.resolve("language/$COMPLETE.lang"), files.own.resolve("language/$CODE.lang"))
            for ((folder, source) in CREATIVE) {
                copy(files.own.resolve(source))
                copy(files.own.resolve("texts/$folder/$COMPLETE.txt"), files.own.resolve("texts/$folder/$CODE.txt"))
            }
            for (name in listOf("same/all.txt", "brands.txt")) copy(files.data.resolve(name))
            for (code in listOf("en_us", CODE)) write(files.game.resolve("$code.json"), "{}")
        }

        private fun copy(path: Path, target: Path = path) = write(target, path.readText())

        fun write(path: Path, text: String) {
            val target = root.resolve(path)
            target.parent.createDirectories()
            target.writeText(text)
        }

        fun edit(name: String, change: (String) -> String) = files.own.resolve(name).let { write(it, change(root.resolve(it).readText())) }
        fun text(key: String, value: String) = edit("language/$CODE.lang") { text -> text.lines().joinToString("\n") { if (it.startsWith("libreblock:$key=")) "libreblock:$key=$value" else it } }
        fun remove(name: String) = root.resolve(files.own.resolve(name)).deleteExisting()
        fun data(name: String, text: String) = write(files.data.resolve(name), text)
        fun game(code: String, text: String) = write(files.game.resolve("$code.json"), text)

        fun problems() = Files(root).problems(CODE, complete = true)

        /** What own.py prints, null without Python. */
        fun script(): String? {
            val process = try {
                ProcessBuilder("python3", "-B", "util/lang/own.py", "--root", root.toString(), CODE).redirectErrorStream(true).start()
            } catch (_: IOException) {
                return null
            }
            return process.inputStream.bufferedReader().readText().also { process.waitFor() }
        }
    }

    @Test
    fun `the test and the script find each kind of mistake`(@TempDir directory: Path) {
        val key = "singleplayer.progress.downloading"
        val splashes = "texts/splashes/$CODE.txt"
        val source = own.own.resolve("language/en_us.lang").readLines()
        fun raw(key: String) = source.single { it.startsWith("libreblock:$key=") }.substringAfter('=')
        fun english(name: String) = own.own.resolve("texts/$name").readLines()
        val right = own.texts(COMPLETE, ArrayList()).getValue(key)
        val percent = "singleplayer.progress.upgrading.percent"
        val lines = "mods_packs.restart.text"
        val old = "x.y\t$CODE\told %1\$s"
        val none: Workshop.() -> Unit = {}
        val cases: Map<String, Pair<Boolean, Workshop.() -> Unit>> = mapOf(
            "nothing" to (true to none),
            "places without numbers" to (true to { text(key, "up %s") }),
            "a number place" to (true to { text(key, "up %1\$d") }),
            "English that is right" to (true to { text(key, raw(key)); data("same/$CODE.txt", key) }),
            "a missing text" to (false to { edit("language/$CODE.lang") { text -> text.lines().filter { !it.startsWith("libreblock:$key=") }.joinToString("\n") } }),
            "a key that is there twice" to (false to { edit("language/$CODE.lang") { "$it\nlibreblock:$key=$right\n" } }),
            "an unknown key" to (false to { edit("language/$CODE.lang") { "$it\nlibreblock:no.such.key=text\n" } }),
            "a line that is no text" to (false to { edit("language/$CODE.lang") { "$it\nno text\n" } }),
            "an empty text" to (false to { text("menu.loading", "") }),
            "a space at the end" to (false to { text("menu.loading", "up ") }),
            "no place" to (false to { text(key, "up") }),
            "another place" to (false to { text(key, "up %2\$s") }),
            "a place that does not work" to (false to { text(key, "up %1\$s %x") }),
            "a bare percent sign" to (false to { text(percent, "up %1\$s%") }),
            "a percent sign too few" to (false to { text(percent, "up %1\$s") }),
            "a line break too few" to (false to { text(lines, "up") }),
            "a line break with a wrong letter" to (false to { text(lines, "up\\Nup\\nup") }),
            "English" to (false to { text(key, raw(key)) }),
            "English with a space more" to (false to { text(key, raw(key).replace(" ", "  ")) }),
            "English with a number place" to (false to { text(key, raw(key).replace("%1\$s", "%1\$d")) }),
            "English with a place without a number" to (false to { text(key, raw(key).replace("%1\$s", "%s")) }),
            "English with a number place that is right" to (true to { text(key, raw(key).replace("%1\$s", "%1\$d")); data("same/$CODE.txt", key) }),
            "English with a space more that is right" to (true to { text(key, raw(key).replace(" ", "  ")); data("same/$CODE.txt", key) }),
            "a hard space at the end" to (false to { text("menu.loading", "up\u00a0") }),
            "a key of the crash window that is there twice" to (false to { edit("language/$CODE.lang") { "$it\nlibreblock:crash.title=up\nlibreblock:crash.title=up\n" } }),
            "a word on the list that differs" to (false to { data("same/$CODE.txt", key) }),
            "a brand" to (false to { text("menu.loading", "Mojang") }),
            "a missing file" to (false to { remove("texts/end/$CODE.txt") }),
            "a splash too few" to (false to { edit(splashes) { it.lines().drop(1).joinToString("\n") } }),
            "an empty splash more" to (false to { edit(splashes) { it.trimEnd() + "\n\n" } }),
            "the English splashes" to (false to { edit(splashes) { own.own.resolve("texts/splashes/en_us.txt").readText() } }),
            "the English poem" to (false to { edit("texts/end/$CODE.txt") { own.own.resolve("texts/end.txt").readText() } }),
            "the English poem with spaces around its lines" to (false to { edit("texts/end/$CODE.txt") { english("end.txt").joinToString("\n") { if (it.isBlank()) it else "  $it \u00a0" } } }),
            "the English poem with spaces between its words" to (false to { edit("texts/end/$CODE.txt") { english("end.txt").joinToString("\n") { it.replace(" ", "  ") } } }),
            "the English poem with more empty lines" to (false to { edit("texts/end/$CODE.txt") { english("end.txt").joinToString("\n\n") } }),
            "the English splashes with spaces around them" to (false to { edit(splashes) { english("splashes/en_us.txt").joinToString("\n") { " $it " } } }),
            "the English last lines" to (false to { edit("texts/postcredits/$CODE.txt") { own.own.resolve("texts/postcredits.txt").readText() } }),
            "a poem that is mostly English" to (false to { edit("texts/end/$CODE.txt") { own.own.resolve("texts/end.txt").readText().lines().let { text -> listOf("up") + text.drop(1) }.joinToString("\n") } }),
            "a poem with other empty lines" to (false to { edit("texts/end/$CODE.txt") { "\n$it" } }),
            "a poem without the player" to (false to { edit("texts/end/$CODE.txt") { it.replace("PLAYERNAME", "you") } }),
            "a brand in the poem" to (false to { edit("texts/end/$CODE.txt") { text -> text.lines().let { listOf("Mojang=up") + it.drop(1) }.joinToString("\n") } }),
            "a game text with its old meaning" to (false to { data("outdated.tsv", old); game("en_us", "{\"x.y\":\"new %1\$s\"}"); game(CODE, "{\"x.y\":\"old %1\$s\"}") }),
            "a game text with its old meaning and a space more" to (false to { data("outdated.tsv", old); game("en_us", "{\"x.y\":\"new %1\$s\"}"); game(CODE, "{\"x.y\":\" old  %1\$s\"}") }),
            "a game text with its old meaning and a number place" to (false to { data("outdated.tsv", old); game("en_us", "{\"x.y\":\"new %1\$s\"}"); game(CODE, "{\"x.y\":\"old %1\$d\"}") }),
            "a game text in English with a space more" to (false to { data("outdated.tsv", old); game("en_us", "{\"x.y\":\"new %1\$s\"}"); game(CODE, "{\"x.y\":\"new  %1\$s\"}") }),
            "a game text in English" to (false to { data("outdated.tsv", old); game("en_us", "{\"x.y\":\"new %1\$s\"}"); game(CODE, "{\"x.y\":\"new %1\$s\"}") }),
            "a game text with its new meaning" to (true to { data("outdated.tsv", old); game("en_us", "{\"x.y\":\"new %1\$s\"}"); game(CODE, "{\"x.y\":\"up %1\$s\"}") }),
        )
        for ((index, case) in cases.entries.withIndex()) {
            val (name, expected) = case
            val (fine, mistake) = expected
            val workshop = Workshop(directory.resolve("$index")).apply(mistake)
            val problems = workshop.problems()
            assertEquals(fine, problems.isEmpty(), "$name: $problems")
            val printed = workshop.script() ?: continue
            assertEquals(fine, printed.trim() == "$CODE: complete", "$name: $printed")
        }
    }

    @Test
    fun `a language that is complete has to leave the list`() {
        assertEquals(emptyList(), own.problems(COMPLETE))
        assertEquals(listOf("$COMPLETE is complete: remove it from unfinished.txt"), own.problems(COMPLETE, complete = false))
    }

    @Test
    fun `numbers read right whatever they are`() {
        val counted = Regex("%\\d\\\$s (?:milliseconds|seconds|minutes|hours|attempts|times|bytes|files|worlds|players)")
        assertEquals(emptyMap(), english.filterValues(counted::containsMatchIn))
        assertEquals(1, mapOf("a" to "%1\$s seconds ago", "b" to "%1\$s s ago").filterValues(counted::containsMatchIn).size)
    }

    /** A server that ended by itself did not crash: the sentence says that nobody asked it to stop. */
    @Test
    fun `a server that ended without a stop request is named as such`() {
        val request = mapOf("fr_fr" to "sans demande d’arrêt", "pt_br" to "sem pedido de parada", "ko_kr" to "중지 요청 없이", "zh_cn" to "未收到停止请求")
        for ((code, words) in request) assertTrue(words in own.texts(code, ArrayList()).getValue("singleplayer.progress.retry.exit_without_stop"), code)
    }

    private fun sources() = Path.of("src/main/java").toFile().walk().filter { it.extension == "kt" || it.extension == "java" }.map { it.readText() }.toList()

    @Test
    fun `every own text has a note for translators and is used`() {
        val lines = own.own.resolve("language/en_us.lang").readLines()
        val bare = lines.indices.filter { lines[it].startsWith("libreblock:") && !lines[it].startsWith("libreblock:crash.") && !lines[it - 1].startsWith("# ") }.map { lines[it] }
        assertEquals(emptyList(), bare)
        assertEquals(emptySet(), english.keys - TextLookups(sources()).asked - built())
    }

    @Test
    fun `every text that the code asks for exists`() {
        val game = Jackson.MAPPER.readTree(own.game.resolve("en_us.json").toFile()).fieldNames().asSequence().toSet()
        assertEquals(emptySet(), missing(TextLookups(sources()), english.keys + game))
        assertEquals(emptySet(), built() - english.keys)
    }

    private fun missing(lookups: TextLookups, texts: Set<String>) = lookups.asked.filter { it !in texts && it.substringAfterLast('.') !in FILES }.toSet()

    @Test
    fun `a quoted string alone is no use and a group without any text is noticed`() {
        val lookups = TextLookups(listOf(
            """
            // tr("in.comment")
            val stray = listOf("some.string") /* text("in.comment") */
            const val SHOWN = "by.constant"
            const val STRAY = "stray.constant"
            private const val TITLE = "by.name"
            val title = TITLE.i18n()
            val a = tr(if (x('"')) "direct.one" else "direct.${'$'}{label("nested.key")}")
            val b = "own.key".i18n()
            fun c() = trButton("button.key") { open("libreblock:other.string") }
            """.trimIndent(),
            """val d = listOf(ownText(SHOWN), ownText("libreblock:with.namespace"))""",
        ))
        assertEquals(setOf("by.constant", "by.name", "direct.one", "nested.key", "own.key", "button.key", "with.namespace"), lookups.asked)
        assertEquals(setOf("direct.one", "own.key", "by.constant", "by.name"), missing(lookups, setOf("nested.key", "button.key", "with.namespace")))
    }

    @Test
    fun `only the key argument of a lookup counts, also behind constants`() {
        val lookups = TextLookups(listOf(
            """
            import org.libreblock.Keys.IMPORTED
            import org.libreblock.Keys.Companion.DEEP
            class Screen {
                val a = tr("first.key", "format.argument", ARGUMENT, tr("second.key"))
                val b = tr(context, "third.key", "format.argument")
                val c = ScreenText.tr(guiRenderer.context, if (kind == "condition.key") "fourth.key" else Keys.QUALIFIED)
                val d = tr(when (kind) { "branch.key" -> "fifth.key"; else -> IMPORTED }, "format.argument")
                val e = OwnText(DEEP, names.joinToString { "format.argument" })
                val f = tr("${'$'}GROUP.title")
                val g = tr("${'$'}kind.title")
                val h = tr(TEXTS["index.key"])
                val i = language.forceTranslate(minecraft("sixth.key"), fallback = "format.argument")
                val j = report(SingleplayerState.STOPPED, "seventh.key", "format.argument")
                val k = toast("eighth.key", "ninth.key")
                companion object {
                    const val ARGUMENT = "constant.argument"
                    const val GROUP = "group.key"
                }
            }
            """.trimIndent(),
            """
            object Keys {
                const val IMPORTED = "imported.key"
                const val DEEP = "libreblock:deep.key"
                const val QUALIFIED = "qualified.key"
                const val ARGUMENT = "same.name"
            }
            """.trimIndent(),
            """object Others { const val QUALIFIED = "other.qualified" }""",
        ))
        val keys = listOf("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "imported", "deep", "qualified").map { "$it.key" } + "group.key.title"
        assertEquals(keys.toSet(), lookups.asked)
        assertEquals(setOf("deep.key", "qualified.key"), missing(lookups, keys.toSet() - "deep.key" - "qualified.key"))
    }

    /** The keys that the code puts together, from the values it takes them of. */
    private fun built(): Set<String> {
        fun Iterable<Enum<*>>.keys(prefix: String) = map { prefix + it.name.lowercase() }
        val crashes = (CrashKind.entries - CrashKind.DISK_SPACE).keys("singleplayer.crash.")
        val notices = SettingsNotices::class.java.declaredFields.filter { it.type == String::class.java }.map { it.isAccessible = true; it[null] as String }.filter { it.startsWith("settings.") }
        assertTrue(notices.size > 5)
        return buildSet {
            this += crashes
            this += crashes.map { "$it.hint" }
            this += CrashKind.entries.filter { it.retryable }.keys("singleplayer.progress.retry.")
            this += AccountStates.entries.keys("main.account.state.")
            this += SigningChoices.entries.keys("menu.chat.signing.")
            this += ProfileManagers.map { "profiles.manager.${it.identifier.path}" }
            this += CursorModes.entries.keys("debug.value.")
            this += listOf(PolygonModes.FILL, PolygonModes.LINE).keys("debug.value.")
            this += listOf("debug.value.true", "debug.value.false")
            this += EnvironmentLayerKinds.entries.map { it.key }
            this += EnvironmentAttributeOptionsScreen.Tab.entries.map { it.key }
            this += (notices + listOf("account.refresh.offline", "account.refresh.running")).flatMap { listOf("$it.title", "$it.message") }
            this += listOf("upgrading", "upgrade_then_stop").map { "singleplayer.progress.$it.percent" }
            this += KeyBindTable.ENTRIES.map { it.id }.filter { it == "key.zoom" }
            this += Regex("\"libreblock:(credits\\.roll\\.[a-z_]+)\"").findAll(own.own.resolve("texts/credits.json").readText()).map { it.groupValues[1] }
        }
    }

    @Test
    fun `errors are shown in the selected language and logged in English`() {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        val error = OwnFileErrorForTest(OwnText("singleplayer.progress.downloading", OwnText("gui.done")))
        try {
            IntegratedLanguage.load("de_de")
            assertEquals("Downloading ${OwnText("gui.done").english}", error.message)
            assertEquals("${OwnText("gui.done").text().message} wird heruntergeladen", OwnText.of(error)!!.text().message)
            assertEquals("Connection reset", OwnText.of(IOException("Connection reset"))!!.text().message)
            assertNull(OwnText.of(IOException()))
        } finally {
            IntegratedLanguage.load("en_us")
        }
    }

    private class OwnFileErrorForTest(override val text: OwnText) : IOException(text.english), OwnTextError

    @Test
    fun `holiday splashes are read in the selected language even without random splashes`() {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        try {
            IntegratedLanguage.load("ja_jp")
            assertEquals("新しい年、新しいブロック！", Title.splash(LocalDate.of(2027, 1, 1), emptyList(), null, Random(0)))
        } finally {
            IntegratedLanguage.load("en_us")
        }
    }

    @Test
    fun `the player can see localized server progress while diagnostics stay English`() {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        try {
            IntegratedLanguage.load("de_de")
            val download = OwnText("singleplayer.progress.downloading", "server.jar")
            assertEquals("server.jar wird heruntergeladen", download.text().message)
            assertEquals("Downloading server.jar", download.english)

            val upgrade = FabricServer.upgrading(WorldUpgrade(0.25f))
            assertEquals("Welt wird aktualisiert: 25 %", upgrade.text().message)
            assertEquals("Gesundheit: 2.5/20.0", IntegratedLanguage.ownText("wawla.health", 2.5, 20.0).message)
            IntegratedLanguage.load("tr_tr")
            assertEquals("Dünya yükseltiliyor: %25", upgrade.text().message)
            assertEquals("Upgrading the world: 25%", upgrade.english)

            val filename = "server%1\$s.jar"
            IntegratedLanguage.load("en_gb")
            assertEquals("Downloading $filename", OwnText("singleplayer.progress.downloading", filename).text().message)
        } finally {
            IntegratedLanguage.load("en_us")
        }
    }

    @Test
    fun `the welcome panel has its own wording in Japanese and Arabic`() {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        val welcome = libreblock("accessibility.onboarding.screen.title")
        try {
            IntegratedLanguage.load("ja_jp")
            assertTrue(IntegratedLanguage.LANGUAGE.forceTranslate(welcome).message.startsWith("LibreBlockへようこそ。\n\n"))
            IntegratedLanguage.load("ar_sa")
            assertTrue(IntegratedLanguage.LANGUAGE.forceTranslate(welcome).message.startsWith("مرحبًا بك في LibreBlock.\n\n"))
        } finally {
            IntegratedLanguage.load("en_us")
        }
    }

    @Test
    fun `the narrator startup warning is localized and preserves the report URL`() {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        try {
            IntegratedLanguage.load("ja_jp")
            assertEquals(
                "読み上げライブラリを起動できませんでした。ナレーターなしで続行しますか？\nhttps://github.com/360900/LibreBlock/issues で報告してください。",
                NarratorWarning.message(),
            )
        } finally {
            IntegratedLanguage.load("en_us")
        }
    }

    private companion object {
        /** A language that is complete, and the name it gets among the prepared files: en_ud itself must be what the script makes of the English texts. */
        const val COMPLETE = "en_ud"
        const val CODE = "de_de"

        /** British, American... English readers get the English texts. */
        val ENGLISH = setOf("en_us", "en_au", "en_ca", "en_gb", "en_nz")
        /** The folder with a file per language and the English file. */
        val CREATIVE = listOf("splashes" to "texts/splashes/en_us.txt", "end" to "texts/end.txt", "postcredits" to "texts/postcredits.txt")
        val PLAYER = Regex("PLAYERNAME")
        /** What a reader does not see between words, at an end or as an empty line; own.py has the same. */
        val SPACE = Regex("[\\t-\\r\\x1c-\\x20\\x85\\xa0\\u1680\\u2000-\\u200b\\u2028\\u2029\\u202f\\u205f\\u3000\\ufeff]+")
        val FILES = setOf("txt", "json", "png", "md", "smodel", "vsh", "fsh", "gsh")
    }
}
