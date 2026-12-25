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

import org.libreblock.config.options.GameOptions
import org.libreblock.singleplayer.server.ServerFiles
import org.libreblock.test.LogCapture
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import java.nio.file.Files

@Test(groups = ["profiles"])
class DamagedFileLogTest {
    fun `many damaged lines do not flood the log`() {
        val folder = Files.createTempDirectory("libreblock-damaged-log")
        try {
            val options = Files.writeString(folder.resolve("options.txt"), "[\n".repeat(5000))
            assertEquals(LogCapture.warnings("bad option") { GameOptions(options).load() }.size, 11)

            val mods = Files.createDirectories(folder.resolve(ServerFiles.MODS))
            Files.write(mods.resolve(ServerFiles.MANAGED_MODS), ByteArray(5000) { if (it % 2 == 0) 0 else '\n'.code.toByte() })
            assertEquals(LogCapture.warnings(ServerFiles.MANAGED_MODS) { ServerFiles.mods(folder, emptyList()) }.size, 1)
        } finally {
            folder.toFile().deleteRecursively()
        }
    }
}
