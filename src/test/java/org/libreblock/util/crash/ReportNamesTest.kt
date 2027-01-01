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

import com.sun.management.ThreadMXBean
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.CrashReport
import java.lang.management.ManagementFactory
import java.util.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReportNamesTest {
    private fun hide(text: String, players: Set<String> = emptySet(), worlds: Set<String> = emptySet(), addresses: Set<String> = emptySet()) =
        ReportNames(players, worlds, addresses).hide(text)

    @Test
    fun `players, also those only the report knows`() {
        assertEquals("<player> left, <player>'s bed, Testers and Tester_2", hide("Tester left, Tester's bed, Testers and Tester_2", setOf("Tester")))
        val players = "2 total; LocalPlayerEntity{name=Tester, id=1, pos=[0.00,1.00,2.00]}, RemotePlayerEntity{name=Guest, id=2}\nKicked by Guest"
        assertEquals(
            "2 total; LocalPlayerEntity{name=<player>, id=1, pos=[0.00,1.00,2.00]}, RemotePlayerEntity{name=<player>, id=2}\nKicked by <player>",
            hide(players),
        )
        assertEquals("<player> and <player>", hide("[Bot] and ~x*", setOf("[Bot]", "~x*")))
        assertEquals("<player>の家", hide("Testerの家", setOf("Tester")))
    }

    @Test
    fun `worlds, also in paths however they are written`() {
        val worlds = setOf("My World", "My World (1)", "日記", "Ünal", "50% 😀")
        assertEquals("~/worlds/<world>/world/level.dat", hide("~/worlds/My World/world/level.dat", worlds = worlds))
        assertEquals("~/worlds/<world>/x", hide("~/worlds/My World (1)/x", worlds = worlds))
        assertEquals("file:~/<world>/x and <world>", hide("file:~/My%20World/x and My+World", worlds = worlds))
        assertEquals("a%20<world>%2Fx, <world>", hide("a%20My%2520World%2Fx, My\\u0020World", worlds = worlds))
        assertEquals("C:\\\\worlds\\\\<world>\\\\x", hide("C:\\\\worlds\\\\My World\\\\x", worlds = worlds))
        assertEquals("cd ~/<world>/x", hide("cd ~/My\\ World\\ \\(1\\)/x", worlds = worlds))
        assertEquals("backups/2026-01-01_<world>.zip", hide("backups/2026-01-01_My World.zip", worlds = worlds))
        assertEquals("私の<world>です, <world>", hide("私の日記です, Ünal", worlds = worlds))
        assertEquals("/<world>/<world>/<world>", hide("/%E6%97%A5%e8%a8%98/U%CC%88nal/\\u65e5\\\\u8A18", worlds = worlds))
        assertEquals("\\<world>/<world>", hide("\\%E6%97%A5%E8%A8%98/50%25%20%F0%9F%98%80", worlds = worlds))
        assertEquals("<world> of <player>", hide("Tester's World of Tester", setOf("Tester"), setOf("Tester's World")))
    }

    @Test
    @Timeout(10)
    fun `a name only matches itself`() {
        val text = "What? Really?? \uFFFD 100% 5%2 %zz \\u12 \\"
        assertEquals(text, hide(text, worlds = setOf("日", "日記", "é", "日".repeat(40))))
        val question = "?".repeat(20_000) + "/"
        assertEquals(question, hide(question, worlds = setOf("日".repeat(40) + "x")))
    }

    @Test
    fun `addresses of servers and the lines of a stack trace stay`() {
        val text = "Address: play.Tester.net:25565\nTester\n\tat java.base/Tester.run(Tester.java:12)\n\tat Tester (x"
        val expected = "Address: play.Tester.net:25565\n<player>\n\tat java.base/Tester.run(Tester.java:12)\n\tat <player> (x"
        assertEquals(expected, hide(text, setOf("Tester"), addresses = setOf("play.Tester.net:25565", "play.Tester.net")))
    }

    @Test
    fun `a server with the name of a player or a world only keeps its address`() {
        val text = "Account: Tester\nAddress: Tester\nTester left Tester:25565, --address Tester --quickPlayMultiplayer=Tester\nworlds/my.net/x, my.net:25565"
        val expected = "Account: <player>\nAddress: Tester\n<player> left Tester:25565, --address Tester --quickPlayMultiplayer=Tester\nworlds/<world>/x, my.net:25565"
        assertEquals(expected, hide(text, setOf("Tester"), setOf("my.net"), setOf("Tester", "my.net")))
        assertEquals("<world>/x", hide("my.net at home/x", worlds = setOf("my.net at home"), addresses = setOf("my.net")))
    }

    @Test
    fun `a short name and a number only go where a name stands`() {
        val text = "a crash at 1.5, worlds/a/1, \"a\", world='1'\nAccount: a"
        assertEquals("a crash at 1.5, worlds/<world>/<world>, \"<world>\", world='<world>'\nAccount: <world>", hide(text, worlds = setOf("a", "1")))
    }

    @Test
    fun `a number only goes where a player stands`() {
        val text = "Player 123 disconnected\n123 joined\nPlayers: 123 total\n[12:00:00] 123 left the game, <123> hi\n{name=123, id=123, x=123}\n--width 123, --username=123"
        val expected = "Player <player> disconnected\n<player> joined\nPlayers: 123 total\n[12:00:00] <player> left the game, <123> hi\n{name=<player>, id=123, x=123}\n--width 123, --username=<player>"
        assertEquals(expected, hide(text, setOf("123")))
        assertEquals("<<player>> hi\n<none> hi", hide("<Stone> hi\n<none> hi", setOf("Stone")))
    }

    @Test
    fun `an ordinary word only goes where a name stands`() {
        val report = "    Java: 27.0.1\n    Java Version: 27.0.1, Some Java vendor\nThis Java is too old. The server disconnected.\nos.name=Java"
        assertEquals(report, hide(report, worlds = setOf("Java", "server", "Version", "vendor")))
        val names = "~/worlds/Java/level.dat /usr/lib/Java/bin backups/2026-01-01_12-00-00_Java.zip backups/Java/1.zip\n'Java' Java's\nWorld: Java\n[--quickPlaySingleplayer, Java, --width, 5]"
        val hidden = "~/worlds/<world>/level.dat /usr/lib/Java/bin backups/2026-01-01_12-00-00_<world>.zip backups/<world>/1.zip\n'<world>' Java's\nWorld: <world>\n" +
            "[--quickPlaySingleplayer, <world>, --width, 5]"
        assertEquals(hidden, hide(names, worlds = setOf("Java")))
        assertEquals("Make a New World in worlds/<world>/x", hide("Make a New World in worlds/New World/x", worlds = setOf("New World")))
        assertEquals("Player <player> was kicked by <player>, Stone broke\n<player> disconnected", hide("Player Stone was kicked by Stone, Stone broke\nStone disconnected", setOf("Stone")))
    }

    @Test
    fun `no label of a report is taken for a name`() {
        val report = CrashReportUtil.createCrashReport(IllegalStateException("test")) + "\n" + ClientCrashes.startupReport("Pre-bootstrap", IllegalStateException("test")).text()
        fun labels(text: String) = text.lines().filter { !it.trim().startsWith("//") }.map { it.substringBefore(':') }
        val labels = report.lines().filter { ": " in it && !it.trim().startsWith("//") && "Exception" !in it }.map { it.substringBefore(": ") }
        val words = labels.flatMap { Regex("[A-Za-z]{3,}").findAll(it).map(MatchResult::value) }.toSet()
        assertTrue("Java" in words && words.size > 30, words.toString())
        assertEquals(labels(report), labels(hide(report, words, words)))
    }

    @Test
    fun `a plus is itself, or a space where all spaces are written so`() {
        assertEquals("1 + 1 = 2, a b, <world>, <world>", hide("1 + 1 = 2, a b, C++, a+b", worlds = setOf("+", "C++", "a+b")))
        assertEquals("one two+three", hide("one two+three", worlds = setOf("one two three", "one+two+three")))
        assertEquals("?name=<world>&x worlds/<world>/", hide("?name=one+two+three&x worlds/+/", worlds = setOf("one two three", "+")))
    }

    @Test
    fun `the name of a dimension stands behind its namespace`() {
        val worlds = setOf("stone", "Java")
        assertEquals("    Level dimension: custom:<world>\nitem: custom:stone", hide("    Level dimension: custom:stone\nitem: custom:stone", worlds = worlds))
        assertEquals("Level dimension: <world>, Java", hide("Level dimension: stone, Java", worlds = worlds))
    }

    @Test
    fun `a backslash between folders escapes nothing`() {
        val worlds = setOf("+", "(1)", "My World")
        assertEquals("C:\\worlds\\<world>\\world", hide("C:\\worlds\\+\\world", worlds = worlds))
        assertEquals("C:\\\\worlds\\\\<world>\\\\world \\\"<world>\\\"", hide("C:\\\\worlds\\\\+\\\\world \\\"+\\\"", worlds = worlds))
        assertEquals("open 'D:\\x\\saves\\<world>\\y'", hide("open 'D:\\x\\saves\\(1)\\y'", worlds = worlds))
        assertEquals("backups\\<world>\\x and cd ~/<world>/x", hide("backups\\+\\x and cd ~/My World/x", worlds = worlds))
        assertEquals("C:\\users\\<world>\\x\ncd ~/<world>/x", hide("C:\\users\\My World\\x\ncd ~/My\\ World/x", worlds = worlds))
    }

    @Test
    fun `another path behind that of a world is not one of a world`() {
        val worlds = setOf("Java")
        val text = "file:/home/worlds/Java/world/level.dat, file:/opt/Java/bin /opt/Java/bin C:\\Java\\bin"
        assertEquals("file:/home/worlds/<world>/world/level.dat, file:/opt/Java/bin /opt/Java/bin C:\\Java\\bin", hide(text, worlds = worlds))
        assertEquals("/a/worlds/<world>/x:/opt/Java/bin;/opt/Java/lib", hide("/a/worlds/Java/x:/opt/Java/bin;/opt/Java/lib", worlds = worlds))
        assertEquals("/a/worlds/<world> x file:/opt/Java/bin", hide("/a/worlds/My Own x file:/opt/Java/bin", worlds = worlds + "My Own"))
    }

    @Test
    fun `the line in memory of a player stays, what names a world or a player does not`() {
        assertTrue(CrashReportUtil.MEMORY in CrashReportUtil.CRASH_REPORT_COMMENTS)
        val text = "// Technoblade never dies\nTechnoblade never dies\nAccount: Technoblade\nTechnoblade left, 'Technoblade never dies' in worlds/Technoblade never dies/x"
        val kept = "// Technoblade never dies\nTechnoblade never dies\nAccount: "
        assertEquals("$kept<player>\n<player> left, '<world>' in worlds/<world>/x", hide(text, setOf("Technoblade"), setOf("Technoblade never dies")))
    }

    /** Each of them stands almost everywhere, and is refused for what comes after it. */
    @Test
    @Timeout(20)
    fun `names that match whole but are refused need little time at the largest report`() {
        val size = CrashReport.MAX_TEXT
        val signs = (1..200).mapTo(HashSet()) { "+".repeat(it) }
        assertEquals("+".repeat(size), hide("+".repeat(size), worlds = signs))
        assertEquals("_".repeat(size), hide("_".repeat(size), players = (3..203).mapTo(HashSet()) { "_".repeat(it) }))
        val begins = (1..200).mapTo(HashSet()) { "Tester ".repeat(it) + "Te" } // they end in the middle of a word
        assertEquals("Tester ".repeat(size / 7), hide("Tester ".repeat(size / 7), worlds = begins))
        val long = "日".repeat(1500)
        assertEquals("日".repeat(size), hide("日".repeat(size), worlds = setOf(long + "x", long + "y")))
        val numbers = (1..200).mapTo(HashSet()) { "1 ".repeat(it) + "1" }
        assertEquals("1 ".repeat(size / 2), hide("1 ".repeat(size / 2), worlds = numbers))
    }

    @Test
    @Timeout(20)
    fun `names of any length are hidden whole`() {
        val begin = "a b ".repeat(1000)
        val worlds = setOf(begin + "one", begin + "one two", begin + "three", begin.take(2048) + "!", "a b a", "Nirvald")
        val text = "x ${begin}one two; ${begin}three; ${begin}one; a b a. Nirvald"
        assertEquals("x <world>; <world>; <world>; <world>. <world>", hide(text, worlds = worlds))
        val many = (1..40_000).mapTo(HashSet()) { "world of somebody number $it ".padEnd(400, 'n') } // too many letters for the search
        val lines = (1..40_000 step 400).map { "world of somebody number $it ".padEnd(400, 'n') }
        assertEquals("<world>\n".repeat(lines.size), hide(lines.joinToString("") { "$it\n" }, worlds = many))
    }

    @Test
    fun `the longest name that stands there is the one that goes`() {
        val random = Random(7)
        val letters = "жщ ю+" // no ordinary words
        fun word(size: Int) = String(CharArray(size) { letters[random.nextInt(letters.length)] })
        repeat(60) {
            val worlds = List(40) { word(random.nextInt(3, 9)) }.filter { it.isNotBlank() && it.any(Char::isLetter) && '+' !in it }.toSet()
            val text = "z;" + List(60) { word(random.nextInt(1, 9)) }.joinToString(";").replace("+", "-") + ";z"
            fun edge(a: Char, b: Char) = !(a.isLetterOrDigit() && b.isLetterOrDigit())
            val expected = StringBuilder()
            var at = 0
            while (at < text.length) {
                val found = worlds.filter { text.startsWith(it, at) && edge(text[at - 1], text[at]) && edge(text[at + it.length - 1], text[at + it.length]) }.maxByOrNull { it.length }
                expected.append(if (found == null) text[at] else "<world>")
                at += found?.length ?: 1
            }
            assertEquals(expected.toString(), hide(text, worlds = worlds), "$worlds in $text")
        }
    }

    @Test
    fun `only an address keeps the name of a player`() {
        val text = "Tester:12 blocks, Tester:255650, [--address, Tester, --account, Tester]"
        assertEquals("<player>:12 blocks, <player>:255650, [--address, Tester, --account, <player>]", hide(text, setOf("Tester"), addresses = setOf("Tester")))
    }

    @Test
    fun `without names nothing changes`() {
        val text = "\$1 \\ {name=}\n"
        assertEquals(text, hide(text))
        assertEquals(text, hide(text, setOf(""), setOf(" "), setOf("")))
    }

    @Test
    @Timeout(10)
    fun `a long report with many players takes no time`() {
        val players = (1..5000).mapTo(HashSet()) { "Player_$it" }
        val hidden = hide("Player_77 did something at 12.5, 8.0\n".repeat(25_000), players, (1..200).mapTo(HashSet()) { "World $it" })
        assertFalse("Player_77" in hidden)
    }

    /** What the work on [text] allocates. */
    private fun allocated(names: ReportNames, text: String): Long {
        val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean
        val before = threads.currentThreadAllocatedBytes
        names.hide(text)
        return threads.currentThreadAllocatedBytes - before
    }

    @Test
    @Timeout(20)
    fun `the largest report with many names that begin alike needs little time and memory`() {
        val begin = "World ".repeat(20)
        val names = ReportNames(worlds = (1..5000).mapTo(HashSet()) { begin + "x".repeat(it % 200 + 1) + it } + (1..200).map { "World ".repeat(it) + "end" })
        fun report(size: Int) = "World ".repeat(size / 6)
        val largest = CrashReport.MAX_TEXT
        assertEquals(report(largest), names.hide(report(largest)))
        val nested = ReportNames(worlds = (1..200).mapTo(HashSet()) { "日".repeat(it) + "x" }) // each place has a beginning of all
        assertEquals("日".repeat(largest), nested.hide("日".repeat(largest)))
        val less = allocated(names, report(largest / 2))
        val all = allocated(names, report(largest))
        assertTrue(all - less < 16L * (largest / 2), "$less, then $all") // bytes for each letter more
        assertEquals("<world>\n".repeat(1000), names.hide((begin + "x".repeat(78) + "77\n").repeat(1000)))
    }
}
