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


package org.libreblock.assets.pack

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.events.input.FileDropEvent
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.readText

/** Drop test vectors of spec ui/pack-selection (statements 28 to 31). */
class PackDropTest {
    private val root: Path = Files.createTempDirectory("libreblock-drop").toRealPath()
    private val d = Files.createDirectories(root / "d")
    private val t = Files.createDirectories(root / "t")
    private val folder = Files.createDirectories(root / "resourcepacks")
    private val detector = PackDetector(SymlinkAllowList.parse(listOf("[prefix]$t/")))

    @AfterEach
    fun teardown() {
        root.toFile().deleteRecursively()
    }

    private fun file(path: Path, content: String = "x") = path.also {
        Files.createDirectories(it.parent)
        Files.writeString(it, content)
    }

    private fun beta() = (d / "Beta").also {
        file(it / "pack.mcmeta", TestPacks.META)
        file(it / "assets" / "x.png")
    }

    private fun listing() = Files.walk(folder).use { stream -> stream.map { folder.relativize(it).toString() }.filter { it.isNotEmpty() }.sorted().toList() }

    @Test
    fun `a zip is copied and a text file is rejected`() {
        val paths = listOf(file(d / "Alpha.zip"), file(d / "notes.txt"))
        assertEquals("Alpha.zip, notes.txt", PackDrop.names(paths))
        val result = PackDrop.test(paths, detector)!!
        assertEquals(listOf(d / "Alpha.zip"), result.candidates)
        assertEquals(listOf(d / "notes.txt"), result.rejected)
        assertFalse(PackDrop.copy(result.candidates, folder))
        assertEquals(listOf("Alpha.zip"), listing())
    }

    @Test
    fun `a folder pack is copied with every folder before what it holds`() {
        val result = PackDrop.test(listOf(beta()), detector)!!
        assertEquals(emptyList<Path>(), result.rejected)
        assertFalse(PackDrop.copy(result.candidates, folder))
        assertEquals(listOf("Beta", "Beta/assets", "Beta/assets/x.png", "Beta/pack.mcmeta"), listing())
        assertEquals(TestPacks.META, (folder / "Beta" / "pack.mcmeta").readText())
    }

    @Test
    fun `an existing destination is never overwritten`() {
        file(folder / "Alpha.zip", "old")
        val result = PackDrop.test(listOf(file(d / "Alpha.zip", "new")), detector)!!
        assertEquals(emptyList<Path>(), result.rejected)
        assertTrue(PackDrop.copy(result.candidates, folder))
        assertEquals("old", (folder / "Alpha.zip").readText())
    }

    @Test
    fun `an existing folder is merged`() {
        file(folder / "Beta" / "pack.mcmeta", "old")
        val result = PackDrop.test(listOf(beta()), detector)!!
        assertTrue(PackDrop.copy(result.candidates, folder))
        assertEquals("old", (folder / "Beta" / "pack.mcmeta").readText())
        assertEquals(listOf("Beta", "Beta/assets", "Beta/assets/x.png", "Beta/pack.mcmeta"), listing())
    }

    @Test
    fun `an allowed link copies its target and stays rejected`() {
        file(t / "Gamma.zip")
        val link = Files.createSymbolicLink(d / "L", t / "Gamma.zip")
        val result = PackDrop.test(listOf(link), detector)!!
        assertEquals(listOf(t / "Gamma.zip"), result.candidates)
        assertEquals(listOf(link), result.rejected)
        assertFalse(PackDrop.copy(result.candidates, folder))
        assertEquals(listOf("Gamma.zip"), listing())
    }

    @Test
    fun `a disallowed link opens the warning`() {
        file(d / "other.txt")
        val link = Files.createSymbolicLink(d / "K", d / "other.txt")
        assertNull(PackDrop.test(listOf(file(d / "Alpha.zip"), link), detector))
        assertNull(PackDrop.test(listOf(link), detector))
        assertNull(PackDrop.test(listOf(Files.createSymbolicLink(d / "dangling", d / "missing")), detector))
    }

    @Test
    fun `a folder that is no pack but holds a disallowed link opens the warning`() {
        val notes = Files.createDirectories(d / "Notes" / "sub").parent
        Files.createSymbolicLink(notes / "sub" / "x", d / "elsewhere")
        assertNull(PackDrop.test(listOf(notes), detector))
    }

    @Test
    fun `a pack holding an allowed link is a candidate`() {
        val beta = beta()
        Files.createSymbolicLink(beta / "assets" / "y", t / "y.png")
        assertEquals(listOf(beta), PackDrop.test(listOf(beta), detector)!!.candidates)
    }

    @Test
    fun `an allowed link to a link, a missing path and a text file are rejected`() {
        file(t / "real.zip")
        Files.createSymbolicLink(t / "N", t / "real.zip")
        val paths = listOf(Files.createSymbolicLink(d / "M", t / "N"), d / "missing.zip", file(d / "notes.txt"), Files.createSymbolicLink(d / "gone", t / "gone.zip"))
        val result = PackDrop.test(paths, detector)!!
        assertEquals(emptyList<Path>(), result.candidates)
        assertEquals(paths, result.rejected)
        assertFalse((folder / "real.zip").exists())
        assertTrue(folder.isDirectory())
    }

    @Test
    fun `names of dropped paths`() {
        assertEquals("", PackDrop.names(emptyList()))
        assertEquals("", PackDrop.name(root.root))
        assertEquals(listOf(Path.of("/d/a.zip"), Path.of("b")), FileDropEvent.parse(listOf("/d/a.zip", "bad\u0000name", "b")))
    }
}
