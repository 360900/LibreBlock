/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.data.registries.particle

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.registries.registry.codec.IdentifierCodec

data class ParticleType(
    override val identifier: ResourceLocation,
    val overrideLimiter: Boolean = identifier in LIMITER_OVERRIDING,
) : RegistryItem() {

    fun default(): ParticleData {
        return ParticleData(this)
    }

    override fun toString() = identifier.toString()

    companion object : IdentifierCodec<ParticleType> {
        /** The limiter-overriding types of spec `rendering/particles`, Data and identifiers; the list is exhaustive. */
        val LIMITER_OVERRIDING = setOf(
            "block_marker", "damage_indicator", "elder_guardian", "geyser", "geyser_base", "geyser_poof", "geyser_plume", "explosion_emitter",
            "explosion", "gust", "gust_emitter_large", "gust_emitter_small", "sonic_boom", "sculk_charge", "sculk_charge_pop", "vibration", "poof",
            "glow_squid_ink", "glow", "wax_on", "wax_off", "electric_spark", "scrape", "spit", "squid_ink", "sweep_attack", "trial_spawner_detection",
            "trial_spawner_detection_ominous", "vault_connection", "ominous_spawning", "campfire_cosy_smoke", "campfire_signal_smoke",
        ).map { minecraft(it) }.toSet()

        override fun deserialize(registries: Registries?, identifier: ResourceLocation, data: Map<String, Any>) = ParticleType(identifier)
    }
}
