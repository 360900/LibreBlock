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


package org.libreblock.client.resourcepack

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.div

/** Which changes the pack folder watcher reports (spec ui/pack-selection statement 35). */
class PackFolderWatcherTest {
    private val root: Path = Files.createTempDirectory("libreblock-watch").toRealPath()
    private val folder = Files.createDirectories(root / "resourcepacks")

    @AfterEach
    fun teardown() {
        root.toFile().deleteRecursively()
    }

    private fun PackFolderWatcher.await(millis: Long = 5000): Boolean {
        val end = System.currentTimeMillis() + millis
        while (System.currentTimeMillis() < end) {
            if (poll()) return true
            Thread.sleep(10)
        }
        return false
    }

    private fun PackFolderWatcher.drain() {
        while (await(300)) Unit
    }

    @Test
    fun `entries of the folder and of its direct subfolders are watched`() {
        val existing = Files.createDirectories(folder / "Existing")
        PackFolderWatcher(folder).use { watcher ->
            assertTrue(watcher.watching)
            assertFalse(watcher.poll())
            Files.writeString(folder / "a.zip", "")
            assertTrue(watcher.await())
            watcher.drain()
            Files.writeString(existing / "pack.mcmeta", "{}")
            assertTrue(watcher.await())
            watcher.drain()
            Files.delete(folder / "a.zip")
            assertTrue(watcher.await())
            watcher.drain()

            val later = Files.createDirectories(folder / "Later")
            assertTrue(watcher.await())
            watcher.drain()
            Files.writeString(later / "pack.mcmeta", "{}")
            assertTrue(watcher.await())
            watcher.drain()

            val deep = Files.createDirectories(later / "assets")
            watcher.drain()
            Files.writeString(deep / "x.png", "")
            assertFalse(watcher.await(300))
        }
    }

    @Test
    fun `a closed watcher reports nothing`() {
        val watcher = PackFolderWatcher(folder)
        watcher.close()
        assertFalse(watcher.watching)
        Files.writeString(folder / "a.zip", "")
        assertFalse(watcher.await(200))
    }
}
