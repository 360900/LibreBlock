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

package org.libreblock.assets.resource

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.directory.DirectoryAssetsManager
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.pack.TestPacks
import org.libreblock.data.registries.identified.ResourceLocation
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.div

class DownloadedAssetsManagerTest {
    private val root = Files.createTempDirectory("libreblock-downloaded")
    private val managers = ArrayList<AssetsManager>()
    private val stone = ResourceLocation("minecraft", "textures/block/stone.png")

    @AfterEach
    fun teardown() {
        managers.forEach(AssetsManager::unload)
        root.toFile().deleteRecursively()
    }

    private fun directory(name: String) = DirectoryAssetsManager(TestPacks.directory(Files.createDirectories(root / name), mapOf("assets/minecraft/textures/block/stone.png" to name)))
    private fun AssetsManager.text() = getOrNull(stone)?.use { it.readBytes().decodeToString() }
    private fun Thread?.await() = this!!.join(TimeUnit.SECONDS.toMillis(10)).also { assertFalse(isAlive) }

    @Test
    fun `a failed pack is filled by a retry that does not block`() {
        val online = CountDownLatch(1)
        val attempts = AtomicInteger()
        val downloaded = DownloadedAssetsManager {
            if (attempts.getAndIncrement() == 0) return@DownloadedAssetsManager null
            assertTrue(online.await(10, TimeUnit.SECONDS))
            directory("default")
        }.also { managers += it }
        val assets = PriorityAssetsManager(downloaded, directory("vanilla"))
        assets.load()
        assertTrue(assets.loaded)
        assertEquals("vanilla", assets.text())

        val filled = AtomicInteger()
        val retry = DownloadedAssetsManager.retry { filled.incrementAndGet() }
        assertNotNull(retry)
        assertEquals("vanilla", assets.text())
        assertNull(DownloadedAssetsManager.retry { filled.incrementAndGet() }, "one retry at a time")
        online.countDown()
        retry.await()

        assertEquals("default", assets.text())
        assertEquals(1, filled.get())
        assertEquals(2, attempts.get())
        assertNull(DownloadedAssetsManager.retry { filled.incrementAndGet() }, "nothing is missing any more")
    }

    @Test
    fun `a retry that fails again reloads nothing and can be repeated`() {
        val attempts = AtomicInteger()
        val downloaded = DownloadedAssetsManager { if (attempts.getAndIncrement() == 1) throw IllegalStateException("broken zip") else null }.also { managers += it }
        downloaded.load()

        repeat(2) { DownloadedAssetsManager.retry { throw AssertionError("nothing arrived") }.await() }

        assertEquals(3, attempts.get())
        assertTrue(downloaded.missing)
        assertNull(downloaded.text())
    }

    @Test
    fun `a pack that arrives after its owner is gone is closed`() {
        val late = directory("default")
        val online = CountDownLatch(1)
        val attempts = AtomicInteger()
        val downloaded = DownloadedAssetsManager { if (attempts.getAndIncrement() == 0) null else late.also { online.await(10, TimeUnit.SECONDS) } }
        downloaded.load()
        val retry = DownloadedAssetsManager.retry { throw AssertionError("nobody waits for it") }

        downloaded.unload()
        online.countDown()
        retry.await()

        assertFalse(late.loaded)
        assertNull(DownloadedAssetsManager.retry {})
    }
}
