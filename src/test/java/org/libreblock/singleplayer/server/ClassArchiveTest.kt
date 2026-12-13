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

package org.libreblock.singleplayer.server

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.singleplayer.runtime.InstalledLibrary
import org.libreblock.singleplayer.runtime.InstalledRuntime
import org.libreblock.singleplayer.runtime.RuntimeAsset
import org.libreblock.singleplayer.runtime.RuntimeManifest
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ClassArchiveTest {
    @TempDir
    lateinit var root: Path

    private fun runtime(mod: String = "mod"): InstalledRuntime {
        val manifest = RuntimeManifest(
            gameVersion = "26.4",
            java = 25,
            server = RuntimeAsset("server.jar", "https://example.org/server.jar"),
            fabric = RuntimeManifest.Fabric("0.20.1", "net.fabricmc.loader.impl.launch.knot.KnotServer"),
        )
        val server = Files.writeString(root.resolve("server.jar"), "server")
        val library = Files.writeString(root.resolve("asm.jar"), "asm")
        val mods = Files.writeString(root.resolve("$mod.jar"), mod)
        return InstalledRuntime(manifest, server, root.resolve("runtimes/server/26.4/unpacked"), listOf(InstalledLibrary("org/ow2/asm/asm.jar", library)), listOf(mods))
    }

    @Test
    fun `records at exit while no archive exists, then maps it`() {
        val archive = ClassArchive(root.resolve("cds"), "key")
        val recording = assertNotNull(archive.recording)
        assertEquals(listOf("-XX:ArchiveClassesAtExit=$recording"), archive.options())
        archive.prepare()
        Files.writeString(recording, "classes")
        archive.commit(0)
        assertEquals("classes", Files.readString(archive.file))
        assertFalse(Files.exists(recording))

        val next = ClassArchive(root.resolve("cds"), "key")
        assertNull(next.recording)
        assertEquals(listOf("-XX:SharedArchiveFile=${archive.file}"), next.options())
    }

    @Test
    fun `keeps no recording of a server that crashed or was killed`() {
        for (exit in listOf(1, 137, null)) {
            val archive = ClassArchive(root.resolve("cds"), "key")
            archive.prepare()
            Files.writeString(archive.recording!!, "partial")
            archive.commit(exit)
            assertFalse(Files.exists(archive.file))
            assertFalse(Files.exists(archive.recording!!))
        }
        val empty = ClassArchive(root.resolve("cds"), "key")
        empty.commit(0)
        assertFalse(Files.exists(empty.file))
    }

    @Test
    fun `a new archive replaces the ones of other keys`() {
        val directory = Files.createDirectories(root.resolve("cds"))
        val old = Files.writeString(directory.resolve("old${ClassArchive.SUFFIX}"), "old")
        val archive = ClassArchive(directory, "new")
        Files.writeString(archive.recording!!, "new")
        archive.commit(0)
        assertTrue(Files.exists(archive.file))
        assertFalse(Files.exists(old))
    }

    @Test
    fun `deletes recordings a killed client left a day ago`() {
        val directory = Files.createDirectories(root.resolve("cds"))
        val now = System.currentTimeMillis()
        val stale = Files.writeString(directory.resolve("a-1${ClassArchive.PART}"), "stale").also { Files.setLastModifiedTime(it, FileTime.fromMillis(now - 25 * 60 * 60 * 1000L)) }
        val running = Files.writeString(directory.resolve("a-2${ClassArchive.PART}"), "running")
        ClassArchive(directory, "a").prepare(now)
        assertFalse(Files.exists(stale))
        assertTrue(Files.exists(running))
    }

    @Test
    fun `the key follows the runtime, java and options`() {
        val runtime = runtime()
        val archive = ClassArchive.of(runtime, listOf("-Xmx2048M"), Path.of("java"), "27")
        assertEquals(root.resolve("runtimes/server/26.4/cds"), archive.directory)
        assertEquals(archive.key, ClassArchive.of(runtime, listOf("-Xmx2048M"), Path.of("java"), "27").key)
        assertEquals(16, archive.key.length)
        assertNotEquals(archive.key, ClassArchive.of(runtime, listOf("-Xmx4096M"), Path.of("java"), "27").key)
        assertNotEquals(archive.key, ClassArchive.of(runtime, listOf("-Xmx2048M"), Path.of("java"), "27.0.1").key)
        assertNotEquals(archive.key, ClassArchive.of(runtime, listOf("-Xmx2048M"), Path.of("other/java"), "27").key)
        assertNotEquals(archive.key, ClassArchive.of(runtime("lithium"), listOf("-Xmx2048M"), Path.of("java"), "27").key)
    }
}
