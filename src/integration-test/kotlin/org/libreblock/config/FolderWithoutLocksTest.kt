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

import org.libreblock.client.server.ServerData
import org.libreblock.client.server.ServerList
import org.libreblock.config.options.GameOptions
import org.libreblock.test.LogCapture
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.CopyOption
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import kotlin.io.path.div

/** Like some network folders. */
@Test(groups = ["profiles"], singleThreaded = true)
class FolderWithoutLocksTest {

    private class Disk(val folder: Path) : KeptFiles.Disk() {
        val moves = ArrayList<String>()

        override fun lock(channel: FileChannel) = throw IOException("No locks available")

        override fun open(file: Path): FileChannel {
            if (file.startsWith(folder)) throw AssertionError("$file is written in place")
            return super.open(file)
        }

        override fun move(source: Path, target: Path, vararg options: CopyOption) {
            if (target.startsWith(folder)) {
                assertTrue(ATOMIC_MOVE in options, "$target")
                moves += "${target.fileName}"
            }
            super.move(source, target, *options)
        }
    }

    fun `saves stay whole and the log tells it once`() {
        val home = Files.createTempDirectory("without-locks").toRealPath()
        val previous = KeptFiles.disk
        val disk = Disk(home)
        KeptFiles.disk = disk
        try {
            val warnings = LogCapture.warnings {
                val options = GameOptions(home / "options.txt").apply { load() }
                val servers = ServerList(home).apply { load() }
                for (number in 1..3) {
                    options.renderDistance.set(number + 2)
                    assertTrue(options.save())
                    servers.add(ServerData("Server $number", "server$number"), false)
                    servers.save()
                }
            }
            assertEquals(warnings.size, 1, "$warnings")
            assertTrue("$home" in warnings.single() && "No locks available" in warnings.single(), "$warnings")
            assertEquals(disk.moves.count { it == "options.txt" }, 3)
            assertEquals(GameOptions(home / "options.txt").apply { load() }.renderDistance.value, 5)
            assertEquals(ServerList(home).apply { load() }.visible.map { it.name }, List(3) { "Server ${it + 1}" })
        } finally {
            KeptFiles.disk = previous
            home.toFile().deleteRecursively()
        }
    }
}
