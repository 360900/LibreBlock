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

package org.libreblock.data.entities.entities.player

import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["entities"])
class AvatarSkinPartsTest {

    /** The local player shows the skin parts the server sends in its metadata */
    fun `local player follows metadata index 16`() {
        val player = createSession().player
        player.data[Avatar.SKIN_PARTS_DATA] = (SkinParts.HAT.bitmask or SkinParts.CAPE.bitmask).toByte()
        assertEquals(player.skinParts, setOf(SkinParts.HAT, SkinParts.CAPE))
        player.data[Avatar.SKIN_PARTS_DATA] = SkinParts.LEFT_SLEEVE.bitmask.toByte()
        assertEquals(player.skinParts, setOf(SkinParts.LEFT_SLEEVE))
    }
}
