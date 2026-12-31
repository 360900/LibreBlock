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

package org.libreblock.data.registries

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** The enabled feature set and the feature-filtered registries of spec other/gaps-6 statements 7 and 8. */
object FeatureFlags {
    val VANILLA = minecraft("vanilla")
    val KNOWN = setOf(VANILLA, minecraft("trade_rebalance"), minecraft("redstone_experiments"), minecraft("minecart_improvements"))
    val FILTERED = setOf(minecraft("item"), minecraft("block"), minecraft("entity_type"), minecraft("game_rule"), minecraft("menu"), minecraft("potion"), minecraft("mob_effect"))
    private val GAME_RULE = minecraft("game_rule")
    private val MAX_MINECART_SPEED = minecraft("max_minecart_speed")
    private val MINECART_IMPROVEMENTS = setOf(minecraft("minecart_improvements"))
    private val REQUIRES_VANILLA = setOf(VANILLA)

    /** The set an `update_enabled_features` packet gives: the listed flags the client knows, or that are [older] releases' own. */
    fun enabled(flags: Collection<ResourceLocation>, older: Set<ResourceLocation> = emptySet()): Set<ResourceLocation> {
        val enabled = LinkedHashSet<ResourceLocation>()
        for (flag in flags) {
            if (flag in KNOWN || flag in older) enabled += flag else Log.log(LogMessageType.NETWORK_IN, LogLevels.WARN) { "Unknown feature flag $flag" }
        }
        return enabled
    }

    fun required(registry: ResourceLocation, id: ResourceLocation): Set<ResourceLocation> = when {
        registry !in FILTERED -> emptySet()
        registry != GAME_RULE -> REQUIRES_VANILLA
        id == MAX_MINECART_SPEED -> MINECART_IMPROVEMENTS
        else -> emptySet()
    }

    fun visible(registry: ResourceLocation, id: ResourceLocation, enabled: Set<ResourceLocation>) = enabled.containsAll(required(registry, id))
}
