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

import org.junit.jupiter.api.Test
import org.libreblock.util.json.Jackson
import java.io.File
import java.util.zip.ZipFile
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The sources in licenses/components.json are those of the natives that LWJGL brings. */
class NativeSourcesTest {
    private val sources = Jackson.MAPPER.readTree(File("licenses/components.json")).filter { component -> component["inside"]?.any { it.asText().startsWith("org.lwjgl:") } == true }
        .associate { it["name"].asText() to it["source"].asText() }
    private val jars = System.getProperty("java.class.path").split(File.pathSeparator).filter { "-natives-" in it && File(it).name.startsWith("lwjgl") }.map(::File)

    /** The content of each file with [ending] in the jars, by the name of its library. */
    private fun read(ending: Regex) = jars.flatMap { jar ->
        ZipFile(jar).use { zip ->
            zip.entries().asSequence().filter { ending.containsMatchIn(it.name) }.map { entry ->
                val name = entry.name.substringAfterLast('/').substringBefore('.').lowercase().removePrefix("lib")
                name to zip.getInputStream(entry).use { String(it.readBytes(), Charsets.ISO_8859_1) }
            }.toList()
        }
    }.toMap()

    private val commits = read(Regex("""\.git$""")).mapValues { it.value.trim() }

    @Test
    fun `the links name the commits in the jars`() {
        val libraries = mapOf("freetype" to "FreeType", "glfw" to "GLFW", "openal" to "OpenAL Soft", "shaderc" to "Shaderc", "spirv-cross" to "SPIRV-Cross")
        assertTrue(commits.keys.containsAll(libraries.keys), "$jars: $commits")
        for ((library, name) in libraries) assertEquals(commits[library], sources.getValue(name).substringAfterLast('/'), name)
        for (name in listOf("fmt", "Guidelines Support Library")) assertTrue("/${commits["openal"]}/" in sources.getValue(name), name)
    }

    @Test
    fun `the links name the versions inside freetype`() {
        val freetype = read(Regex("""\.(?:so|dll|dylib)$""")).getValue("freetype")
        fun linked(name: String) = sources.getValue(name).substringAfterLast('/').removePrefix("v")
        for (name in listOf("libpng", "HarfBuzz")) {
            assertTrue(Regex("""(?<![\d.])${Regex.escape(linked(name))}(?![\d.])""").containsMatchIn(freetype), "$name ${linked(name)}")
        }
        val markers = mapOf("libpng" to """libpng version ([\d.]+)""", "zlib" to """inflate ([\d.]+) Copyright""").mapValues { Regex(it.value).find(freetype)?.groupValues?.get(1) }
        if (jars.none { "-natives-windows" in it.name }) return assertEquals(markers.mapValues { linked(it.key) }, markers)

        // these are left out there, and zlib says its version nowhere else: it is the one of the other systems while FreeType has the same commit
        assertEquals("0a0221a1347e2f1e07c395263540026e9a0aa7c7", commits["freetype"])
        assertEquals("1.3.2", linked("zlib"))
    }

    @Test
    fun `the links name what shaderc is built with`() {
        // from the DEPS file of this commit: when it changes, look them up again
        assertEquals("2c8cae778eec0283b44acbe7ed1a386865d78799", commits["shaderc"])
        for ((name, commit) in mapOf(
            "glslang" to "168d452a4f460d24b588fed08477a81c44ee27a1",
            "SPIRV-Headers" to "29981f65241605e08b0ede4cfeb999fe3b723c6a",
            "SPIRV-Tools" to "b707790a898e44038547df54580022fc1cf89c3d",
        )) assertEquals(commit, sources.getValue(name).substringAfterLast('/'), name)
    }
}
