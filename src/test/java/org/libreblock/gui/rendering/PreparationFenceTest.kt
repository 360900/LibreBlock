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

package org.libreblock.gui.rendering

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class PreparationFenceTest {
    private val executed = ArrayList<() -> Unit>()
    private val fence = PreparationFence { executed += it }

    /** Runs [action] interrupted: a call that would wait throws at once instead. */
    private fun waits(action: () -> Unit): Boolean {
        Thread.currentThread().interrupt()
        try {
            action()
        } catch (error: InterruptedException) {
            return true
        } finally {
            Thread.interrupted()
        }
        return false
    }

    @Test
    fun `a reload waits for the preparation`() {
        fence.begin()
        var ran = false
        assertTrue(waits { fence.exclusive { ran = true } })
        assertFalse(ran)
        fence.end()
        assertFalse(waits { fence.exclusive { ran = true } })
        assertTrue(ran)
    }

    @Test
    fun `a preparation waits for a reload`() {
        fence.exclusive { assertTrue(waits { fence.begin() }) }
        assertFalse(waits { fence.begin() })
        fence.end()
    }

    @Test
    fun `a waiting reload runs once the preparation ended`() {
        fence.begin()
        val applied = CountDownLatch(1)
        val reload = Thread { fence.exclusive { applied.countDown() } }.apply { start() }
        fence.end()
        assertTrue(applied.await(10, TimeUnit.SECONDS))
        reload.join()
    }

    @Test
    fun `a render thread reload is deferred until the preparation ended`() {
        val ran = ArrayList<String>()
        fence.begin()
        fence.reload { ran += "video" }
        assertEquals(emptyList<String>(), ran)
        assertEquals(emptyList<() -> Unit>(), executed)
        fence.end()
        fence.begin()
        executed.removeFirst()()
        assertEquals(emptyList<String>(), ran, "a preparation that began before the deferred reload ran keeps it back")
        fence.end()
        executed.removeFirst()()
        assertEquals(listOf("video"), ran)
        fence.exclusive { ran += "pack" }
        assertEquals(listOf("video", "pack"), ran)
    }

    @Test
    fun `an interrupted wait leaves the fence free`() {
        fence.begin()
        assertTrue(waits { fence.exclusive { error("ran during the preparation") } })
        fence.end()
        var ran = false
        fence.exclusive { ran = true }
        assertTrue(ran)
    }

    @Test
    fun `a failing reload frees the fence`() {
        runCatching { fence.exclusive { error("broken") } }
        runCatching { fence.reload { error("broken") } }
        assertFalse(waits { fence.begin() })
        fence.end()
    }
}
