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

package org.libreblock.client

import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.file.Files

/** The OpenAL device at startup and later: a preferred device missing at startup stays preferred and a device arriving after none opened is picked up. */
@Test(groups = ["rendering"])
class AudioDeviceStartupTest {

    private fun run(mode: String, properties: Map<String, String> = emptyMap()): String {
        val home = Files.createTempDirectory("libreblock-audio-device")
        try {
            val (code, output) = ClientProcessChild.run(mode, home, properties)
            assertEquals(code, 0, output)
            return output
        } finally {
            home.toFile().deleteRecursively()
        }
    }

    fun `a stored device missing at startup is kept`() {
        val output = run("audio", mapOf("libreblock.test.device" to "LibreBlock missing device"))
        assertTrue("audio player: present" in output, output)
        assertTrue("audio device option: LibreBlock missing device" in output, output)
    }

    fun `a device arriving after none opened at startup is reopened`() {
        val output = run("device-arrives")
        for (line in listOf(
            "running at startup: false",
            "changed without a device: false",
            "changed once a device arrived: true",
            "changed while reopening: false",
            "reopened: true, running: true",
            "changed after reopening: false",
            "broken device restarting: true",
            "broken device ended: true, running: false, restarting: false",
            "changed with a broken device: false",
            "running once repaired: true",
        )) assertTrue(line in output, output)
    }
}
