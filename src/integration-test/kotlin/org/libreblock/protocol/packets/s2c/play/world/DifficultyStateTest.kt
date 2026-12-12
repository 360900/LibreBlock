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

package org.libreblock.protocol.packets.s2c.play.world

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.registries.dimension.Dimension
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.World
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.s2c.play.InitializeS2CP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.session
import org.libreblock.protocol.packets.s2c.play.RespawnS2CP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.UUID

/** The client copy of the difficulty across login and respawn (spec ui/world-options-remote statement 2). */
@Test(groups = ["packet"])
class DifficultyStateTest {
    private val nether = "14 6D 69 6E 65 63 72 61 66 74 3A 74 68 65 5F 6E 65 74 68 65 72"
    private val overworld = "13 6D 69 6E 65 63 72 61 66 74 3A 6F 76 65 72 77 6F 72 6C 64"

    fun `respawn into another dimension unlocks, login resets`() {
        val session = session()
        session::sessionId.forceSet(UUID.randomUUID())
        session::world.forceSet(World(session))
        session::util.forceSet(SessionUtil(session))
        session.registries.dimension.add(1, Dimension(minecraft("the_nether"), DimensionProperties(minY = 0, height = 256)))
        read(session, "00 00 00 01 00 01 $overworld 14 0A 0A 00 01 00 00 $overworld 00 00 00 00 00 3F 01 00", ::InitializeS2CP).handle(session)
        assertNull(session.world.difficulty)

        read(session, "03 01", ::DifficultyS2CP).handle(session)
        assertEquals(session.world.difficulty!!.difficulty, Difficulties.HARD)
        assertTrue(session.world.difficulty!!.locked)

        read(session, "00 $overworld 00 00 00 00 00 3F 00", ::RespawnS2CP).handle(session)
        assertTrue(session.world.difficulty!!.locked)

        read(session, "01 $nether 00 00 00 00 00 3F 00", ::RespawnS2CP).handle(session)
        assertEquals(session.world.difficulty!!.difficulty, Difficulties.HARD)
        assertFalse(session.world.difficulty!!.locked)

        read(session, "00 00 00 01 00 01 $overworld 14 0A 0A 00 01 00 00 $overworld 00 00 00 00 00 3F 01 00", ::InitializeS2CP).handle(session)
        assertNull(session.world.difficulty)
    }
}
