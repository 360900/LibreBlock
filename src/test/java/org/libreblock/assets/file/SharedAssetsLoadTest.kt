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

package org.libreblock.assets.file

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.directory.DirectoryAssetsManager
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.pack.TestPacks
import org.libreblock.data.registries.identified.ResourceLocation
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Callable
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import kotlin.io.path.div
import kotlin.test.assertEquals

/** The bundled assets are one manager in the assets of every session. */
class SharedAssetsLoadTest {
    private val root: Path = Files.createTempDirectory("libreblock-shared-assets")
    private val files = (0 until 400).associate { "assets/minecraft/data/$it.txt" to "$it ".repeat(500) }

    @AfterEach
    fun teardown() {
        root.toFile().deleteRecursively()
    }

    private fun loadTogether(shared: AssetsManager) {
        val barrier = CyclicBarrier(THREADS)
        val executor = Executors.newFixedThreadPool(THREADS)
        try {
            val loads = (0 until THREADS).map {
                executor.submit(Callable {
                    val session = PriorityAssetsManager(shared)
                    barrier.await()
                    session.load()
                    files.keys.count { path -> session.getOrNull(ResourceLocation("minecraft", path.removePrefix("assets/minecraft/")))?.use { it.readBytes().decodeToString() } == files[path] }
                })
            }
            assertEquals(List(THREADS) { files.size }, loads.map { it.get() })
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `sessions that load one archive at the same moment all get its files`() = repeat(10) {
        loadTogether(ZipAssetsManager(TestPacks.zip(root / "bundled.zip", files).toFile(), canUnload = false))
    }

    @Test
    fun `sessions that load one directory at the same moment all get its files`() = repeat(10) {
        loadTogether(DirectoryAssetsManager(TestPacks.directory(root / "bundled", files), canUnload = false))
    }

    @Test
    fun `an archive loads again after it was unloaded`() {
        val zip = ZipAssetsManager(TestPacks.zip(root / "again.zip", files).toFile())
        zip.load()
        zip.unload()
        zip.load()
        assertEquals(files.size, zip.list("data").size)
    }

    private companion object {
        const val THREADS = 8
    }
}
