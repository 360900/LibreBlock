/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.packaging

import de.bixilon.kutil.os.Architectures
import de.bixilon.kutil.os.PlatformInfo
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** packaging/linux/build.sh with an nfpm that only writes down what it was told, and an image with LWJGL's natives for this machine. */
@EnabledOnOs(OS.LINUX)
class LinuxBuildTest {
    @TempDir
    lateinit var dir: File
    private val architecture = if (PlatformInfo.ARCHITECTURE == Architectures.AARCH64) "arm64" else "amd64"
    private val script get() = dir.resolve("packaging/linux/build.sh")
    private val recipe get() = dir.resolve("packaging/linux/nfpm.yaml")

    @BeforeEach
    fun prepare() {
        for (program in listOf("readelf", "unzip")) assumeTrue(System.getenv("PATH").split(':').any { File(it, program).canExecute() }, "$program is needed")
        for (name in listOf("build.sh", "nfpm.yaml")) File("packaging/linux/$name").copyTo(dir.resolve("packaging/linux/$name"))
        val natives = System.getProperty("java.class.path").split(File.pathSeparator).map(::File).filter { "-natives-linux" in it.name && it.name.startsWith("lwjgl") }
        assertTrue(natives.isNotEmpty())
        for (jar in natives) jar.copyTo(dir.resolve("build/image/libreblock/lib/${jar.name}"))
        dir.resolve("bin").mkdirs()
        dir.resolve("bin/nfpm").apply { writeText("#!/bin/sh\necho \"\$VERSION \$ARCH \$GLIBC \$GLIBCXX \$GCC \$*\" >> calls\n"); setExecutable(true) }
    }

    private fun build(architecture: String = this.architecture): Pair<Int, String> {
        val process = ProcessBuilder("sh", script.path, "1.2.3", architecture, "out").directory(dir).redirectErrorStream(true).apply {
            environment() += "PATH" to "${dir.path}/bin:${System.getenv("PATH")}"
        }.start()
        val output = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(30, TimeUnit.SECONDS))
        return process.exitValue() to output
    }

    private fun fails(architecture: String = this.architecture, vararg said: String) {
        val (code, output) = build(architecture)
        assertEquals(1, code, output)
        for (text in said) assertTrue(text in output, output)
        assertFalse(dir.resolve("calls").exists())
    }

    private fun File.replace(pattern: String, value: String) {
        val text = readText()
        writeText(text.replace(Regex(pattern), value).also { check(it != text) { pattern } })
    }

    @Test
    fun `natives that need no more than declared are packaged`() {
        assertEquals(0 to "", build())
        val floors = PackageFloors(architecture)
        val calls = dir.resolve("calls").readLines()
        assertEquals(listOf("deb", "rpm"), calls.map { it.substringAfter(" -p ").substringBefore(' ') })
        val start = "1.2.3 $architecture ${floors.glibc.joinToString(".")} ${floors.glibcxx.joinToString(".")} "
        for (call in calls) assertTrue(call.startsWith(start), call)
    }

    @Test
    fun `a newer C library than declared is refused`() {
        script.replace("""\bGLIBC=[\d.]+""", "GLIBC=2.3")
        fails(said = arrayOf("needs GLIBC_", "the packages declare 2.3", "portable JDK"))
    }

    @Test
    fun `a newer C++ library than declared is refused`() {
        script.replace("""\bGLIBCXX=[\d.]+""", "GLIBCXX=3.4.9")
        fails(said = arrayOf("needs GLIBCXX_3.4.", "the packages declare 3.4.9"))
    }

    @Test
    fun `a library that is no dependency is refused`() {
        recipe.replace("""libstdc\+\+\.so\.6""", "libother.so.6")
        fails(said = arrayOf("needs libstdc++.so.6, which the packages do not declare"))
    }

    @Test
    fun `an image without natives is refused`() {
        dir.resolve("build").deleteRecursively()
        dir.resolve("build/image/libreblock/lib").mkdirs()
        fails()
    }
}
