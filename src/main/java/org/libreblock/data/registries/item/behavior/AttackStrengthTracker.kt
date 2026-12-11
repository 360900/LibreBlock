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

package org.libreblock.data.registries.item.behavior

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.item.items.Item

/**
 * Attack strength and item-swap recharge tracker (spec item/client-behavior statements 35-37).
 */
class AttackStrengthTracker {
    var attackCounter: Int = 0
    var swapCounter: Int = 0

    private var lastMainHandItem: Item? = null

    /** Statement 35: increment both counters, then reset both if main-hand item type changed. */
    fun tick(mainHand: ItemStack?): Boolean {
        attackCounter++
        swapCounter++
        val currentItem = mainHand?.item
        if (currentItem == lastMainHandItem) return false
        resetAll()
        lastMainHandItem = currentItem
        return true
    }

    /** Statement 36.1: delay in ticks, computed in double then rounded to single precision. */
    fun delay(attackSpeed: Double): Float = ((1.0 / attackSpeed) * 20.0).toFloat()

    /** Statement 36.2: attack strength scale at partial tick [partialTick] in single precision. */
    fun attackStrengthScale(attackSpeed: Double, partialTick: Float = 0.5f): Float =
        ((attackCounter.toFloat() + partialTick) / delay(attackSpeed)).coerceIn(0.0f, 1.0f)

    /** Statement 36.3: item swap scale at partial tick [partialTick] in single precision. */
    fun itemSwapScale(attackSpeed: Double, partialTick: Float = 1.0f): Float =
        ((swapCounter.toFloat() + partialTick) / delay(attackSpeed)).coerceIn(0.0f, 1.0f)

    /** Statement 36.3: first-person equip height factor (`itemSwapScale(1.0)^3`). */
    fun equipHeightFactor(attackSpeed: Double): Float {
        val s = itemSwapScale(attackSpeed, 1.0f)
        return s * s * s
    }

    /** Statement 36.4: minimum attack charge check (used on client attack start with tolerance = 0). */
    fun isBlockedByMinimumCharge(mainHand: ItemStack?, attackSpeed: Double, tolerance: Float = 0.0f): Boolean {
        val minCharge = ItemData.minimumAttackCharge(mainHand)
        if (minCharge <= 0.0f) return false
        return (attackCounter.toFloat() + tolerance) / delay(attackSpeed) < minCharge
    }

    /** Statement 36.5: attack damage scaling factor `0.2 + s^2 * 0.8` at `a = 0.5`. */
    fun damageMultiplier(attackSpeed: Double): Float {
        val s = attackStrengthScale(attackSpeed, 0.5f)
        return 0.2f + s * s * 0.8f
    }

    /** Statement 36.5: full-strength threshold (`s(0.5) > 0.9`) for crits, sprint knockback and sweeps. */
    fun isFullStrength(attackSpeed: Double): Boolean = attackStrengthScale(attackSpeed, 0.5f) > 0.9f

    /** Statement 37: full reset (item-type change, entity attack, air/miss attack, stopping active block break). */
    fun resetAll() {
        attackCounter = 0
        swapCounter = 0
    }

    /** Statement 37: attack-only reset (piercing stab attacks preserve swap counter). */
    fun resetAttackOnly() {
        attackCounter = 0
    }

    fun clear() {
        resetAll()
        lastMainHandItem = null
    }
}
