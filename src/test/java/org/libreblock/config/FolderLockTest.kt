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

package org.libreblock.config

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.libreblock.config.SharedHomeChild.awaitEnd
import org.libreblock.config.SharedHomeChild.stopChild
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

class FolderLockTest {
    @TempDir
    lateinit var home: Path

    private fun holding(action: (Process) -> Unit) {
        val client = SharedHomeChild.start(home, SharedHomeChild.HOLD, 0)
        try {
            SharedHomeChild.awaitReady(home, SharedHomeChild.HOLD, client)
            action(client)
        } finally {
            client.stopChild()
        }
    }

    private fun save(): Duration {
        var ran = false
        return measureTime { FolderLock.hold(home) { ran = true } }.also { assertTrue(ran) }
    }

    @Test
    fun `only one of many processes holds the lock`() {
        val count = home / SharedHomeChild.COUNT
        count.writeText("0")
        val names = List(4) { "${SharedHomeChild.COUNT}$it" }
        val clients = names.map { SharedHomeChild.start(home, it, TIMES) }
        try {
            for ((client, name) in clients.zip(names)) SharedHomeChild.awaitReady(home, name, client)
            Files.createFile(home / SharedHomeChild.START)
            for ((client, name) in clients.zip(names)) assertEquals(0, client.awaitEnd(), (home / "$name.log").readText())
        } finally {
            for (client in clients) client.destroyForcibly()
        }
        assertEquals("${names.size * TIMES}", count.readText())
    }

    @Test
    fun `files of others are left alone, also one with the name of the lock`() {
        for (name in listOf(".lock", FolderLock.NAME)) (home / name).writeText("not ours")
        save()
        for (name in listOf(".lock", FolderLock.NAME)) assertEquals("not ours", (home / name).readText())
    }

    @Test
    fun `waiting for a child that stays alive without a signal times out`() = holding { child ->
        val error = assertThrows<IllegalStateException> { SharedHomeChild.await(child, "a missing signal", seconds = 0) { false } }
        assertTrue(error.message!!.startsWith("Timed out waiting for a missing signal"))
    }

    @Test
    fun `a killed client leaves no lock`() = holding {
        it.stopChild()
        assertTrue(save() < 1.seconds)
    }

    @Test
    fun `a client that hangs in a save is waited for once`() = holding {
        assertTrue(save() > 1.seconds)
        assertTrue(save() < 1.seconds)
        it.stopChild()
        save()
        FolderLock.hold(home) { save() } // again inside, as a save that saves another file
    }

    private companion object {
        const val TIMES = 500
    }
}
