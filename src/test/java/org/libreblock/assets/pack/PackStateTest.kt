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

package org.libreblock.assets.pack

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.io.path.div
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class PackStateTest {
    @TempDir
    lateinit var folder: Path

    private val repository by lazy { PackRepository(listOf(PackSources.folder(folder, PackDetector(SymlinkAllowList(emptyList()))))) }

    /** What the pack screen does when it opens: every pack is read again */
    private fun state(vararg ids: String, reloads: Int = 0): PackState {
        repository.refresh()
        repository.select(ids.toList())
        assertEquals(ids.toList(), repository.selectedIds)
        return PackState.of(reloads, repository.selected)
    }

    private fun zip(name: String, content: String) = TestPacks.zip(folder / name, mapOf("pack.mcmeta" to TestPacks.META, "assets/minecraft/lang/en_us.json" to content))

    @Test
    fun `packs that are read again without a change are the same`() {
        zip("a.zip", "{}")
        TestPacks.directory(Files.createDirectories(folder / "b"), mapOf("pack.mcmeta" to TestPacks.META))
        val before = state("file/a.zip", "file/b")
        val pack = repository["file/a.zip"]
        assertEquals(before, state("file/a.zip", "file/b"))
        assertNotEquals(pack, repository["file/a.zip"])
    }

    @Test
    fun `another selection, order or reload is another state`() {
        zip("a.zip", "{}")
        zip("b.zip", "{}")
        val before = state("file/a.zip", "file/b.zip")
        assertNotEquals(before, state("file/a.zip"))
        assertNotEquals(before, state("file/b.zip", "file/a.zip"))
        assertNotEquals(before, state("file/a.zip", "file/b.zip", reloads = 1))
    }

    @Test
    fun `an archive replaced under its name is another state`() {
        zip("a.zip", "{}")
        val before = state("file/a.zip")
        Files.delete(folder / "a.zip")
        zip("a.zip", """{"menu.quit": "Leave"}""")
        assertNotEquals(before, state("file/a.zip"))
    }

    @Test
    fun `a file changed deep in a folder is another state`() {
        val file = Files.createDirectories(folder / "b" / "assets" / "minecraft" / "lang") / "en_us.json"
        TestPacks.directory(folder / "b", mapOf("pack.mcmeta" to TestPacks.META))
        Files.writeString(file, "{}")
        val before = state("file/b")
        Files.setLastModifiedTime(file, FileTime.fromMillis(Files.getLastModifiedTime(file).toMillis() + 1000))
        val touched = state("file/b")
        assertNotEquals(before, touched)
        Files.writeString(file.resolveSibling("de_de.json"), "{}")
        assertNotEquals(touched, state("file/b"))
    }

    @Test
    fun `a pack that is gone never fits`() {
        zip("a.zip", "{}")
        state("file/a.zip")
        Files.delete(folder / "a.zip")
        assertNotEquals(PackState.of(0, repository.selected), PackState.of(0, repository.selected))
    }
}
