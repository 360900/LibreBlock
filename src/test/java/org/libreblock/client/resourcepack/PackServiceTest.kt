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
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.TestPacks
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.div

class PackServiceTest {
    private lateinit var previousFolder: Path
    private lateinit var folder: Path

    @BeforeEach
    fun setup() {
        previousFolder = PackService.folder
        folder = Files.createTempDirectory("libreblock-packs")
        PackService.folder = folder
    }

    @AfterEach
    fun teardown() {
        PackService.folder = previousFolder
        PackService.refresh()
        folder.toFile().deleteRecursively()
    }

    @Test
    fun `lists folder packs with file ids`() {
        TestPacks.zip(folder / "First.zip", mapOf("pack.mcmeta" to TestPacks.META))
        TestPacks.directory(Files.createDirectories(folder / "Second"), mapOf("pack.mcmeta" to TestPacks.META))
        TestPacks.zip(folder / "Broken.zip", mapOf("x" to ""))
        Files.createDirectories(folder / "not a pack")
        Files.writeString(folder / "notes.txt", "")
        PackService.refresh()

        assertEquals(listOf("file/First.zip", "file/Second", "vanilla"), PackService.repository.available.keys.toList())
        assertEquals("First.zip", PackService.repository["file/First.zip"]!!.title)
        assertEquals(PackSource.FOLDER, PackService.repository["file/Second"]!!.source)
        assertEquals(listOf("vanilla"), PackService.repository.selectedIds)
    }

    @Test
    fun `reload requests made before the queued reload starts join it`() {
        val reloads = AtomicInteger()
        val listener = { reloads.incrementAndGet(); Unit }
        PackService.reloadListeners += listener
        try {
            val gate = CountDownLatch(1)
            PackService.run { gate.await() }
            repeat(3) { PackService.reload() }
            gate.countDown()
            val done = CountDownLatch(1)
            PackService.run { done.countDown() }
            done.await(10, TimeUnit.SECONDS)
            assertEquals(1, reloads.get())

            PackService.reload()
            val again = CountDownLatch(1)
            PackService.run { again.countDown() }
            again.await(10, TimeUnit.SECONDS)
            assertEquals(2, reloads.get())
        } finally {
            PackService.reloadListeners -= listener
        }
    }
}
