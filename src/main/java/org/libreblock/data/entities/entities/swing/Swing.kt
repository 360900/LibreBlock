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


package org.libreblock.data.entities.entities.swing

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.identified.Namespaces.minecraft

/** Swing animation types of `minecraft:attack_animation` and `minecraft:interact_animation` (protocol/item-components). */
enum class SwingTypes {
    NONE,
    WHACK,
    STAB,
    ;

    companion object {
        val VALUES = entries.toTypedArray()
        const val DEFAULT_DURATION = 6
        private val ATTACK = minecraft("attack_animation")
        private val INTERACT = minecraft("interact_animation")

        operator fun get(id: Int) = VALUES.getOrNull(id) ?: WHACK

        /** Spec rendering/camera rule 47: type and base duration from the stack, default whack, 6 ticks. */
        fun of(stack: ItemStack?, attack: Boolean): Pair<SwingTypes, Int> {
            val data = stack?.components?.get(if (attack) ATTACK else INTERACT) as? Map<*, *> ?: return Pair(WHACK, DEFAULT_DURATION)
            return Pair(this[(data["type"] as? Number)?.toInt() ?: 1], (data["duration"] as? Number)?.toInt() ?: DEFAULT_DURATION)
        }
    }
}

/** Swing state of spec rendering/camera, rules 47 to 51. */
class Swing {
    data class Active(val hand: Hands, val type: SwingTypes, val duration: Int, val adjusted: Int)

    var active: Active? = null
        private set
    var hand = Hands.MAIN
        private set
    var type = SwingTypes.WHACK
        private set
    var ticks = 0
        private set
    var value0 = 0.0f
        private set
    var value = 0.0f
        private set

    /** Rule 49; returns false when refused. */
    fun start(hand: Hands, type: SwingTypes, duration: Int, adjusted: Int): Boolean {
        val active = this.active
        if (active != null && ticks > 0 && ticks <= active.adjusted / 2) return false
        this.hand = hand
        this.type = type
        val next = Active(hand, type, duration, adjusted)
        if (active != next) {
            value = 0.0f
            value0 = 0.0f
        }
        this.active = next
        ticks = 0
        return true
    }

    /** Rule 50. */
    fun tick() {
        value0 = value
        val active = this.active
        if (active == null) {
            value = 0.0f
            return
        }
        if (active.adjusted > 0) value = minOf(ticks.toFloat() / active.adjusted, 1.0f)
        if (ticks > active.adjusted) {
            this.active = null
            value = 0.0f
        }
        ticks++
    }

    /** Rule 51. */
    fun value(partial: Float) = if (value >= value0) value0 + partial * (value - value0) else value0 + partial * (value + 1.0f - value0)

    companion object {

        /** Rule 48: [haste] is the larger amplifier of haste and conduit power, [fatigue] the mining fatigue amplifier. */
        fun adjust(duration: Int, haste: Int?, fatigue: Int?) = when {
            haste != null -> duration - (1 + haste)
            fatigue != null -> duration + (1 + fatigue) * 2
            else -> duration
        }
    }
}
