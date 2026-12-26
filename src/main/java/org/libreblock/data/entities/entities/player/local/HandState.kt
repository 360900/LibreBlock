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


package org.libreblock.data.entities.entities.player.local

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.identified.Namespaces.minecraft

/** First-person equip progress and arm sway of spec rendering/camera, rules 41 and 53. */
class HandState {
    val shown = arrayOfNulls<ItemStack>(2)
    val height0 = FloatArray(2)
    val height = FloatArray(2)
    var swapTicks = 0
        private set
    var armPitch0 = 0.0f
        private set
    var armPitch = 0.0f
        private set
    var armYaw0 = 0.0f
        private set
    var armYaw = 0.0f
        private set
    private var mainItem: ItemStack? = null

    /** Rule 41, each player tick while the player controls the camera. */
    fun tickSway(pitch: Float, yaw: Float) {
        armPitch0 = armPitch
        armYaw0 = armYaw
        armPitch += (pitch - armPitch) * 0.5f
        armYaw += (yaw - armYaw) * 0.5f
    }

    /** Degrees the hand lags behind the view [pitch]. */
    internal fun swayPitch(pitch: Float, partial: Float) = (pitch - (armPitch0 + partial * (armPitch - armPitch0))) * SWAY

    /** Degrees the hand lags behind the view [yaw]. */
    internal fun swayYaw(yaw: Float, partial: Float) = (yaw - (armYaw0 + partial * (armYaw - armYaw0))) * SWAY

    fun resetSwap() {
        swapTicks = 0
    }

    fun resetHeight(hand: Hands) {
        height[hand.ordinal] = 0.0f
    }

    /** Rule 53, after the player tick; [animate] tells whether the held stack's model animates on swap. */
    fun tick(main: ItemStack?, off: ItemStack?, busy: Boolean, attackSpeed: Float, animate: (ItemStack?) -> Boolean = { true }) {
        if (main?.item != mainItem?.item) swapTicks = 0
        mainItem = main
        val held = arrayOf(main, off)
        for (index in 0 until 2) {
            height0[index] = height[index]
            if (sameIgnoringDamage(shown[index], held[index]) || !animate(held[index])) shown[index] = held[index]
        }
        if (busy) {
            for (index in 0 until 2) height[index] = (height[index] - STEP).coerceIn(0.0f, 1.0f)
        } else {
            val charge = ((swapTicks + 1) / (20.0f / attackSpeed)).coerceIn(0.0f, 1.0f)
            val targets = floatArrayOf(if (shown[0] != main) 0.0f else charge * charge * charge, if (shown[1] != off) 0.0f else 1.0f)
            for (index in 0 until 2) height[index] += (targets[index] - height[index]).coerceIn(-STEP, STEP)
        }
        for (index in 0 until 2) {
            if (height[index] < SWAP) shown[index] = held[index]
        }
        swapTicks++
    }

    fun height(hand: Hands, partial: Float) = height0[hand.ordinal] + partial * (height[hand.ordinal] - height0[hand.ordinal])

    companion object {
        const val STEP = 0.4f
        const val SWAP = 0.1f
        const val SWAY = 0.1f
        private val DAMAGE = minecraft("damage")

        fun sameIgnoringDamage(a: ItemStack?, b: ItemStack?): Boolean {
            if (a == null || b == null) return a == b
            return a.item == b.item && a.count == b.count && a.display == b.display && a.enchanting == b.enchanting && a.hide == b.hide && a.nbt == b.nbt &&
                a.components.added - DAMAGE == b.components.added - DAMAGE && a.components.removed - DAMAGE == b.components.removed - DAMAGE
        }
    }
}
