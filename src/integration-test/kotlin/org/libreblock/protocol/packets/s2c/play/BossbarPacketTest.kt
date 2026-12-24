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

package org.libreblock.protocol.packets.s2c.play

import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.protocol.network.session.Session
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.play.bossbar.BossbarS2CF
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import java.util.UUID

/** Boss bar progress is never clamped or refused (ui/hud). */
@Test(groups = ["packet"])
class BossbarPacketTest {
    private val uuid = UUID(0L, 1L)
    private val id = "0000000000000000" + "0000000000000001"

    private fun PlaySession.receive(hex: String) = PlayPacketTestUtil.read(this, hex) { BossbarS2CF.create(it) }.handle(this as Session)

    private fun add(progress: Float) = id + "00" + "080000" + progress.hex() + "00" + "00" + "00"

    private fun Float.hex() = "%08x".format(toRawBits())

    fun `a new bar takes a progress above one`() {
        val session = PlayPacketTestUtil.session()
        session.receive(add(1.5f))
        assertEquals(session.bossbarManager.bossbars[uuid]!!.progress, 1.5f)
    }

    fun `a new bar takes a negative progress`() {
        val session = PlayPacketTestUtil.session()
        session.receive(add(-0.5f))
        assertEquals(session.bossbarManager.bossbars[uuid]!!.progress, -0.5f)
    }

    fun `an update takes any progress`() {
        val session = PlayPacketTestUtil.session()
        session.receive(add(1.0f))
        for (progress in floatArrayOf(2.0f, -1.0f, 0.25f)) {
            session.receive(id + "02" + progress.hex())
            assertEquals(session.bossbarManager.bossbars[uuid]!!.progress, progress)
        }
    }

    fun `drawn width of progress outside zero to one`() {
        assertEquals(HudSpec.bossProgressWidth(-0.5f), 0)
        assertEquals(HudSpec.bossProgressWidth(0.0f), 0)
        assertEquals(HudSpec.bossProgressWidth(1.0f), 182)
        assertEquals(HudSpec.bossProgressWidth(1.5f), 272)
    }
}
