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

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import java.io.IOException
import java.nio.file.Files
import java.util.zip.GZIPOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Spec protocol/server-management 6: the level data the client reads before each start, with the world list's defaults. */
class LevelDataTest {
    private val root = Files.createTempDirectory("libreblock-level")

    @AfterEach
    fun teardown() {
        root.toFile().deleteRecursively()
    }

    private fun write(data: Map<String, Any>) = LevelData.file(root).also { file ->
        val buffer = OutByteBuffer()
        buffer.writeNBT(mapOf("Data" to data), false, true)
        GZIPOutputStream(Files.newOutputStream(file)).use { it.write(buffer.toArray()) }
    }

    private fun settings(difficulty: Any = "hard", hardcore: Byte = 0, locked: Byte = 1) = mapOf("difficulty" to difficulty, "hardcore" to hardcore, "locked" to locked)

    @Test
    fun `reads game type, difficulty, lock and commands from a save`() {
        val level = LevelData.read(write(mapOf("LevelName" to "My World", "GameType" to 1, "difficulty_settings" to settings(), "allowCommands" to 0.toByte())))

        assertEquals(LevelData("My World", "creative", "hard", hardcore = false, locked = true, allowCommands = false), level)
    }

    @Test
    fun `uses the defaults for missing or invalid keys`() {
        assertEquals(LevelData(), LevelData.parse(emptyMap<String, Any>()))
        assertEquals(LevelData(gameType = "survival", allowCommands = false), LevelData.parse(mapOf("Data" to mapOf("GameType" to 7))))
        assertEquals(LevelData(gameType = "creative", allowCommands = true), LevelData.parse(mapOf("Data" to mapOf("GameType" to 1))))
        assertEquals(LevelData(), LevelData.parse(mapOf("Data" to mapOf("difficulty_settings" to settings(difficulty = "extreme")))))
        assertEquals(LevelData(), LevelData.parse(mapOf("Data" to mapOf("difficulty_settings" to mapOf("difficulty" to "hard", "hardcore" to 1.toByte())))))
        assertEquals(LevelData(difficulty = "hard", hardcore = true), LevelData.parse(mapOf("Data" to mapOf("difficulty_settings" to settings(hardcore = 1, locked = 0)))))
    }

    @Test
    fun `fails on a file that is no level data`() {
        Files.writeString(LevelData.file(root), "not gzip")

        assertFailsWith<IOException> { LevelData.read(LevelData.file(root)) }
    }

    @Test
    fun `fails on level data nested too deeply`() {
        val depth = 100_000
        val entry = byteArrayOf(10, 0, 1, 'a'.code.toByte())
        val bytes = ByteArray(3 + depth * entry.size + depth + 1)
        bytes[0] = 10
        for (index in 0 until depth) entry.copyInto(bytes, 3 + index * entry.size)
        GZIPOutputStream(Files.newOutputStream(LevelData.file(root))).use { it.write(bytes) }

        assertFailsWith<IOException> { LevelData.read(LevelData.file(root)) }
    }
}
