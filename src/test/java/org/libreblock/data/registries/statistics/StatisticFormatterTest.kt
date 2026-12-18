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

import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.ResourceLocation
import kotlin.test.assertEquals

class StatisticFormatterTest {

    private fun StatisticFormatter.format(vararg values: Int) = values.map { format(it) }

    @Test
    fun default() {
        assertEquals(listOf("0", "1,234,567", "-1,000"), StatisticFormatter.DEFAULT.format(0, 1234567, -1000))
    }

    @Test
    fun `divide by ten`() {
        assertEquals(listOf("0.00", "0.50", "12.30", "1000.00"), StatisticFormatter.DIVIDE_BY_TEN.format(0, 5, 123, 10000))
    }

    @Test
    fun distance() {
        assertEquals(listOf("-100 cm", "0 cm", "50 cm", "0.51 m", "500.00 m", "0.50 km", "1.23 km"), StatisticFormatter.DISTANCE.format(-100, 0, 50, 51, 50000, 50001, 123456))
    }

    @Test
    fun time() {
        assertEquals(
            listOf("-1.0 s", "0.0 s", "0.05 s", "30.0 s", "0.50 min", "30.00 min", "0.50 h", "12.00 h", "0.50 d", "182.50 d", "0.50 y"),
            StatisticFormatter.TIME.format(-20, 0, 1, 600, 601, 36000, 36001, 864000, 864001, 315360000, 315360001),
        )
    }

    @Test
    fun `custom statistic formatters`() {
        fun of(path: String) = StatisticFormatter.of(ResourceLocation("minecraft", path))
        assertEquals(StatisticFormatter.TIME, of("play_time"))
        assertEquals(StatisticFormatter.TIME, of("sneak_time"))
        assertEquals(StatisticFormatter.DISTANCE, of("nautilus_one_cm"))
        assertEquals(StatisticFormatter.DISTANCE, of("walk_one_cm"))
        assertEquals(StatisticFormatter.DISTANCE, of("custom_one_cm"))
        assertEquals(StatisticFormatter.DISTANCE, StatisticFormatter.of(ResourceLocation("other", "travel_one_cm")))
        assertEquals(StatisticFormatter.DIVIDE_BY_TEN, of("damage_resisted"))
        assertEquals(StatisticFormatter.DEFAULT, of("jump"))
        assertEquals(StatisticFormatter.DEFAULT, of("sleep_in_straw_bed"))
        assertEquals(StatisticFormatter.DEFAULT, StatisticFormatter.of(ResourceLocation("other", "play_time")))
    }
}
