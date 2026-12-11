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

package org.libreblock.data.container.stack

import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.protocol.buffers.codec.Codecs

/**
 * The item's default component map used to normalize received patches.
 *
 * The complete map comes from the data generator's Default Components report, which the client does not ship, so
 * only the components every item shares are known. Item-specific defaults can be registered (tests do this for the
 * spec's apple, iron sword, nether star and totem of undying vectors).
 */
object ItemDefaults {
    private val overrides = mutableMapOf<ResourceLocation, Map<ResourceLocation, Any?>>()

    fun register(item: ResourceLocation, defaults: Map<ResourceLocation, Any?>) {
        overrides[item] = defaults
    }

    fun of(item: Item, registries: Registries): Map<ResourceLocation, Any?> {
        overrides[item.identifier]?.let { return it }
        val common = common(registries)
        if (item.identifier !in WAYPOINT_HIDING_HEADWEAR) return common
        return common + (ATTRIBUTE_MODIFIERS to listOf(waypointHide(registries)))
    }

    /** The hidden head slot modifier that hides the wearer from the locator bar (spec world/waypoints statement 14). */
    fun waypointHide(registries: Registries): Map<String, Any?> = linkedMapOf(
        "attribute" to registries.attribute.getId(MinecraftAttributes.WAYPOINT_TRANSMIT_RANGE.identifier),
        "id" to "minecraft:waypoint_transmit_range_hide",
        "amount" to -1.0,
        "operation" to 2,
        "slot" to 7,
        "display_type" to 1,
        "display_value" to null,
    )

    /** The registered item-specific defaults of [item], or null. */
    fun specific(item: ResourceLocation): Map<ResourceLocation, Any?>? = overrides[item]

    /** Every registered item-specific default map. */
    fun specific(): Collection<Map<ResourceLocation, Any?>> = overrides.values

    fun common(registries: Registries): Map<ResourceLocation, Any?> = linkedMapOf(
        MAX_STACK_SIZE to 64,
        LORE to emptyList<Any>(),
        ENCHANTMENTS to emptyMap<Int, Int>(),
        REPAIR_COST to 0,
        USE_EFFECTS to linkedMapOf("can_sprint" to false, "interact_vibrations" to true, "speed_multiplier" to 0.2f),
        ATTRIBUTE_MODIFIERS to emptyList<Any>(),
        RARITY to 0,
        BREAK_SOUND to Codecs.IdOr(registries.soundEvent.getId(minecraft("entity.item.break")), null),
        TOOLTIP_DISPLAY to linkedMapOf(
            "split_lines" to true,
            "hide_tooltip" to false,
            "hidden_components" to emptyList<Int>(),
        ),
        ATTACK_ANIMATION to linkedMapOf("type" to 1, "duration" to 6),
        INTERACT_ANIMATION to linkedMapOf("type" to 1, "duration" to 6),
        DISPENSE_BEHAVIOR to "minecraft:default",
    )

    /** Structural equality, field by field, with the spec's NaN and potion effect rules. */
    fun equals(value: Any?, default: Any?): Boolean {
        if (value is Float && default is Float) return value.toRawBits() == default.toRawBits() || (value.isNaN() && default.isNaN())
        if (value is Double && default is Double) return value.toRawBits() == default.toRawBits() || (value.isNaN() && default.isNaN())
        if (value is Codecs.IdSet && default is Codecs.IdSet) return value == default
        if (value is List<*> && default is List<*>) {
            if (value.size != default.size) return false
            return value.indices.all { equals(value[it], default[it]) }
        }
        if (value is Map<*, *> && default is Map<*, *>) {
            val effect = value["amplifier"] != null && value["duration"] != null
            val valueKeys = value.keys.map { it.toString() }.filter { !(effect && it == "hidden_effect") }
            val defaultKeys = default.keys.map { it.toString() }.filter { !(effect && it == "hidden_effect") }
            if (valueKeys.toSet() != defaultKeys.toSet()) return false
            return valueKeys.all { key -> equals(value[key], default[key]) }
        }
        return value == default
    }

    private val MAX_STACK_SIZE = minecraft("max_stack_size")
    private val LORE = minecraft("lore")
    private val ENCHANTMENTS = minecraft("enchantments")
    private val REPAIR_COST = minecraft("repair_cost")
    private val USE_EFFECTS = minecraft("use_effects")
    private val ATTRIBUTE_MODIFIERS = minecraft("attribute_modifiers")
    private val RARITY = minecraft("rarity")
    private val BREAK_SOUND = minecraft("break_sound")
    private val TOOLTIP_DISPLAY = minecraft("tooltip_display")
    private val ATTACK_ANIMATION = minecraft("attack_animation")
    private val INTERACT_ANIMATION = minecraft("interact_animation")
    private val DISPENSE_BEHAVIOR = minecraft("dispense_behavior")
    private val WAYPOINT_HIDING_HEADWEAR = setOf("carved_pumpkin", "skeleton_skull", "wither_skeleton_skull", "player_head", "zombie_head", "creeper_head", "dragon_head", "piglin_head").map { minecraft(it) }.toSet()
}
