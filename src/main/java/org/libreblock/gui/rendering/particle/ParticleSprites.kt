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

package org.libreblock.gui.rendering.particle

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

/** An ordered particle sprite set of spec `rendering/particles`, rule 20 and Data and identifiers. */
class ParticleSprites(val names: List<ResourceLocation>) {

    override fun toString() = names.toString()

    companion object {
        private fun of(vararg names: String) = ParticleSprites(names.map { minecraft(it) })
        private fun up(prefix: String, from: Int, to: Int) = ParticleSprites((from..to).map { minecraft("$prefix$it") })
        private fun down(prefix: String, from: Int, to: Int) = ParticleSprites((from downTo to).map { minecraft("$prefix$it") })
        private fun padded(prefix: String) = ParticleSprites((1..8).map { minecraft("${prefix}_0$it") })

        val ANGRY = of("angry")
        val BUBBLE = of("bubble")
        val BUBBLE_WHITE = of("bubble_white")
        val NOXIOUS_GAS = padded("noxious_gas")
        val GEYSER_BASE = padded("geyser_base")
        val GEYSER_POOF = padded("geyser_poof")
        val GEYSER_PLUME = padded("geyser_plume")
        val GENERIC = down("generic_", 7, 0)
        val GENERIC_UP = up("generic_", 0, 7)
        val GENERIC_0 = of("generic_0")
        val COPPER_FIRE_FLAME = of("copper_fire_flame")
        val CRITICAL_HIT = of("critical_hit")
        val DAMAGE = of("damage")
        val DRAGON_BREATH = of("generic_5", "generic_6", "generic_7")
        val DRIP_HANG = of("drip_hang")
        val DRIP_FALL = of("drip_fall")
        val DRIP_LAND = of("drip_land")
        val EFFECT = down("effect_", 7, 0)
        val SPELL = down("spell_", 7, 0)
        val ENCHANTED_HIT = of("enchanted_hit")
        val ENCHANT = ParticleSprites(('a'..'z').map { minecraft("sga_$it") })
        val GLITTER = down("glitter_", 7, 0)
        val EXPLOSION = up("explosion_", 0, 15)
        val FREEZING = up("freezing_", 0, 5)
        val GUST = up("gust_", 0, 11)
        val SMALL_GUST = up("small_gust_", 0, 6)
        val SONIC_BOOM = up("sonic_boom_", 0, 15)
        val SPARK = down("spark_", 7, 0)
        val SPLASH = up("splash_", 0, 3)
        val FLAME = of("flame")
        val INFESTED = of("infested")
        val CHERRY = up("cherry_", 0, 11)
        val PALE_OAK = up("pale_oak_", 0, 11)
        val RED_POPLAR = up("red_poplar_", 1, 4)
        val ORANGE_POPLAR = up("orange_poplar_", 1, 4)
        val YELLOW_POPLAR = up("yellow_poplar_", 1, 4)
        val LEAF = up("leaf_", 0, 11)
        val SCULK_SOUL = up("sculk_soul_", 0, 10)
        val SCULK_CHARGE = up("sculk_charge_", 0, 6)
        val SCULK_CHARGE_POP = up("sculk_charge_pop_", 0, 3)
        val SOUL_FIRE_FLAME = of("soul_fire_flame")
        val SOUL = up("soul_", 0, 10)
        val FLASH = of("flash")
        val GLINT = of("glint")
        val HEART = of("heart")
        val VIBRATION = of("vibration")
        val LAVA = of("lava")
        val NOTE = of("note")
        val SWEEP = up("sweep_", 0, 7)
        val BUBBLE_POP = up("bubble_pop_", 0, 4)
        val NAUTILUS = of("nautilus")
        val BIG_SMOKE = up("big_smoke_", 0, 11)
        val GLOW = of("glow")
        val SHRIEK = of("shriek")
        val TRIAL_DETECTION = up("trial_spawner_detection_", 0, 4)
        val TRIAL_DETECTION_OMINOUS = up("trial_spawner_detection_ominous_", 0, 4)
        val VAULT_CONNECTION = of("vault_connection")
        val OMINOUS_SPAWNING = of("ominous_spawning")
        val RAID_OMEN = of("raid_omen")
        val TRIAL_OMEN = of("trial_omen")
        val FIREFLY = of("firefly")
        val SULFUR_CUBE_GOO = of("sulfur_cube_goo")

        val ALL = listOf(
            ANGRY, BUBBLE, BUBBLE_WHITE, NOXIOUS_GAS, GEYSER_BASE, GEYSER_POOF, GEYSER_PLUME, GENERIC, GENERIC_UP, GENERIC_0, COPPER_FIRE_FLAME,
            CRITICAL_HIT, DAMAGE, DRAGON_BREATH, DRIP_HANG, DRIP_FALL, DRIP_LAND, EFFECT, SPELL, ENCHANTED_HIT, ENCHANT, GLITTER, EXPLOSION, FREEZING,
            GUST, SMALL_GUST, SONIC_BOOM, SPARK, SPLASH, FLAME, INFESTED, CHERRY, PALE_OAK, RED_POPLAR, ORANGE_POPLAR, YELLOW_POPLAR, LEAF, SCULK_SOUL,
            SCULK_CHARGE, SCULK_CHARGE_POP, SOUL_FIRE_FLAME, SOUL, FLASH, GLINT, HEART, VIBRATION, LAVA, NOTE, SWEEP, BUBBLE_POP, NAUTILUS, BIG_SMOKE,
            GLOW, SHRIEK, TRIAL_DETECTION, TRIAL_DETECTION_OMINOUS, VAULT_CONNECTION, OMINOUS_SPAWNING, RAID_OMEN, TRIAL_OMEN, FIREFLY, SULFUR_CUBE_GOO,
        )
    }
}
