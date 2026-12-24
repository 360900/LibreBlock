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

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.assets.pack.server.ServerPackEntry
import org.libreblock.assets.pack.server.ServerPackSource
import java.nio.file.Files
import java.util.UUID
import kotlin.io.path.div

class PackRepositoryTest {
    private val compatible = PackMetadata("d", FormatRange(PackFormat.GAME, PackFormat.GAME))
    private val old = PackMetadata("d", FormatRange.ofMajors(46, 46))
    private val uuid = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5")

    private fun folder(id: String, metadata: PackMetadata = compatible) = Pack(id, id, PackSource.FOLDER, false, PackPosition.TOP, false, null, metadata) { throw UnsupportedOperationException() }
    private fun server(serial: Int) = Pack(PackSources.serverId(serial, uuid), "s", PackSource.SERVER, true, PackPosition.TOP, true, null, compatible) { throw UnsupportedOperationException() }
    private val vanilla = PackSources.vanilla { throw UnsupportedOperationException() }

    private fun repository(vararg packs: Pack) = PackRepository(listOf(PackSourceProvider { consumer -> packs.forEach(consumer) })).apply { refresh() }

    @Test
    fun `server ids`() {
        assertEquals("server/00000000/$uuid", PackSources.serverId(0, uuid))
        assertEquals("server/000000FF/$uuid", PackSources.serverId(255, uuid))
    }

    @Test
    fun `required packs are inserted around fixed runs`() {
        val s0 = server(0)
        val s1 = server(1)
        val repository = repository(vanilla, folder("file/a.zip"), s0, s1)
        repository.select(listOf("file/a.zip"))
        assertEquals(listOf("vanilla", "file/a.zip", s1.id, s0.id), repository.selectedIds)
    }

    @Test
    fun `vanilla keeps its place`() {
        val repository = repository(vanilla, folder("file/a.zip"))
        repository.select(listOf("file/a.zip", "vanilla"))
        assertEquals(listOf("file/a.zip", "vanilla"), repository.selectedIds)
    }

    @Test
    fun `later sources replace packs with the same id`() {
        val repository = PackRepository(listOf(PackSourceProvider { it(folder("x", old)) }, PackSourceProvider { it(folder("x")) })).apply { refresh() }
        assertEquals(PackCompatibility.COMPATIBLE, repository["x"]!!.compatibility)
    }

    @Test
    fun `server reload gives the last pushed pack the lowest serial and the top place`() {
        val root = Files.createTempDirectory("libreblock-server-packs")
        try {
            val p1 = ServerPackEntry(UUID(0, 1), null, null).apply { path = TestPacks.zip(root / "p1.zip", mapOf("pack.mcmeta" to TestPacks.META)) }
            val p2 = ServerPackEntry(UUID(0, 2), null, null).apply { path = TestPacks.zip(root / "p2.zip", mapOf("pack.mcmeta" to TestPacks.META)) }
            val source = ServerPackSource(7)
            source.packs = source.build(listOf(p1, p2))!!
            assertEquals(listOf(PackSources.serverId(7, p2.id), PackSources.serverId(8, p1.id)), source.packs.map { it.id })
            val repository = PackRepository(listOf(PackSourceProvider { it(vanilla) }, source)).apply { refresh() }
            assertEquals(listOf("vanilla", PackSources.serverId(8, p1.id), PackSources.serverId(7, p2.id)), repository.selectedIds)
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `selecting puts the pack under server packs`() {
        val s = server(0)
        val repository = repository(vanilla, folder("file/a"), folder("file/b"), s)
        repository.select(listOf("vanilla", "file/a"))
        val model = PackSelectionModel(repository)
        assertEquals(listOf(s.id, "file/a", "vanilla"), model.selected.map { it.id })
        model.select(repository["file/b"]!!)
        assertEquals(listOf("vanilla", "file/a", "file/b", s.id), repository.selectedIds)
        val options = PackOptions()
        assertTrue(options.commit(repository))
        assertEquals(listOf("vanilla", "file/a", "file/b"), options.selected)
        assertFalse(options.commit(repository))
    }

    @Test
    fun `moving stops at fixed neighbours`() {
        val s = server(0)
        val repository = repository(vanilla, folder("file/a"), folder("file/b"), s)
        repository.select(listOf("vanilla", "file/a", "file/b"))
        val model = PackSelectionModel(repository)
        assertEquals(listOf(s.id, "file/b", "file/a", "vanilla"), model.selected.map { it.id })
        assertFalse(model.canMoveUp(repository["file/b"]!!))
        assertTrue(model.canMoveUp(repository["file/a"]!!))
        assertTrue(model.canMoveUp(repository["vanilla"]!!))
        assertFalse(model.interactive(s))
        model.move(repository["vanilla"]!!, true)
        assertEquals(listOf(s.id, "file/b", "vanilla", "file/a"), model.selected.map { it.id })
        assertEquals(listOf("file/a", "vanilla", "file/b", s.id), repository.selectedIds)
    }

    @Test
    fun `required packs can not be unselected`() {
        val repository = repository(vanilla, folder("file/a"))
        val model = PackSelectionModel(repository)
        assertEquals(listOf("vanilla"), model.selected.map { it.id })
        assertFalse(model.canUnselect(vanilla))
        model.unselect(vanilla)
        assertEquals(listOf("vanilla"), repository.selectedIds)
        model.select(repository["file/a"]!!)
        model.unselect(repository["file/a"]!!)
        assertEquals(listOf("file/a"), model.available.map { it.id })
    }

    private fun startup(selected: List<String>, incompatible: List<String>, vararg packs: Pack): Pair<PackOptions, PackRepository> {
        val repository = repository(vanilla, *packs)
        val options = PackOptions(selected.toMutableList(), incompatible.toMutableList())
        options.apply(repository)
        return Pair(options, repository)
    }

    @Test
    fun `startup finds folder packs by bare name`() {
        val (options, repository) = startup(listOf("a.zip"), emptyList(), folder("file/a.zip"))
        assertEquals(listOf("vanilla", "file/a.zip"), repository.selectedIds)
        assertEquals(listOf("a.zip"), options.selected)
    }

    @Test
    fun `startup reports a selected pack that can not be read`() {
        val options = PackOptions(mutableListOf("vanilla", "file/bad.zip"))
        val missing = ArrayList<String>()
        options.apply(repository(vanilla)) { missing += it }
        assertEquals(listOf("file/bad.zip"), missing)
        assertEquals(listOf("vanilla"), options.selected)
    }

    @Test
    fun `startup drops incompatible packs that were not accepted`() {
        val (options, repository) = startup(listOf("file/b.zip"), emptyList(), folder("file/b.zip", old))
        assertEquals(emptyList<String>(), options.selected)
        assertEquals(listOf("vanilla"), repository.selectedIds)
    }

    @Test
    fun `startup keeps accepted incompatible packs`() {
        val (_, repository) = startup(listOf("file/b.zip"), listOf("file/b.zip"), folder("file/b.zip", old))
        assertEquals(listOf("vanilla", "file/b.zip"), repository.selectedIds)
    }

    @Test
    fun `startup skips packs that became compatible for one session`() {
        val (options, repository) = startup(listOf("file/c.zip"), listOf("file/c.zip"), folder("file/c.zip"))
        assertEquals(listOf("vanilla"), repository.selectedIds)
        assertEquals(listOf("file/c.zip"), options.selected)
        assertEquals(emptyList<String>(), options.incompatible)
    }

    @Test
    fun `startup removes missing packs`() {
        val (options, _) = startup(listOf("file/gone.zip"), emptyList())
        assertEquals(emptyList<String>(), options.selected)
    }

    @Test
    fun `commit lists accepted incompatible packs`() {
        val repository = repository(vanilla, folder("file/b.zip", old))
        repository.select(listOf("file/b.zip"))
        val options = PackOptions()
        options.commit(repository)
        assertEquals(listOf("vanilla", "file/b.zip"), options.selected)
        assertEquals(listOf("file/b.zip"), options.incompatible)
    }

    @Test
    fun `high contrast goes on the very top`() {
        val s = server(0)
        val repository = repository(vanilla, folder(PackSources.HIGH_CONTRAST), s)
        val options = PackOptions()
        assertTrue(options.setHighContrast(repository, true))
        assertEquals(listOf("vanilla", s.id, PackSources.HIGH_CONTRAST), repository.selectedIds)
        assertEquals(listOf("vanilla", PackSources.HIGH_CONTRAST), options.selected)
        assertTrue(options.setHighContrast(repository, false))
        assertEquals(listOf("vanilla", s.id), repository.selectedIds)
    }
}
