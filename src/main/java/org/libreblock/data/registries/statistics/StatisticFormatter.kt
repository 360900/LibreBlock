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

import org.libreblock.data.registries.identified.ResourceLocation
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Locale

/** Statistic value formats (spec ui/advancements-stats statement 40). */
enum class StatisticFormatter {
    DEFAULT {
        override fun format(value: Int): String = NumberFormat.getIntegerInstance(Locale.US).format(value)
    },
    DIVIDE_BY_TEN {
        override fun format(value: Int) = decimal(value * 0.1)
    },
    DISTANCE {
        override fun format(value: Int): String {
            val meters = value / 100.0
            val kilometers = meters / 1000.0
            return when {
                kilometers > 0.5 -> decimal(kilometers) + " km"
                meters > 0.5 -> decimal(meters) + " m"
                else -> "$value cm"
            }
        }
    },
    TIME {
        override fun format(value: Int): String {
            val seconds = value / 20.0
            val minutes = seconds / 60.0
            val hours = minutes / 60.0
            val days = hours / 24.0
            val years = days / 365.0
            return when {
                years > 0.5 -> decimal(years) + " y"
                days > 0.5 -> decimal(days) + " d"
                hours > 0.5 -> decimal(hours) + " h"
                minutes > 0.5 -> decimal(minutes) + " min"
                else -> shortest(seconds) + " s"
            }
        }
    },
    ;

    abstract fun format(value: Int): String

    companion object {
        private val TIME_STATISTICS = setOf("play_time", "total_world_time", "time_since_death", "time_since_rest", "sneak_time")
        private val DISTANCE_STATISTICS = setOf(
            "walk_one_cm", "crouch_one_cm", "sprint_one_cm", "walk_on_water_one_cm", "fall_one_cm", "climb_one_cm", "fly_one_cm", "walk_under_water_one_cm", "minecart_one_cm",
            "boat_one_cm", "pig_one_cm", "happy_ghast_one_cm", "horse_one_cm", "aviate_one_cm", "swim_one_cm", "strider_one_cm", "nautilus_one_cm",
        )
        private val DAMAGE_STATISTICS = setOf("damage_dealt", "damage_dealt_absorbed", "damage_dealt_resisted", "damage_taken", "damage_blocked_by_shield", "damage_absorbed", "damage_resisted")

        /** The format of a custom statistic; all other statistics use [DEFAULT]. */
        fun of(custom: ResourceLocation): StatisticFormatter {
            if (custom.namespace != "minecraft") return DEFAULT
            return when (custom.path) {
                in TIME_STATISTICS -> TIME
                in DISTANCE_STATISTICS -> DISTANCE
                in DAMAGE_STATISTICS -> DIVIDE_BY_TEN
                else -> DEFAULT
            }
        }

        private fun decimal(value: Double): String = DecimalFormat("########0.00", DecimalFormatSymbols.getInstance(Locale.ROOT)).apply { roundingMode = RoundingMode.HALF_EVEN }.format(value)

        private fun shortest(value: Double): String {
            val plain = BigDecimal(value.toString()).toPlainString()
            return if ('.' in plain) plain else "$plain.0"
        }
    }
}
