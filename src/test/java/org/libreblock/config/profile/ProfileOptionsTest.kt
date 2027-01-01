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

package org.libreblock.config.profile

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class ProfileOptionsTest {
    @TempDir
    lateinit var dir: Path

    private fun create(path: Path): String? {
        val previous = ProfileOptions.path
        ProfileOptions.path = path
        try {
            return ProfileOptions.create()
        } finally {
            ProfileOptions.path = previous
        }
    }

    @Test
    fun `creates the folder`() {
        val path = dir.resolve("a/b")
        assertNull(create(path))
        assertTrue(Files.isDirectory(path))
        assertNull(create(path))
    }

    @Test
    fun `one sentence says what to do when the folder can not be created`() {
        val path = Files.createFile(dir.resolve("file")).resolve("libreblock")
        val message = create(path)!!
        assertTrue(message.startsWith("Can not create the settings folder $path"), message)
        assertTrue("--home" in message, message)
        assertEquals(1, message.lines().size)
    }

    @Test
    fun `a folder that can not be read is named`() {
        val path = Files.createDirectory(dir.resolve("libreblock"))
        assumeTrue(path.toFile().setReadable(false) && !Files.isReadable(path)) // root reads everything
        try {
            assertTrue(create(path)!!.startsWith("The settings folder $path is not readable"))
        } finally {
            path.toFile().setReadable(true)
        }
    }

    @Test
    fun `a folder that can not be entered is named, also one with settings`() {
        val path = Files.createDirectory(dir.resolve("libreblock"))
        Files.createFile(path.resolve("a.json"))
        assumeTrue(path.toFile().setExecutable(false) && !Files.isExecutable(path)) // root enters everything
        try {
            assertTrue(create(path)!!.startsWith("The settings folder $path can not be entered"))
            assertTrue(create(path.resolve("profiles"))!!.startsWith("Can not create the settings folder"))
        } finally {
            path.toFile().setExecutable(true)
        }
    }

    @Test
    fun `an empty folder that is not writable is named, one with settings is used`() {
        val path = Files.createDirectory(dir.resolve("libreblock"))
        assumeTrue(path.toFile().setWritable(false) && !Files.isWritable(path)) // root writes everywhere
        try {
            assertTrue(create(path)!!.startsWith("The settings folder $path is not writable"))
            path.toFile().setWritable(true)
            Files.createFile(path.resolve("a.json"))
            path.toFile().setWritable(false)
            assertNull(create(path))
        } finally {
            path.toFile().setWritable(true)
        }
    }
}
