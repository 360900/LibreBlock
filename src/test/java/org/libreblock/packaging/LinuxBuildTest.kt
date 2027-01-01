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
import java.util.zip.ZipFile
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** packaging/linux/build.sh with an nfpm that only writes down what it was told, and an image with LWJGL's natives for this machine and the programs of its Java. */
@EnabledOnOs(OS.LINUX)
class LinuxBuildTest {
    @TempDir
    lateinit var dir: File
    private val architecture = if (PlatformInfo.ARCHITECTURE == Architectures.AARCH64) "arm64" else "amd64"
    private val script get() = dir.resolve("packaging/linux/build.sh")
    private val recipe get() = dir.resolve("packaging/linux/nfpm.yaml")
    private val natives = System.getProperty("java.class.path").split(File.pathSeparator).map(::File).filter { "-natives-linux" in it.name && it.name.startsWith("lwjgl") }
    private val java get() = dir.resolve("build/image/libreblock/runtime/bin/java")
    private val jvm get() = dir.resolve("build/image/libreblock/runtime/lib/server/libjvm.so")

    @BeforeEach
    fun prepare() {
        for (program in listOf("readelf", "unzip")) assumeTrue(System.getenv("PATH").split(':').any { File(it, program).canExecute() }, "$program is needed")
        for (name in listOf("build.sh", "nfpm.yaml")) File("packaging/linux/$name").copyTo(dir.resolve("packaging/linux/$name"))
        assertTrue(natives.isNotEmpty())
        for (jar in natives) jar.copyTo(dir.resolve("build/image/libreblock/lib/${jar.name}"))
        // small ones of LWJGL in place of those of the Java that runs this, which may need more than the packages declare
        val library = native("lwjgl-stb-")
        for (file in listOf(java, jvm)) file.apply { parentFile.mkdirs(); writeBytes(library) }
        java.setExecutable(true)
        dir.resolve("bin").mkdirs()
        dir.resolve("bin/nfpm").apply { writeText("#!/bin/sh\necho \"\$VERSION \$ARCH \$GLIBC \$GLIBCXX \$CXXABI \$GCC \$*\" >> calls\n"); setExecutable(true) }
    }

    /** The library in the jar [name]. */
    private fun native(name: String) = ZipFile(natives.first { it.name.startsWith(name) }).use { zip ->
        zip.getInputStream(zip.entries().asSequence().first { it.name.endsWith(".so") }).use { it.readBytes() }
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
        val start = "1.2.3 $architecture ${floors.glibc.joinToString(".")} ${floors.glibcxx.joinToString(".")} ${floors.cxxabi.joinToString(".")} "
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
    fun `a newer ABI of C++ than declared is refused`() {
        script.replace("""\bCXXABI=[\d.]+""", "CXXABI=1.3.4")
        fails(said = arrayOf("needs CXXABI_1.3.", "the packages declare 1.3.4"))
    }

    @Test
    fun `a library that is no dependency is refused, for each format`() {
        val text = recipe.readText()
        for ((entry, format) in listOf(""""libstdc\+\+6 [^"]*"""" to "deb", """"libstdc\+\+\.so\.6\(GLIBCXX[^"]*"""" to "rpm", """"libstdc\+\+\.so\.6\(CXXABI[^"]*"""" to "rpm")) {
            recipe.writeText(text)
            recipe.replace(entry, "other")
            fails(said = arrayOf("needs libstdc++.so.6, which the $format does not declare"))
        }
    }

    @Test
    fun `a dependency without the version is refused`() {
        recipe.replace(""""libc6 [^"]*"""", "libc6")
        fails(said = arrayOf("needs libc.so.6, which the deb does not declare"))
    }

    @Test
    fun `a recommended library is no dependency`() {
        recipe.replace("""libgcc-s1, """, "")
        recipe.replace("""recommends: \[libpulse0""", "recommends: [libgcc-s1, libpulse0")
        recipe.replace("""libgcc_s\.so\.1\(\)\(64bit\),""", "")
        recipe.replace("""recommends: \[libpulse\.so""", "recommends: [libgcc_s.so.1()(64bit), libpulse.so")
        fails(said = arrayOf("needs libgcc_s.so.1, which the deb does not declare", "needs libgcc_s.so.1, which the rpm does not declare"))
    }

    @Test
    fun `an image without the programs of Java is refused`() {
        for (file in listOf(java, jvm)) {
            val data = file.readBytes()
            file.delete()
            fails(said = arrayOf(file.name))
            file.writeText("#!/bin/sh\n") // no program
            file.setExecutable(true)
            fails(said = arrayOf("${file.name} is missing, broken or not for $architecture"))
            file.writeBytes(data.copyOf(data.size / 2))
            fails(said = arrayOf("${file.name} is missing, broken or not for $architecture"))
            file.writeBytes(data)
        }
        java.setExecutable(false)
        fails(said = arrayOf("java can not be started"))
        java.setExecutable(true)
        assertEquals(0 to "", build())
    }

    @Test
    fun `a Java for another architecture is refused`() {
        fails(if (architecture == "amd64") "arm64" else "amd64", "java is missing, broken or not for ")
        for (file in listOf(java, jvm)) {
            val data = file.readBytes()
            file.writeBytes(data.foreign())
            fails(said = arrayOf("${file.name} is missing, broken or not for $architecture"))
            file.writeBytes(data)
        }
    }

    @Test
    fun `any other library for another architecture is refused`() {
        val library = jvm.resolveSibling("libother.so").apply { writeBytes(jvm.readBytes().foreign()) }
        fails(said = arrayOf("/${library.name} is for "))
    }

    /** The same file, for the other architecture. */
    private fun ByteArray.foreign() = copyOf().also { it[MACHINE] = if (architecture == "amd64") AARCH64 else X86_64 }

    @Test
    fun `only the sound of Java may need a library that is no dependency`() {
        val library = native("lwjgl-spvc-")
        val name = "libstdc++.so.6\u0000".toByteArray()
        val index = (0..library.size - name.size).first { start -> name.indices.all { library[start + it] == name[it] } }
        "libasound.so.2".toByteArray().copyInto(library, index)
        val file = dir.resolve("build/image/libreblock/runtime/lib/libjsound.so").apply { writeBytes(library) }
        assertEquals(0 to "", build())
        dir.resolve("calls").delete()
        file.renameTo(file.resolveSibling("libother.so"))
        fails(said = arrayOf("libother.so needs libasound.so.2, which the deb does not declare", "libother.so needs libasound.so.2, which the rpm does not declare"))
    }

    @Test
    fun `an image without natives is refused`() {
        dir.resolve("build/image/libreblock/lib").apply { deleteRecursively(); mkdirs() }
        fails()
    }

    private companion object {
        /** Of an ELF file: the byte with its architecture. */
        const val MACHINE = 18
        const val X86_64: Byte = 62
        const val AARCH64: Byte = 183.toByte()
    }
}
