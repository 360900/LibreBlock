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

package org.libreblock.data.world.environment

import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.text.TextComponentDecoder

/** The value of the bed rule attributes: it only has to decode, the server applies it. */
data class BedRule(
    val canSleep: Condition,
    val canSetSpawn: Condition,
    val destroyOnUse: Boolean = false,
    val destroyOnLeave: Boolean = false,
    val errorMessage: Any? = null,
) {
    enum class Condition {
        ALWAYS,
        WHEN_DARK,
        NEVER,
    }

    companion object {
        private val NO_SLEEP = mapOf("translate" to "block.minecraft.bed.no_sleep")
        val BED = BedRule(Condition.WHEN_DARK, Condition.ALWAYS, errorMessage = NO_SLEEP)
        val STRAW_BED = BedRule(Condition.WHEN_DARK, Condition.NEVER, destroyOnLeave = true, errorMessage = NO_SLEEP)

        private fun condition(value: Any?) = Condition.entries.firstOrNull { it.name.lowercase() == value }

        /** Null when a field does not decode. */
        fun parse(value: Any?): BedRule? = try {
            val map = value as? Map<*, *> ?: return null
            BedRule(
                condition(map["can_sleep"]) ?: return null,
                condition(map["can_set_spawn"]) ?: return null,
                map["destroy_on_use"]?.let { AttributeKind.Bool.parse(it) ?: return null } ?: false,
                map["destroy_on_leave"]?.let { AttributeKind.Bool.parse(it) ?: return null } ?: false,
                map["error_message"]?.let { TextComponentDecoder.decodeChecked(it, true, null, DialogCodec.ANY, { _, _ -> }) },
            )
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
