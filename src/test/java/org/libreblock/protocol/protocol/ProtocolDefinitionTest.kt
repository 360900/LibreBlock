/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.protocol

import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.protocol.network.session.play.tick.TickUtil
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds

internal class ProtocolDefinitionTest {

    @Test
    fun testTickTime() {
        assertEquals(TickUtil.INTERVAL, 50.milliseconds)
    }

    @Test
    fun testTicksPerSecond() {
        assertEquals(TickUtil.TICKS_PER_SECOND, 20)
    }

    @Test
    fun testDefaultNamespace() {
        assertEquals(Namespaces.DEFAULT, "minecraft")
    }

    @Test
    fun testSectionSize() {
        assertEquals(ChunkSize.BLOCKS_PER_SECTION, 4096)
    }
}
