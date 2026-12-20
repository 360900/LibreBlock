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

package org.libreblock.protocol.network.session.play.channel.vanila

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertPacket
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.channel.vanila.BrandHandler.sendBrand
import org.libreblock.protocol.packets.c2s.common.ChannelC2SP
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["network"], singleThreaded = true)
class BrandHandlerTest {

    private fun PlaySession.assertBrand(brand: String) {
        sendBrand()
        val packet = assertPacket(ChannelC2SP::class.java)
        assertEquals(packet.channel, ResourceLocation.of("minecraft:brand"))
        assertEquals(packet.data, byteArrayOf(brand.length.toByte()) + brand.toByteArray())
        assertNoPacket()
    }

    private fun withFakeBrand(fakeBrand: Boolean, run: (PlaySession) -> Unit) {
        val session = createSession()
        val profile = session.profiles.session
        val previous = profile.fakeBrand
        profile.fakeBrand = fakeBrand
        try {
            run(session)
        } finally {
            profile.fakeBrand = previous
        }
    }

    fun `client brand is libreblock without fake brand`() {
        withFakeBrand(false) { it.assertBrand("libreblock") }
    }

    fun `client brand is vanilla with fake brand`() {
        withFakeBrand(true) { it.assertBrand("vanilla") }
    }
}
