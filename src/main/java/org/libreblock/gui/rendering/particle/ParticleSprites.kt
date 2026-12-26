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

        /** The list of every particle type that has one, until a definition file is read. */
        val DEFAULTS: Map<ResourceLocation, ParticleSprites> = HashMap<ResourceLocation, ParticleSprites>().apply {
            fun put(sprites: ParticleSprites, vararg types: String) {
                for (type in types) this[minecraft(type)] = sprites
            }
            // a type with a single texture of its own name
            for (type in listOf("bubble", "copper_fire_flame", "enchanted_hit", "infested", "soul_fire_flame", "flash", "heart", "vibration", "lava", "note", "nautilus", "shriek", "vault_connection", "ominous_spawning", "raid_omen", "trial_omen", "firefly", "sulfur_cube_goo")) put(of(type), type)
            put(of("bubble"), "current_down", "bubble_column_up")
            put(of("bubble_white"), "sulfur_bubbles")
            put(of("angry"), "angry_villager")
            put(of("critical_hit"), "crit")
            put(of("damage"), "damage_indicator")
            put(of("flame"), "flame", "small_flame")
            put(of("glint"), "happy_villager", "composter", "pause_mob_growth", "reset_mob_growth", "egg_crack")
            put(of("glow"), "glow", "wax_on", "wax_off", "electric_spark", "scrape")
            put(of("drip_hang"), "dripping_lava", "dripping_water", "dripping_honey", "dripping_obsidian_tear", "dripping_dripstone_lava", "dripping_dripstone_water")
            put(of("drip_fall"), "falling_lava", "falling_water", "falling_honey", "falling_nectar", "falling_spore_blossom", "spore_blossom_air", "falling_obsidian_tear", "falling_dripstone_lava", "falling_dripstone_water")
            put(of("drip_land"), "landing_lava", "landing_honey", "landing_obsidian_tear")
            put(of("generic_0"), "trail", "mycelium", "underwater", "dolphin", "ash", "crimson_spore", "warped_spore", "white_ash")
            put(of("generic_5", "generic_6", "generic_7"), "dragon_breath")
            put(down("generic_", 7, 0), "cloud", "dust", "dust_color_transition", "falling_dust", "large_smoke", "poof", "smoke", "white_smoke", "sneeze", "spit", "squid_ink", "snowflake", "glow_squid_ink", "dust_plume")
            put(up("generic_", 0, 7), "portal", "reverse_portal")
            put(down("effect_", 7, 0), "effect", "entity_effect")
            put(down("spell_", 7, 0), "instant_effect", "witch")
            put(down("glitter_", 7, 0), "end_rod", "totem_of_undying")
            put(down("spark_", 7, 0), "firework")
            put(ParticleSprites(('a'..'z').map { minecraft("sga_$it") }), "enchant")
            put(up("explosion_", 0, 15), "explosion")
            put(up("freezing_", 0, 5), "freezing")
            put(up("gust_", 0, 11), "gust")
            put(up("small_gust_", 0, 6), "small_gust")
            put(up("sonic_boom_", 0, 15), "sonic_boom")
            put(up("splash_", 0, 3), "fishing", "rain", "splash")
            put(up("cherry_", 0, 11), "cherry_leaves")
            put(up("pale_oak_", 0, 11), "pale_oak_leaves")
            for (color in listOf("red", "orange", "yellow")) put(up("${color}_poplar_", 1, 4), "${color}_poplar_leaves")
            put(up("leaf_", 0, 11), "tinted_leaves")
            put(up("sculk_soul_", 0, 10), "sculk_soul")
            put(up("sculk_charge_", 0, 6), "sculk_charge")
            put(up("sculk_charge_pop_", 0, 3), "sculk_charge_pop")
            put(up("soul_", 0, 10), "soul")
            put(up("sweep_", 0, 7), "sweep_attack")
            put(up("bubble_pop_", 0, 4), "bubble_pop")
            put(up("big_smoke_", 0, 11), "campfire_cosy_smoke", "campfire_signal_smoke")
            for (type in listOf("trial_spawner_detection", "trial_spawner_detection_ominous")) put(up("${type}_", 0, 4), type)
            for (type in listOf("noxious_gas", "geyser_base", "geyser_poof", "geyser_plume")) put(padded(type), type)
        }
    }
}
