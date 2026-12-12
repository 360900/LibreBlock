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

package org.libreblock.data.registries.effects.potion

import org.libreblock.data.registries.effects.IntegratedStatusEffects
import org.libreblock.data.registries.effects.StatusEffectType
import org.libreblock.data.registries.effects.properties.categories.CategorizedEffect
import org.libreblock.data.registries.effects.properties.categories.StatusEffectCategories
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.text.formatting.color.Colored

/** The built-in potions of 26.4 and what a potion contents value expands to (data/potion-effects). */
object Potions {
    const val INFINITE = -1

    data class Effect(
        val effect: ResourceLocation,
        val amplifier: Int,
        val duration: Int,
        val ambient: Boolean = false,
        val showParticles: Boolean = true,
        val showIcon: Boolean = true,
    )

    class Potion(val identifier: ResourceLocation, val baseName: String, val effects: List<Effect>)

    /** In registry order (data/builtin-registries, section 13). */
    val ENTRIES: List<Potion> = listOf(
        potion("water"),
        potion("mundane"),
        potion("thick"),
        potion("awkward"),
        potion("night_vision", effect("night_vision", 0, 3600)),
        potion("long_night_vision", effect("night_vision", 0, 9600)),
        potion("invisibility", effect("invisibility", 0, 3600)),
        potion("long_invisibility", effect("invisibility", 0, 9600)),
        potion("leaping", effect("jump_boost", 0, 3600)),
        potion("long_leaping", effect("jump_boost", 0, 9600)),
        potion("strong_leaping", effect("jump_boost", 1, 1800)),
        potion("fire_resistance", effect("fire_resistance", 0, 3600)),
        potion("long_fire_resistance", effect("fire_resistance", 0, 9600)),
        potion("swiftness", effect("speed", 0, 3600)),
        potion("long_swiftness", effect("speed", 0, 9600)),
        potion("strong_swiftness", effect("speed", 1, 1800)),
        potion("slowness", effect("slowness", 0, 1800)),
        potion("long_slowness", effect("slowness", 0, 4800)),
        potion("strong_slowness", effect("slowness", 3, 400)),
        potion("turtle_master", effect("slowness", 3, 400), effect("resistance", 2, 400)),
        potion("long_turtle_master", effect("slowness", 3, 800), effect("resistance", 2, 800)),
        potion("strong_turtle_master", effect("slowness", 5, 400), effect("resistance", 3, 400)),
        potion("water_breathing", effect("water_breathing", 0, 3600)),
        potion("long_water_breathing", effect("water_breathing", 0, 9600)),
        potion("healing", effect("instant_health", 0, 1)),
        potion("strong_healing", effect("instant_health", 1, 1)),
        potion("harming", effect("instant_damage", 0, 1)),
        potion("strong_harming", effect("instant_damage", 1, 1)),
        potion("poison", effect("poison", 0, 900)),
        potion("long_poison", effect("poison", 0, 1800)),
        potion("strong_poison", effect("poison", 1, 432)),
        potion("regeneration", effect("regeneration", 0, 900)),
        potion("long_regeneration", effect("regeneration", 0, 1800)),
        potion("strong_regeneration", effect("regeneration", 1, 450)),
        potion("strength", effect("strength", 0, 3600)),
        potion("long_strength", effect("strength", 0, 9600)),
        potion("strong_strength", effect("strength", 1, 1800)),
        potion("weakness", effect("weakness", 0, 1800)),
        potion("long_weakness", effect("weakness", 0, 4800)),
        potion("luck", effect("luck", 0, 6000)),
        potion("slow_falling", effect("slow_falling", 0, 1800)),
        potion("long_slow_falling", effect("slow_falling", 0, 4800)),
        potion("wind_charged", effect("wind_charged", 0, 3600)),
        potion("weaving", effect("weaving", 0, 3600)),
        potion("oozing", effect("oozing", 0, 3600)),
        potion("infested", effect("infested", 0, 3600)),
        potion("freezing", effect("freezing", 0, 900)),
        potion("long_freezing", effect("freezing", 0, 1800)),
    )
    private val NAMES = ENTRIES.associateBy { it.identifier }

    private fun potion(name: String, vararg effects: Effect) = Potion(minecraft(name), name.removePrefix("long_").removePrefix("strong_"), effects.toList())

    private fun effect(name: String, amplifier: Int, duration: Int) = Effect(minecraft(name), amplifier, duration)

    operator fun get(identifier: ResourceLocation) = NAMES[identifier]

    /** The potion a contents value names, by registry id or by name. */
    fun of(potion: Any?, registries: Registries? = null): Potion? = when (potion) {
        is Number -> (registries?.potion?.getOrNull(potion.toInt()) ?: return ENTRIES.getOrNull(potion.toInt())).let { NAMES[it] }
        is ResourceLocation -> NAMES[potion]
        is String -> NAMES[ResourceLocation.of(potion)]
        else -> null
    }

    fun of(contents: Map<*, *>, registries: Registries? = null) = of(contents["potion_id"] ?: contents["potion"], registries)

    /** The potion's effects, then the custom ones, unmerged (rule 4). */
    fun effects(contents: Map<*, *>, registries: Registries? = null): List<Effect> {
        val base = of(contents, registries)?.effects ?: emptyList()
        val custom = contents["custom_effects"] as? List<*> ?: return base
        return base + custom.mapNotNull { custom(it, registries) }
    }

    fun hasEffects(contents: Map<*, *>, registries: Registries? = null) = effects(contents, registries).isNotEmpty()

    private fun custom(raw: Any?, registries: Registries?): Effect? {
        val map = raw as? Map<*, *> ?: return null
        val effect = when (val type = map["type_id"] ?: map["id"]) {
            is Number -> registries?.statusEffect?.getOrNull(type.toInt())?.identifier
            is ResourceLocation -> type
            is String -> ResourceLocation.of(type)
            else -> null
        } ?: return null
        val details = map["details"] as? Map<*, *> ?: map
        val particles = details["show_particles"] != false
        return Effect(
            effect,
            amplifier = (details["amplifier"] as? Number)?.toInt() ?: 0,
            duration = (details["duration"] as? Number)?.toInt() ?: 0,
            ambient = details["ambient"] == true,
            showParticles = particles,
            showIcon = details["show_icon"] as? Boolean ?: particles,
        )
    }

    private fun type(effect: ResourceLocation, registries: Registries?): StatusEffectType? = registries?.statusEffect?.get(effect) ?: IntegratedStatusEffects[effect]

    fun color(effect: ResourceLocation, registries: Registries? = null) = (type(effect, registries) as? Colored)?.color?.rgb

    fun harmful(effect: ResourceLocation, registries: Registries? = null) = (type(effect, registries) as? CategorizedEffect)?.category == StatusEffectCategories.HARMFUL

    /** Colour and weight of each effect that shows particles (rule 6). */
    fun weights(effects: List<Effect>, registries: Registries? = null): List<Pair<Int, Int>> = effects.mapNotNull { effect ->
        if (!effect.showParticles) return@mapNotNull null
        color(effect.effect, registries)?.let { it to effect.amplifier + 1 }
    }

    /** The opaque weighted mean of [colors], each a colour and its weight; null without weight. */
    fun mix(colors: List<Pair<Int, Int>>): Int? {
        var red = 0
        var green = 0
        var blue = 0
        var total = 0
        for ((color, weight) in colors) {
            red += weight * (color shr 16 and 0xFF)
            green += weight * (color shr 8 and 0xFF)
            blue += weight * (color and 0xFF)
            total += weight
        }
        if (total == 0) return null
        return (0xFF shl 24) or (red / total shl 16) or (green / total shl 8) or (blue / total)
    }

    /** The opaque contents colour, null for the tint source's default (rule 6). */
    fun color(contents: Map<*, *>, registries: Registries? = null): Int? {
        (contents["custom_color"] as? Number)?.let { return it.toInt() or (0xFF shl 24) }
        return mix(weights(effects(contents, registries), registries))
    }
}
