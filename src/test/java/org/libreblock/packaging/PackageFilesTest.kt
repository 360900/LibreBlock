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
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.TimeUnit

class PackageFilesTest {
    /** Git may have changed the ends of the lines on Windows. */
    private fun read(path: String) = File(path).readText().replace("\r\n", "\n")

    @Test
    @EnabledOnOs(OS.LINUX)
    fun `the AppImage launcher preserves inherited descriptors and the client's input`(@TempDir dir: File) {
        val launcher = dir.resolve("bin/libreblock").apply { parentFile.mkdirs() }
        File("packaging/linux/libreblock.sh").copyTo(launcher)
        dir.resolve("lib/libreblock/bin/libreblock").apply {
            parentFile.mkdirs()
            writeText("#!/bin/sh\nset -e\nread -r mount <&3\nread -r other <&9\nread -r input\nprintf '%s\\n' \"\$mount\" \"\$other\" \"\$input\"\n")
            setExecutable(true)
        }
        val mount = dir.resolve("mount").apply { writeText("mount stays open\n") }
        val other = dir.resolve("other").apply { writeText("other stays open\n") }
        val process = ProcessBuilder("sh", "-c", "exec 3<\"\$1\" 9<\"\$2\"; exec sh \"\$3\"", "sh", mount.path, other.path, launcher.path).apply {
            environment()["APPIMAGE"] = dir.resolve("LibreBlock.AppImage").path
            environment()["XDG_RUNTIME_DIR"] = dir.path
            redirectErrorStream(true)
        }.start()
        try {
            process.outputStream.bufferedWriter().use { it.write("client input\n") }
            assertTrue(process.waitFor(10, TimeUnit.SECONDS))
            val output = process.inputStream.bufferedReader().readLines()
            assertEquals(0, process.exitValue(), output.toString())
            assertEquals(listOf("mount stays open", "other stays open", "client input"), output)
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
    }

    @Test
    fun `the rpm depends on xargs, the start script needs it`() {
        val rpm = read("packaging/linux/nfpm.yaml").substringAfter("  rpm:\n")
        assertTrue("findutils" in rpm, rpm)
    }

    @Test
    fun `a flatpak opens windows with X11 and with Wayland alone`() {
        val manifest = read("packaging/flatpak/org.libreblock.LibreBlock.yml")
        for (socket in listOf("x11", "wayland")) assertTrue("  - --socket=$socket " in manifest, socket)
    }

    @Test
    fun `the libraries of the windows are dependencies`() { // of Java's desktop classes and GLFW, which load them by themselves
        val (deb, rpm) = read("packaging/linux/nfpm.yaml").substringAfter("  deb:\n").split("  rpm:\n")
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
    fun `the packages need the libraries of C and C++ in the versions of the natives`() { // packageTest compares them with the natives
        val (deb, rpm) = read("packaging/linux/nfpm.yaml").substringAfter("  deb:\n").split("  rpm:\n")
        fun dependencies(section: String) = section.substringAfter("depends: [").substringBefore("]\n").split(',').map { it.trim() }
        // YAML takes no braces in a list without quotes
        for (library in listOf("\"libc6 (>= \${GLIBC})\"", "libgcc-s1", "\"libstdc++6 (>= \${GCC})\"")) assertTrue(library in dependencies(deb), library)
        for (library in listOf("\"libc.so.6(GLIBC_\${GLIBC})(64bit)\"", "libgcc_s.so.1()(64bit)", "\"libstdc++.so.6(GLIBCXX_\${GLIBCXX})(64bit)\"", "\"libstdc++.so.6(CXXABI_\${CXXABI})(64bit)\"")) {
            assertTrue(library in dependencies(rpm), library)
        }
    }

    @Test
    fun `the deb asks for a GCC that has the library the rpm asks for`() {
        for (architecture in listOf("amd64", "arm64")) PackageFloors(architecture).checkGcc()
    }

    @Test
    fun `the licences name the release of the AppImage's start program`() {
        val release = Regex("""(?m)^runtime=(\w+)$""").find(read("packaging/appimage/build.sh"))!!.groupValues[1]
        assertTrue("\"https://github.com/AppImage/type2-runtime/tree/$release\"" in read("licenses/components.json"), release)
    }

    @Test
    fun `the workflows run nothing that can change under them, and only the release may write`() {
        for (file in File(".github/workflows").listFiles()!!) {
            val text = read(file.path)
            for (action in Regex("""uses: (\S+)""").findAll(text)) assertTrue(Regex("""@[0-9a-f]{40}$""").containsMatchIn(action.groupValues[1]), action.value)
            assertFalse("/continuous/" in text, file.name)
            for (image in Regex("""(?m)^ +image: (.+)$""").findAll(text)) assertTrue(Regex("""@sha256:[0-9a-f]{64}$""").containsMatchIn(image.groupValues[1]), image.value)
            assertFalse("trusted=yes" in text || "sources.list" in text, file.name) // what other repositories have can change
            val lines = text.lines()
            for ((index, line) in lines.withIndex()) if ("curl " in line) assertTrue("| sha256sum -c -" in lines[index + 1], line)
            val (common, jobs) = text.split("\njobs:\n")
            assertTrue("\npermissions:\n  contents: read\n" in common, file.name)
            val writing = Regex("""(?m)^  (\w[\w-]*):\n(?:(?:   .*)?\n)*?    permissions:\n      contents: write$""").findAll(jobs).map { it.groupValues[1] }.toList()
            assertEquals(if (file.name == "release.yml") listOf("release") else emptyList(), writing, file.name)
            assertEquals(writing.size, text.split(": write").size - 1, file.name)
        }
    }

    @Test
    fun `the flatpak sources follow the lwjgl version`() {
        val version = File("gradle.properties").readLines().first { it.startsWith("lwjgl.version=") }.substringAfter('=')
        for (arch in listOf("x86_64", "aarch64")) {
            val urls = Regex(""""url": "([^"]+)"""").findAll(read("packaging/flatpak/sources/libreblock-$arch.json")).map { it.groupValues[1] }
            val lwjgl = urls.filter { "/org/lwjgl/" in it }.toList()
            assertTrue(lwjgl.isNotEmpty(), arch)
            for (url in lwjgl) assertTrue("/$version/" in url && "-$version" in url, "$arch pins $url")
        }
    }

    @Test
    fun `the rpm brings a font`() { // Java draws no text without one, and openSUSE's fontconfig has none
        val rpm = read("packaging/linux/nfpm.yaml").substringAfter("  rpm:\n").substringAfter("depends: [").substringBefore("]\n")
        assertTrue("font(cantarell)" in rpm, rpm)
    }

    @Test
    fun `the bundled Java has the modules that are used`() {
        val modules = read("build.gradle.kts").substringAfter("val JLINK_MODULES").substringBefore("\n)")
        for (module in listOf("java.desktop", "java.net.http", "java.compiler", "jdk.crypto.ec", "jdk.unsupported")) assertTrue("\"$module\"" in modules, module)
        assertFalse("java.scripting" in modules, modules) // only JavaFX had scripts
    }

    @Test
    fun `the packages name the program that opens pages and folders`() {
        val (deb, rpm) = read("packaging/linux/nfpm.yaml").substringAfter("  deb:\n").split("  rpm:\n")
        for (list in listOf(deb, rpm)) assertTrue("xdg-utils" in list.substringAfter("recommends: [").substringBefore(']'), list)
        for (name in listOf("libreblock", "libreblock-bin")) {
            assertTrue("\noptdepends=('xdg-utils: " in read("packaging/aur/$name/PKGBUILD"), name)
        }
    }

    @Test
    fun `the data of the AUR packages follows their recipes`() {
        for (name in listOf("libreblock", "libreblock-bin")) {
            val recipe = read("packaging/aur/$name/PKGBUILD")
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
        val task = read("build.gradle.kts").substringAfter("tasks.register(\"fatJar\"").substringBefore("duplicatesStrategy")
        assertTrue("\"Multi-Release\"" in task, task)
    }

    @Test
    fun `every package has the licence`() {
        for (path in listOf("packaging/linux/nfpm.yaml", "packaging/appimage/build.sh", "packaging/aur/libreblock/PKGBUILD", "packaging/aur/libreblock-bin/PKGBUILD")) assertTrue("LICENSE.md" in read(path), path)
    }
}
