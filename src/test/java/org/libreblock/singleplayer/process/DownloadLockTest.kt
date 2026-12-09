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

package org.libreblock.singleplayer.process

import de.bixilon.kutil.file.PathUtil.div
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DownloadLockTest {
    private lateinit var root: Path

    @BeforeEach
    fun setup() {
        root = Files.createTempDirectory("libreblock-lock")
    }

    @AfterEach
    fun teardown() {
        root.toFile().deleteRecursively()
    }

    @Test
    fun `blocks until the lock is released`() {
        val path = root / "downloads" / "test.lock"
        val acquired = AtomicBoolean()
        val lock = DownloadLock.acquire(path)
        val thread = Thread {
            DownloadLock.acquire(path).close()
            acquired.set(true)
        }

        thread.start()
        Thread.sleep(200)
        assertFalse(acquired.get())

        lock.close()
        thread.join(5000)
        assertTrue(acquired.get())
    }

    @Test
    fun `can be acquired again after release`() {
        val path = root / "downloads" / "test.lock"

        DownloadLock.acquire(path).close()
        DownloadLock.acquire(path).close()

        assertTrue(Files.isRegularFile(path))
    }
}
