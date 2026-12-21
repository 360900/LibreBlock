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

package org.libreblock.data.builtin

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.packets.s2c.play.container.OpenContainerS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertThrows
import org.testng.annotations.Test

/** Spec `data/builtin-registries`: `minecraft:menu` in `minecraft:open_screen` is a direct value lookup of a registry without a default. */
@Test(groups = ["registries"])
class OpenScreenMenuLookupTest {
    private val session: PlaySession by lazy { SessionTestUtil.createSession().also { it.registries.parent = CreativeTestUtil.vanilla } }

    private fun read(menu: Int): OpenContainerS2CP {
        val out = PlayOutByteBuffer(session)
        out.writeVarInt(1)
        out.writeVarInt(menu)
        out.writeNBT("Box")
        return OpenContainerS2CP(PlayInByteBuffer(out.toArray(), session))
    }

    fun `menu ids in range read their entry`() {
        for ((id, name) in mapOf(7 to "crafter_3x3", 8 to "jukebox", 9 to "anvil", 25 to "stonecutter")) {
            assertEquals(read(id).containerType?.identifier, minecraft(name))
        }
    }

    fun `menu ids outside the registry are decode errors`() {
        for (id in intArrayOf(26, -1)) assertThrows(IllegalArgumentException::class.java) { read(id) }
    }
}
