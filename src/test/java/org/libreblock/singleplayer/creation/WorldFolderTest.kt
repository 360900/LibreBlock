/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.singleplayer.creation

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Test vectors of spec ui/world-create, folder proposal (statements 25 to 31). */
class WorldFolderTest {
    private lateinit var root: Path
    private val saves get() = root.resolve("saves")

    @BeforeEach
    fun setup() {
        root = Files.createTempDirectory("libreblock-world-folder")
    }

    @AfterEach
    fun teardown() {
        root.toFile().deleteRecursively()
    }

    private fun proposal(name: String) = WorldFolder.proposal(saves, name, "New World")

    @Test
    fun `an empty saves folder proposes the name and is created`() {
        assertEquals("New World", proposal("New World"))
        assertTrue(Files.isDirectory(saves))
        assertEquals(0, Files.list(saves).use { it.count() })
    }

    @Test
    fun `existing folders and files count up`() {
        Files.createDirectories(saves.resolve("New World"))
        assertEquals("New World (1)", proposal("New World"))
        Files.createDirectories(saves.resolve("New World (1)"))
        assertEquals("New World (2)", proposal("New World"))

        Files.createDirectories(saves)
        Files.writeString(saves.resolve("Castle"), "file")
        assertEquals("Castle (1)", proposal("Castle"))
    }

    @Test
    fun `names are trimmed, defaulted and sanitised`() {
        assertEquals("Castle", proposal("  Castle  "))
        assertEquals("New World", proposal("   "))
        assertEquals("a_b_c", proposal("a/b:c"))
        assertEquals("v1_2", proposal("v1.2"))
        assertEquals("AUX_txt", proposal("AUX.txt"))
    }

    @Test
    fun `reserved names are wrapped`() {
        assertEquals(listOf("_con_", "_COM_", "COM0", "_LPT9_", "_CLOCK\$_"), listOf("con", "COM", "COM0", "LPT9", "CLOCK$").map { proposal(it) })
    }

    @Test
    fun `a typed counter stays text`() {
        Files.createDirectories(saves.resolve("World (2)"))
        assertEquals("World (2) (1)", proposal("World (2)"))
    }

    @Test
    fun `long names are cut to 255 units, also with a counter`() {
        val long = "a".repeat(300)
        assertEquals("a".repeat(255), proposal(long))
        Files.createDirectories(saves)
        assertEquals("a".repeat(251) + " (1)", WorldFolder.candidate("a".repeat(255), 1))
    }

    @Test
    fun `the folder of a world stays taken while it is missing`() {
        Files.createDirectories(saves)
        assertEquals("Gone (1)", WorldFolder.proposal(saves, "Gone", "New World", listOf("gone")))
        assertEquals("Gone", WorldFolder.proposal(saves, "Gone", "New World", listOf("Other")))
    }

    @Test
    fun `a kept folder is made new, also when others appear meanwhile`() {
        Files.createDirectories(saves.resolve("New World"))
        val kept = (1..64).toList().parallelStream().map { WorldFolder.proposal(saves, "New World", "New World", keep = true) }.toList()
        assertEquals((1..64).map { "New World ($it)" }.toSet(), kept.toSet())
        assertTrue(kept.all { Files.isDirectory(saves.resolve(it)) })
    }

    @Test
    fun `a saves folder whose parent is missing crashes with the save folder message`() {
        val error = assertFailsWith<java.io.IOException> { WorldFolder.proposal(root.resolve("missing/saves"), "New World", "New World") }
        assertEquals("Could not create save folder", error.message)
    }

    @Test
    fun `a failing world folder probe crashes with the world folder message`() {
        Files.createDirectories(saves)
        saves.toFile().setWritable(false)
        try {
            val error = assertFailsWith<java.io.IOException> { proposal("New World") }
            assertEquals("Could not create world folder", error.message)
        } finally {
            saves.toFile().setWritable(true)
        }
    }
}
