/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.gui.rendering.camera.arm

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import kotlin.math.floor

/** Item use animations (protocol/item-components ids) and the first-person item rules 42, 56 and 57 of spec rendering/camera. */
enum class UseAnimations {
    NONE,
    EAT,
    DRINK,
    BLOCK,
    BOW,
    TRIDENT,
    CROSSBOW,
    SPYGLASS,
    TOOT_HORN,
    BRUSH,
    BUNDLE,
    SPEAR,
    ;

    companion object {
        val VALUES = entries.toTypedArray()
        const val LONG = 72000
        val BOW_ITEM = minecraft("bow")
        val CROSSBOW_ITEM = minecraft("crossbow")
        val TRIDENT_ITEM = minecraft("trident")
        val SPYGLASS_ITEM = minecraft("spyglass")
        val GOAT_HORN = minecraft("goat_horn")
        val BRUSH_ITEM = minecraft("brush")
        val SHIELD = minecraft("shield")
        val ENDER_EYE = minecraft("ender_eye")
        private const val BLOCKS_ATTACKS = "minecraft:blocks_attacks"
        private const val KINETIC_WEAPON = "minecraft:kinetic_weapon"
        private const val CHARGED_PROJECTILES = "minecraft:charged_projectiles"
        private const val INSTRUMENT = "minecraft:instrument"

        operator fun get(id: Int) = VALUES.getOrNull(id) ?: NONE

        private fun instrument(stack: ItemStack): Int {
            val value = ItemData[stack, INSTRUMENT] ?: return 0
            val inline = (value as? Codecs.IdOr<*>)?.value as? Map<*, *> ?: value as? Map<*, *> ?: return 0
            val seconds = (inline["use_duration"] as? Number)?.toFloat() ?: return 0
            return floor(seconds * 20.0f).toInt()
        }

        private fun consumable(stack: ItemStack) = ItemData.consumable(stack)?.let { consumable -> Pair(VALUES.firstOrNull { it.name.equals(consumable.animation, true) } ?: NONE, (consumable.seconds * 20.0f).toInt()) }

        /** Rule 57: the use animation and use duration D. */
        fun of(stack: ItemStack): Pair<UseAnimations, Int> {
            val identifier = stack.item.identifier
            val fixed = when {
                identifier == BOW_ITEM -> Pair(BOW, LONG)
                identifier == CROSSBOW_ITEM -> Pair(CROSSBOW, LONG)
                identifier == TRIDENT_ITEM -> Pair(TRIDENT, LONG)
                identifier == SPYGLASS_ITEM -> Pair(SPYGLASS, 1200)
                identifier == GOAT_HORN -> Pair(TOOT_HORN, instrument(stack))
                identifier == BRUSH_ITEM -> Pair(BRUSH, 200)
                identifier.namespace == "minecraft" && identifier.path.endsWith("bundle") -> Pair(BUNDLE, 200)
                else -> null
            }
            if (fixed != null) return fixed
            val result = consumable(stack)
                ?: if (ItemData.has(stack, BLOCKS_ATTACKS)) Pair(BLOCK, LONG) else null
                    ?: if (ItemData.has(stack, KINETIC_WEAPON)) Pair(SPEAR, LONG) else Pair(NONE, 0)
            return if (identifier == ENDER_EYE) Pair(result.first, 0) else result
        }

        fun isSpear(stack: ItemStack) = stack.item.identifier.namespace == "minecraft" && stack.item.identifier.path.endsWith("_spear")

        fun isBowOrCrossbow(stack: ItemStack?) = stack != null && (stack.item.identifier == BOW_ITEM || stack.item.identifier == CROSSBOW_ITEM)

        fun isChargedCrossbow(stack: ItemStack?): Boolean {
            if (stack == null || stack.item.identifier != CROSSBOW_ITEM) return false
            return ItemData.templates(stack, CHARGED_PROJECTILES).isNotEmpty()
        }

        /** Rule 42: the hands to draw; [using] is the hand in use, or null. */
        fun hands(main: ItemStack?, off: ItemStack?, using: Hands?): Set<Hands> {
            val both = setOf(Hands.MAIN, Hands.OFF)
            if (!isBowOrCrossbow(main) && !isBowOrCrossbow(off)) return both
            if (using == null) return if (isChargedCrossbow(main)) setOf(Hands.MAIN) else both
            val used = if (using == Hands.MAIN) main else off
            if (!isBowOrCrossbow(used)) return if (using == Hands.MAIN && isChargedCrossbow(off)) setOf(Hands.MAIN) else both
            return setOf(using)
        }

        /** Rule 56: charge ticks from the quick charge level. */
        fun chargeTicks(quickCharge: Int) = floor((1.25f - 0.25f * quickCharge) * 20.0f).toInt()
    }
}
