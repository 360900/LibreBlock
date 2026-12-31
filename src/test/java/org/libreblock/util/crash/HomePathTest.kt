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

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import org.libreblock.client.crash.CrashReport
import org.libreblock.util.crash.section.CrashSection
import java.nio.file.Files
import java.nio.file.Path
import java.text.Normalizer
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomePathTest {

    private fun hide(home: String, text: String) = HomePath.hide(text, HomePath.pattern(listOf(home)))

    @Test
    fun `plain paths`() {
        assertEquals("~", hide("/home/user", "/home/user"))
        assertEquals("in ~/.local/share/libreblock.", hide("/home/user", "in /home/user/.local/share/libreblock."))
        assertEquals("-XX:ErrorFile=~/x.log -cp ~/a.jar:~/b.jar", hide("/home/user", "-XX:ErrorFile=/home/user/x.log -cp /home/user/a.jar:/home/user/b.jar"))
        assertEquals("Can not read ~.", hide("/home/user", "Can not read /home/user."))
        assertEquals("(~)\n'~'", hide("/home/user/", "(/home/user)\n'/home/user'"))
        assertEquals("~/x", hide("/Users/user", "/users/User/x"))
    }

    @Test
    fun `addresses of files`() {
        assertEquals("file:~/a, file://~/a, jar:file:~/x.jar!/b", hide("/home/user", "file:/home/user/a, file:///home/user/a, jar:file:/home/user/x.jar!/b"))
        assertEquals("file:/~/a", hide("C:\\Users\\user", "file:/C:/Users/user/a"))
        assertEquals("a=~%2Fx, ~%252Fx", hide("/home/user", "a=%2Fhome%2Fuser%2Fx, %252Fhome%252fuser%252Fx"))
        assertEquals("~%5Cx", hide("C:\\Users\\user", "C%3A%5CUsers%5Cuser%5Cx"))
    }

    @Test
    fun `addresses with an encoded home folder`() {
        assertEquals("file://~/a%20b", hide("/home/my user", "file:///home/my%20user/a%20b"))
        assertEquals("file://~/a", hide("/home/jörg k", "file:///home/j%c3%b6rg%20k/a"))
        assertEquals("file:///~/a", hide("C:\\Users\\my user", "file:///C:/Users/my%20user/a"))
        assertEquals("file:///~/a", hide("C:\\Users\\my user", "file:///C%3A/Users/my%20user/a"))
        assertEquals("file://~/a", hide("/home/a+b", "file:///home/a%2Bb/a"))
        assertEquals("file:///home/my%20user2/a", hide("/home/my user", "file:///home/my%20user2/a"))
        assertEquals("~/x file://~/x", HomePath.plain("/home/my user/x file:///home/my%20user/x", "/home/my user"))
    }

    @Test
    fun `escaped and other slashes`() {
        val home = "C:\\Users\\user"
        assertEquals("~\\x", hide(home, "C:\\Users\\user\\x"))
        assertEquals("~\\\\x", hide(home, "C:\\\\Users\\\\user\\\\x"))
        assertEquals("~\\\\\\\\x", hide(home, "C:\\\\\\\\Users\\\\\\\\user\\\\\\\\x"))
        assertEquals("~/x", hide(home, "C:/Users/user/x"))
        assertEquals("~/x", hide(home, "c:/users/USER/x"))
        assertEquals("~/x", hide(home, "C:\\Users/user/x"))
        assertEquals("~\\x", hide(home, "C\\:\\\\Users\\\\user\\x")) // a properties file
        assertEquals("/c~/x", hide(home, "/c/Users/user/x"))
        assertEquals("~\\/x", hide("/home/user", "\\/home\\/user\\/x"))
        assertEquals("~\\u002Fx", hide("/home/user", "\\u002Fhome\\u002Fuser\\u002Fx"))
        assertEquals("~\\x", hide("\\\\server\\share\\user", "\\\\server\\share\\user\\x"))
    }

    @Test
    fun `names with other letters`() {
        assertEquals("~/x ~/x ~/x ~/x", hide("/home/jörg k", "/home/jörg k/x /home/j%C3%B6rg%20k/x /home/j\\u00F6rg k/x /home/j?rg k/x"))
        assertEquals("~/x", hide("/home/${Normalizer.normalize("jörg", Normalizer.Form.NFC)}", "/home/${Normalizer.normalize("jörg", Normalizer.Form.NFD)}/x"))
        assertEquals("~/x", hide("/home/a.b+c", "/home/a.b+c/x"))
        assertEquals("/home/aXb+c/x", hide("/home/a.b+c", "/home/aXb+c/x"))
    }

    @Test
    fun `other folders stay`() {
        val others = listOf("/home/user2/x", "/home/user-old/x", "/home/user_x", "/home/user.old/x", "/home/users", "/home", "C:\\Users", "user", "home/user")
        for (text in others) assertEquals(text, hide("/home/user", text))
        assertNull(HomePath.pattern(listOf("/", "C:\\", "")))
        assertEquals("/a/b", HomePath.hide("/a/b", null))
        assertEquals("~/x", HomePath.plain("/home/user/x", "/home/user"))
        assertEquals("/a/b", HomePath.plain("/a/b", "/"))
    }

    @Test
    fun `the longest folder counts`() {
        assertEquals("~/x ~/y", HomePath.hide("/home/user/box/x /home/user/y", HomePath.pattern(listOf("/home/user", "/home/user/box"))))
    }

    @Test
    fun `long runs of slashes end soon`() {
        val text = "\\".repeat(200_000) + "/".repeat(200_000) + "%25".repeat(50_000)
        assertEquals(text, hide("/home/user", text))
    }

    @Test
    @EnabledOnOs(OS.LINUX, OS.MAC)
    fun `links to the home folder`(@TempDir dir: Path) {
        val root = dir.toRealPath()
        val real = Files.createDirectories(root.resolve("var/user"))
        val linked = Files.createSymbolicLink(root.resolve("home"), root.resolve("var")).resolve("user")
        val short = Files.createSymbolicLink(root.resolve("USER~1"), real)
        Files.createDirectories(real.resolve("tmp"))
        val homes = HomePath.homes(mapOf("TMPDIR" to "$short/tmp"), mapOf("user.home" to "$linked")::get)
        assertEquals(setOf("$linked", "$real", "$short"), homes)
        assertEquals(emptySet(), HomePath.homes(mapOf("HOME" to "relative"), { null }))
    }

    @Test
    fun `the reports have no home folder`() {
        val home = System.getProperty("user.home")
        val error = IllegalStateException("$home/a", java.io.IOException("file:$home/b"))
        val report = CrashReport("Failed in $home/c", error)
        report.section("Test")["Path"] = home.replace("/", "\\/")
        val other = CrashReportBuilder().apply {
            this += object : CrashSection("Test", arrayOf("Path" to "$home/d", "Options" to listOf("-Da=$home/e", "--home=$home"))) {}
        }.build()
        for (text in listOf(report.text(), other)) {
            assertFalse(home in text, text)
            assertFalse(home.replace("/", "\\/") in text, text)
        }
        assertTrue("IllegalStateException: ~/a" in report.text(), report.text())
        assertTrue("Caused by: java.io.IOException: file:~/b" in report.text(), report.text())
        assertTrue("-Da=~/e" in other, other)
    }
}
