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

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.libreblock.packaging.PackageFloors.Companion.VERSIONS
import org.libreblock.packaging.PackageFloors.Companion.version
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

/** Of the built packages: runs with `./gradlew packageTest`. */
class BundledNativesTest {
    private val target = when (val name = System.getProperty("libreblock.architecture")) {
        "AMD64" -> Target("amd64", 62, 4096, "linux/x64", "x86_64", "x86_64", "x86-64", "amd64")
        "AARCH64" -> Target("arm64", 183, 65536, "linux/arm64", "aarch_64", "arm64", "aarch64", "aarch64") // there are kernels with pages of 64 KiB
        else -> error("No Linux packages for $name")
    }

    private val floors = PackageFloors(target.name)

    private fun check(data: ByteArray, name: String) {
        assertTrue(data.isElf() && data.size >= 64, "$name is not an ELF file")
        assertEquals(2, data[4].toInt(), "$name is not 64-bit")
        val elf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(target.machine, elf.getShort(18).toInt(), "$name is for another architecture")
        val headers = List(elf.getShort(56).toInt()) { elf.getLong(32).toInt() + elf.getShort(54) * it }.filter { elf.getInt(it) == LOAD }
        assertTrue(headers.isNotEmpty(), "$name has no loadable segments")
        for (header in headers) {
            val (offset, address, alignment) = listOf(8, 16, 48).map { elf.getLong(header + it) }
            assertTrue(alignment >= target.page && (offset - address) % target.page == 0L, "$name can not be mapped with pages of ${target.page}")
        }

        val text = String(data, Charsets.ISO_8859_1)
        for ((symbols, limit) in listOf("GLIBC" to floors.glibc, "GLIBCXX" to floors.glibcxx, "CXXABI" to floors.cxxabi)) {
            val needed = Regex("""\b${symbols}_(\d+(?:\.\d+)+)\b""").findAll(text).map { version(it.groupValues[1]) }.maxWithOrNull(VERSIONS) ?: continue
            assertTrue(VERSIONS.compare(needed, limit) <= 0, "$name needs ${symbols}_${needed.joinToString(".")}, the packages declare ${limit.joinToString(".")}")
        }
        if ("\u0000GLIBC_ABI_DT_RELR\u0000" in text) assertTrue(VERSIONS.compare(floors.glibc, listOf(2, 36)) >= 0, "$name needs the glibc 2.36, the packages declare ${floors.glibc.joinToString(".")}")
        // 1.25.1 can crash on ARM when the client ends
        if (name.endsWith("/libopenal.so")) assertTrue(VERSIONS.compare(version(Regex("""ALSOFT ([\d.]+)""").find(text)!!.groupValues[1]), listOf(1, 25, 2)) >= 0, name)
    }

    @Test
    fun `the deb asks for a GCC that has the library it declares`() = floors.checkGcc()

    private fun checkJars(jars: List<File>) {
        val natives = mutableSetOf<String>()
        for (jar in jars) ZipFile(jar).use { zip ->
            for (entry in zip.entries()) {
                if (!NATIVE.containsMatchIn(entry.name)) continue
                check(zip.getInputStream(entry).use { it.readBytes() }, "${jar.name}!${entry.name}")
                natives += entry.name
            }
        }
        val missing = target.natives.filter { start -> natives.none { it.startsWith(start) } }
        assertEquals(emptyList<String>(), missing)
    }

    @Test
    fun `the fat jar has the natives of its target and no others`() = checkJars(listOf(File(System.getProperty("libreblock.fatJar"))))

    @Test
    fun `the runtime image has the natives of its target and no others`() {
        val path = System.getProperty("libreblock.runtimeImage")
        assumeTrue(path != null, "jlink makes the image only for this machine")
        val image = File(path!!)
        checkJars(image.resolve("lib").listFiles { file -> file.extension == "jar" }!!.toList())

        val files = image.resolve("runtime").walk().filter(File::isFile).filter { file -> file.inputStream().use { it.readNBytes(4) }.isElf() }.toList()
        assertTrue(files.any { it.name == "java" } && files.any { it.name == "libjvm.so" }, files.toString())
        for (file in files) check(file.readBytes(), file.path)
    }

    private class Target(val name: String, val machine: Int, val page: Long, lwjgl: String, netty: String, jline: String, jna: String, zstd: String) {
        val natives = listOf("liblwjgl.so", "glfw/libglfw.so", "opengl/liblwjgl_opengl.so", "openal/libopenal.so", "freetype/libfreetype.so",
            "stb/liblwjgl_stb.so", "shaderc/libshaderc.so", "spvc/libspirv-cross.so").map { "$lwjgl/org/lwjgl/$it" } + listOf(
            "META-INF/native/libnetty_transport_native_epoll_$netty.so", "org/jline/nativ/Linux/$jline/libjlinenative.so",
            "com/sun/jna/linux-$jna/libjnidispatch.so", "linux/$zstd/libzstd-jni-",
        )
    }

    private companion object {
        const val LOAD = 1
        val NATIVE = Regex("""\.(?:so(?:\.\d+)*|dll|jnilib|dylib)$""")
        fun ByteArray.isElf() = size >= 4 && this[0] == 0x7F.toByte() && String(this, 1, 3, Charsets.ISO_8859_1) == "ELF"
    }
}
