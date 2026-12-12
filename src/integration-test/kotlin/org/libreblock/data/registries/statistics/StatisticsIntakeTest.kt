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

package org.libreblock.data.registries.statistics

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVector
import org.libreblock.protocol.packets.s2c.play.StatisticsS2CP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["protocol"])
class StatisticsIntakeTest {
    private val registries: Registries get() = CreativeTestUtil.vanilla

    fun `stat types of 26_4`() {
        assertEquals(registries.statistic.size, 9)
        assertEquals(registries.statistic[0].identifier, minecraft("mined"))
        assertEquals(registries.statistic[0].unit, StatisticUnits.BLOCK)
        assertEquals(registries.statistic[1].unit, StatisticUnits.ITEM)
        assertEquals(registries.statistic[5].identifier, minecraft("dropped"))
        assertEquals(registries.statistic[6].unit, StatisticUnits.ENTITY_TYPE)
        assertEquals(registries.statistic[8].identifier, minecraft("custom"))
        assertEquals(registries.statistic[8].unit, StatisticUnits.CUSTOM)
    }

    fun `custom statistics of 26_4`() {
        assertEquals(registries.customStatistic.size, 78)
        assertEquals(registries.customStatistic[22], minecraft("nautilus_one_cm"))
        assertEquals(registries.customStatistic[61], minecraft("sleep_in_straw_bed"))
        assertEquals(registries.customStatistic[77], minecraft("interact_with_smithing_table"))
    }

    fun `award stats replaces values and needs a login`() {
        val session = SessionTestUtil.createSession().also { it.registries.parent = registries }
        val packet = readVector(session, "04 01 08 06 05", ::StatisticsS2CP)
        session.player.statistics = null
        assertTrue(runCatching { packet.handle(session) }.isFailure)

        val counter = StatisticsCounter()
        session.player.statistics = counter
        var loaded = 0
        counter.listener = { loaded++ }
        packet.handle(session)
        packet.handle(session)
        assertEquals(counter[minecraft("custom"), 6], 5)
        assertEquals(counter[minecraft("custom"), 7], 0)
        assertEquals(loaded, 2)
        assertNull(counter.keys(minecraft("mined")).firstOrNull())
    }

    fun `award stats keyed by air decodes`() {
        val session = SessionTestUtil.createSession().also { it.registries.parent = registries }
        val packet = readVector(session, "04 03 01 00 03 01 01 04 00 00 02", ::StatisticsS2CP)
        val counter = StatisticsCounter()
        session.player.statistics = counter
        packet.handle(session)
        assertEquals(counter.keys(minecraft("crafted")), listOf(registries.item[1]))
        assertEquals(counter[minecraft("crafted"), registries.item[1]], 4)
        assertEquals(counter[minecraft("mined"), registries.block[0]], 2)
    }
}
