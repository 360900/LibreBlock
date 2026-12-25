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

package org.libreblock.modding.loader.phase

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import org.libreblock.modding.loader.ModLoader
import org.libreblock.modding.loader.phase.mods.CircleMain
import org.libreblock.modding.loader.phase.mods.LibraryMain
import org.libreblock.modding.loader.phase.mods.LibraryPart
import org.libreblock.modding.loader.phase.mods.UserMain
import org.libreblock.modding.loader.phase.mods.UserPart
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import kotlin.concurrent.thread

/** Mods in jars of their own that use each other's classes. */
@Test(groups = ["mods"])
class LinkedModsTest {
    private class Jar(val name: String, val main: Class<*>, val classes: List<Class<*>>, val packages: String = "")

    /** The client itself has the classes too, so the jars get them in a package of the same length that it does not have. */
    private fun String.moved() = replace("phase/mods/", "phase/modz/").replace("phase.mods.", "phase.modz.")

    private fun write(folder: File, jar: Jar) {
        JarOutputStream(File(folder, "${jar.name}.jar").outputStream()).use { out ->
            fun entry(name: String, data: ByteArray) {
                out.putNextEntry(JarEntry(name))
                out.write(data)
                out.closeEntry()
            }
            for (type in jar.classes + jar.main) {
                val path = type.name.replace('.', '/') + ".class"
                val data = type.classLoader.getResourceAsStream(path)!!.use { it.readBytes() }
                entry(path.moved(), String(data, StandardCharsets.ISO_8859_1).moved().toByteArray(StandardCharsets.ISO_8859_1))
            }
            entry("manifest.json", """{"name":"${jar.name}","version":"1","main":"${jar.main.name.moved()}"${jar.packages}}""".toByteArray())
        }
    }

    private fun load(vararg jars: Jar): List<String> {
        val folder = Files.createTempDirectory("libreblock-linked-mods").toFile()
        try {
            for (jar in jars) write(folder, jar)
            LoadOrder.log.clear()
            ModLoader.mods.clear()
            val phase = LoadingPhase("linked")
            phase::class.java.getFieldOrNull("path")!!.forceSet(phase, folder)
            val loading = thread(isDaemon = true) { phase.load() }
            loading.join(TimeUnit.SECONDS.toMillis(30))
            assertTrue(!loading.isAlive, "loading hangs")
            return LoadOrder.log.toList()
        } finally {
            folder.deleteRecursively()
        }
    }

    private val library = Jar("library", LibraryMain::class.java, listOf(LibraryPart::class.java))
    private fun user(packages: String) = Jar("user", UserMain::class.java, listOf(UserPart::class.java), packages)
    private val mods get() = ModLoader.mods.mods.keys
    private fun loader(name: String) = ModLoader.mods[name]!!.classLoader

    fun `a mod uses the classes of the mod it depends on`() {
        assertEquals(load(library, user(""","packages":{"depends":["library"]}""")), listOf("init library", "user has the library part"))
        assertEquals(mods, setOf("library", "user"))
        val part = LibraryPart::class.java.name.moved()
        assertSame(loader("user").loadClass(part), loader("library").loadClass(part))
        assertNotSame(loader("user").loadClass(part), LibraryPart::class.java)
        assertThrows(ClassNotFoundException::class.java) { loader("library").loadClass(UserPart::class.java.name.moved()) }
    }

    fun `a mod is found by what it provides`() {
        val library = Jar("library", LibraryMain::class.java, listOf(LibraryPart::class.java), ""","packages":{"provides":["parts"]}""")
        assertEquals(load(library, user(""","packages":{"depends":["parts"]}""")), listOf("init library", "user has the library part"))
    }

    fun `a mod does not get the classes of one it does not declare`() {
        assertEquals(load(library, user("")), listOf("init library"))
        assertEquals(mods, setOf("library"))
    }

    fun `a mod does not get what the mod it depends on depends on`() {
        val middle = Jar("middle", LibraryMain::class.java, emptyList(), ""","packages":{"depends":["library"]}""")
        load(library, middle, user(""","packages":{"depends":["middle"]}"""))
        assertEquals(mods, setOf("library", "middle"))
    }

    fun `mods that need each other use each other's classes`() {
        val circle = Jar("library", CircleMain::class.java, listOf(LibraryPart::class.java), ""","packages":{"depends":["user"]}""")
        assertEquals(load(circle, user(""","packages":{"depends":["library"]}""")).toSet(), setOf("library has the user part", "user has the library part"))
        assertEquals(mods, setOf("library", "user"))
        assertThrows(ClassNotFoundException::class.java) { loader("user").loadClass("org.libreblock.nowhere.Missing") }
        assertTrue(loader("user").isRegisteredAsParallelCapable)
    }

    fun `a mod without the mod it needs is refused`() {
        assertEquals(load(user(""","packages":{"depends":["library"]}""")), emptyList<String>())
        assertEquals(mods, emptySet<String>())
    }
}
