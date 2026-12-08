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

package org.libreblock.data.registries.blocks.base

import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.util.InputStreamUtil.readJson
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.KUtil.toResourceLocation

/** Base properties of every vanilla block, implementing spec `block/properties`. */
object BlockBases {
    private val FILE = libreblock("blocks/properties.json")

    val bases: Map<ResourceLocation, BlockBase> by lazy {
        IntegratedAssets.DEFAULT[FILE].readJson<Map<String, Map<String, Any?>>>().entries.associate { (id, data) -> id.toResourceLocation() to data.base() }
    }

    operator fun get(block: ResourceLocation) = bases[block]

    private fun Map<String, Any?>.base(): BlockBase {
        val offset = this["offset"]?.let { it as Map<*, *> }

        return BlockBase(
            destroyTime = float("destroy_time", 0.0f),
            resistance = float("resistance", 0.0f),
            toolRequired = this["tool"] == true,
            sound = when (val sound = this["sound"]) {
                is List<*> -> sound.rules(BlockBase.STONE) { it?.toResourceLocation() }
                else -> StateRules.of(if ("sound" in this) sound?.toResourceLocation() else BlockBase.STONE)
            },
            occludes = this["occludes"] != false,
            air = this["air"] == true,
            replaceable = this["replaceable"] == true,
            light = (this["light"] as List<*>?)?.rules(0) { (it as Number).toInt() } ?: StateRules.of(0),
            offset = offset?.let { RandomOffset(it["type"] == "xyz", (it["xz"] as Number?)?.toFloat() ?: 0.25f, (it["y"] as Number?)?.toFloat() ?: 0.2f) },
            friction = float("friction", 0.6f),
            speed = float("speed", 1.0f),
            jump = float("jump", 1.0f),
            bounce = float("bounce", 0.0f),
            fallReduction = float("fall_reduction", 0.0f),
        )
    }

    private fun Map<String, Any?>.float(key: String, default: Float) = (this[key] as Number?)?.toFloat() ?: default

    private fun <T> List<*>.rules(default: T, value: (Any?) -> T) = StateRules(map { rule ->
        val (condition, result) = rule as List<*>
        (condition as String).split(',').filter { it.isNotEmpty() }.associate { it.substringBefore('=') to it.substringAfter('=') } to value(result)
    }, default)
}
