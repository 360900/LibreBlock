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

package org.libreblock.packaging

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class PackageFilesTest {

    @Test
    fun `the rpm depends on xargs, the start script needs it`() {
        val rpm = File("packaging/linux/nfpm.yaml").readText().substringAfter("  rpm:\n")
        assertTrue("findutils" in rpm, rpm)
    }

    @Test
    fun `a flatpak opens windows with X11 and with Wayland alone`() {
        val manifest = File("packaging/flatpak/org.libreblock.LibreBlock.yml").readText()
        for (socket in listOf("x11", "wayland")) assertTrue("  - --socket=$socket " in manifest, socket)
    }

    @Test
    fun `the libraries of the windows are dependencies`() { // of Java's desktop classes and GLFW, which load them by themselves
        val (deb, rpm) = File("packaging/linux/nfpm.yaml").readText().substringAfter("  deb:\n").split("  rpm:\n")
        for (library in listOf(
            "libx11-6", "libxext6", "libxrender1", "libxi6", "libxtst6", "libfontconfig1", "libxcursor1", "libxrandr2", "libxkbcommon0",
            "libwayland-client0", "libegl1",
        )) assertTrue(library in deb, library)
        for (library in listOf(
            "libX11.so.6", "libXext.so.6", "libXrender.so.1", "libXi.so.6", "libXtst.so.6", "libfontconfig.so.1", "libXcursor.so.1",
            "libXrandr.so.2", "libxkbcommon.so.0", "libwayland-client.so.0", "libEGL.so.1",
        )) assertTrue("$library()(64bit)" in rpm, library)
    }

    @Test
    fun `the rpm brings a font`() { // Java draws no text without one, and openSUSE's fontconfig has none
        val rpm = File("packaging/linux/nfpm.yaml").readText().substringAfter("  rpm:\n").substringAfter("depends: [").substringBefore("]\n")
        assertTrue("font(cantarell)" in rpm, rpm)
    }

    @Test
    fun `the bundled Java has the modules that are used`() {
        val modules = File("build.gradle.kts").readText().substringAfter("val JLINK_MODULES").substringBefore("\n)")
        for (module in listOf("java.desktop", "java.net.http", "java.compiler", "jdk.crypto.ec", "jdk.unsupported")) assertTrue("\"$module\"" in modules, module)
        assertFalse("java.scripting" in modules, modules) // only JavaFX had scripts
    }

    @Test
    fun `the packages name the program that opens pages and folders`() {
        val (deb, rpm) = File("packaging/linux/nfpm.yaml").readText().substringAfter("  deb:\n").split("  rpm:\n")
        for (list in listOf(deb, rpm)) assertTrue("xdg-utils" in list.substringAfter("recommends: [").substringBefore(']'), list)
        for (name in listOf("libreblock", "libreblock-bin")) {
            assertTrue("\noptdepends=('xdg-utils: " in File("packaging/aur/$name/PKGBUILD").readText(), name)
        }
    }

    @Test
    fun `the data of the AUR packages follows their recipes`() {
        for (name in listOf("libreblock", "libreblock-bin")) {
            val recipe = File("packaging/aur/$name/PKGBUILD").readText()
            val data = File("packaging/aur/$name/.SRCINFO").readLines()
            val variables = Regex("(?m)^(\\w+)=([^(\"\n]+|\"[^\"\n]*\")$").findAll(recipe).associate { it.groupValues[1] to it.groupValues[2].trim('"') }
            fun fill(text: String): String = Regex("\\$\\{?(\\w+)}?").replace(text) { fill(variables.getValue(it.groupValues[1])) }
            fun written(key: String) = data.filter { it.trim().startsWith("$key = ") }.map { it.substringAfter(" = ") }
            for (key in listOf("pkgver", "pkgrel", "pkgdesc", "url")) assertEquals(listOf(fill(variables.getValue(key))), written(key), "$name: $key")
            val lists = Regex("(?m)^(\\w+)=\\(([^)]*)\\)$").findAll(recipe).associate { list ->
                list.groupValues[1] to Regex("'([^']*)'|\"([^\"]*)\"").findAll(list.groupValues[2]).map { it.groupValues[1].ifEmpty { fill(it.groupValues[2]) } }.toList()
            }
            assertTrue(listOf("depends", "optdepends", "source", "sha256sums").all { it in lists }, "$name: ${lists.keys}")
            for ((key, values) in lists) assertEquals(values, written(key), "$name: $key")
        }
    }

    @Test
    fun `the release jar uses the classes for newer java of its libraries`() {
        val task = File("build.gradle.kts").readText().substringAfter("tasks.register(\"fatJar\"").substringBefore("duplicatesStrategy")
        assertTrue("\"Multi-Release\"" in task, task)
    }

    @Test
    fun `every package has the licence`() {
        for (path in listOf("packaging/linux/nfpm.yaml", "packaging/appimage/build.sh", "packaging/aur/libreblock/PKGBUILD", "packaging/aur/libreblock-bin/PKGBUILD")) assertTrue("LICENSE.md" in File(path).readText(), path)
    }
}
