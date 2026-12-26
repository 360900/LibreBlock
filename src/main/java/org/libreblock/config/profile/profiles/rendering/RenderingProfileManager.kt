/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config.profile.profiles.rendering

import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.config.profile.storage.StorageProfileManager

object RenderingProfileManager : StorageProfileManager<RenderingProfile>() {
    override val type get() = RenderingProfile
    override val latestVersion get() = 3

    override fun migrate(version: Int, data: ObjectNode) = when (version) {
        1 -> migrate1(data)
        2 -> migrate2(data)
        else -> Unit
    }

    /**
     * The first release: old defaults make place for the new ones, the switches of the camera effects became strengths, and some ranges are smaller.
     * A later file of this version has the glint and the darkness scale.
     */
    private fun migrate1(data: ObjectNode) {
        data["biome"]?.get("blending")?.nullCast<ObjectNode>()?.let {
            it.remove("algorithm")
            if ("glint" !in data && it["radius"]?.asInt() == 5) it.remove("radius")
            it.clamp("radius", 0.0, 7.0)
        }
        data["light"]?.nullCast<ObjectNode>()?.let { if ("darkness_scale" !in it && it["gamma"]?.asDouble() == 0.0) it.remove("gamma") }
        val camera = data["camera"]?.nullCast<ObjectNode>() ?: return
        camera.clamp("fov", 30.0, 110.0)
        if (camera.off("dynamic_fov") && "fov_effects" !in camera) camera.put("fov_effects", 0.0)
        val shaking = camera["shaking"]?.nullCast<ObjectNode>() ?: return
        if ("damage_tilt" !in shaking) {
            val amplifier = shaking["amplifier"]?.asDouble() ?: 1.0
            if (shaking.off("enabled") || shaking.off("damage")) shaking.put("damage_tilt", 0.0) else if (amplifier < 1.0) shaking.put("damage_tilt", amplifier.coerceAtLeast(0.0))
        }
        if (shaking.off("enabled")) shaking.put("walking", false)
    }

    private operator fun ObjectNode.contains(name: String) = has(name)

    private fun ObjectNode.off(name: String) = this[name]?.let { it.isBoolean && !it.booleanValue() } == true

    /** Only for a number: anything else is reported as damaged. */
    private fun ObjectNode.clamp(name: String, min: Double, max: Double) {
        val value = this[name]?.takeIf { it.isNumber && it.doubleValue() !in min..max } ?: return
        val clamped = value.doubleValue().coerceIn(min, max)
        if (value.isIntegralNumber) put(name, clamped.toInt()) else put(name, clamped)
    }

    /** The old defaults of the cloud distance and layers were stored while they had no effect. */
    private fun migrate2(data: ObjectNode) {
        val clouds = data["sky"]?.get("clouds")?.nullCast<ObjectNode>() ?: return
        if (clouds["max_distance"]?.asDouble() == 60.0) clouds.remove("max_distance")
        if (clouds["layers"]?.asInt() == 3) clouds.remove("layers")
    }
}
