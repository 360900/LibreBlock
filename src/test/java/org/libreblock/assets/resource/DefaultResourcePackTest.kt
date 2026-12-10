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

package org.libreblock.assets.resource

import de.bixilon.kutil.array.ByteArrayUtil.toHex
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.libreblock.assets.util.HashTypes
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DefaultResourcePackTest {
    @Test
    fun `points at the published pack`() {
        assertEquals("https://github.com/360900/LibreBlock/releases/download/pack-1/libreblock-pack-1.zip", DefaultResourcePack.URL)
        assertEquals(128, DefaultResourcePack.SHA512.length)
        assertTrue(DefaultResourcePack.SIZE > 0)
    }

    @Test
    fun `matches the built pack`() {
        val path = Path.of("build/pack/libreblock-pack-1.zip")
        assumeTrue(Files.isRegularFile(path))

        assertEquals(DefaultResourcePack.SIZE, Files.size(path))
        assertEquals(DefaultResourcePack.SHA512, HashTypes.SHA512.createDigest().digest(Files.readAllBytes(path)).toHex())
    }
}
