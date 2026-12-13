/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URLClassLoader
import java.util.*
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream

/** A client running from build/install keeps its jars open while installDist replaces them (build.gradle.kts). */
@DisabledOnOs(OS.WINDOWS)
class InstallReplaceTest {
    @TempDir
    lateinit var dir: File

    class First
    class Second

    private fun Class<*>.path() = name.replace('.', '/') + ".class"

    private fun jar(padding: Int): ByteArray {
        val bytes = ByteArrayOutputStream()
        JarOutputStream(bytes).use {
            it.putNextEntry(JarEntry("padding")); it.write(ByteArray(padding).apply { Random(0).nextBytes(this) }); it.closeEntry()
            for (type in arrayOf(First::class.java, Second::class.java)) {
                it.putNextEntry(JarEntry(type.path())); it.write(type.getResourceAsStream("/" + type.path())!!.readBytes()); it.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    private fun running(): Pair<File, URLClassLoader> {
        val file = dir.resolve("install/lib/libreblock.jar")
        file.parentFile.mkdirs()
        file.writeBytes(jar(0))
        val loader = URLClassLoader(arrayOf(file.toURI().toURL()), null)
        loader.loadClass(First::class.java.name)
        return Pair(file, loader)
    }

    @Test
    fun `rewriting in place breaks the running client`() {
        val (file, loader) = running()
        loader.use {
            file.writeBytes(jar(4096))
            assertThrows<ClassNotFoundException> { it.loadClass(Second::class.java.name) }
        }
    }

    @Test
    fun `replacing keeps the running client loading classes`() {
        val (file, loader) = running()
        loader.use {
            dir.resolve("install").deleteRecursively()
            file.parentFile.mkdirs()
            file.writeBytes(jar(4096))
            assertEquals(Second::class.java.name, it.loadClass(Second::class.java.name).name)
        }
    }
}
