/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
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

/** Without the OpenAL library the client still starts and runs, without sound. */
@Test(groups = ["rendering"])
class MissingOpenALStartupTest {

    fun `a missing OpenAL library leaves the client running without sound`() {
        val home = Files.createTempDirectory("libreblock-no-openal")
        try {
            val missing = home.resolve("missing").resolve(System.mapLibraryName("openal")).toAbsolutePath()
            val (code, output) = ClientProcessChild.run("audio", home, mapOf("org.lwjgl.openal.libname" to missing.toString()))
            assertEquals(code, 0, output)
            assertTrue("Audio unavailable, playing without sound" in output, output)
            assertTrue("client state: TITLE" in output, output)
            assertTrue("audio player: none" in output, output)
            assertTrue("audio devices: []" in output, output)
            assertTrue("click played" in output, output)
        } finally {
            home.toFile().deleteRecursively()
        }
    }
}
