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

package org.libreblock.gui.rendering.entities.renderer.item

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.item.items.DurableItem
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.Lcg48
import kotlin.math.sin

/** Behavior 90: the item entity's bob, spin and the item cluster shared with the ominous item spawner of behavior 85. */
object ItemCluster {
    const val SHADOW = 0.15f
    const val SHADOW_STRENGTH = 0.75f
    const val FLAT = 0.0625f
    const val SPREAD = 0.15f
    const val FLAT_SPREAD = 0.075f
    const val FLAT_SPACING = 1.5f

    /** 1 for a count of 1 or less, 2 through 16, 3 through 32, 4 through 48, 5 above. */
    fun amount(count: Int) = when {
        count <= 1 -> 1
        count <= 16 -> 2
        count <= 32 -> 3
        count <= 48 -> 4
        else -> 5
    }

    /** The cluster seed: the item's registry id plus the stack's damage value. */
    fun seed(id: Int, damage: Int) = id.toLong() + damage

    fun damage(stack: ItemStack): Int {
        val durability = stack.durability ?: return 0
        val item = stack.item as? DurableItem ?: return 0
        return item.maxDurability - durability.durability
    }

    /** sine(a / 10 + bob) × 0.1 + 0.1 blocks. */
    fun bob(age: Float, offset: Float) = sin(age / 10.0f + offset) * 0.1f + 0.1f

    /** Minus the model's bounding box minimum Y plus 0.0625 blocks. */
    fun modelLift(minY: Float) = -minY + FLAT

    /** a / 20 + bob radians around Y. */
    fun spin(age: Float, offset: Float) = age / 20.0f + offset

    /** The spacing of a flat cluster, 1.5 times the model's Z size. */
    fun spacing(depth: Float) = FLAT_SPACING * depth

    /** The offset of each drawn copy from the cluster origin, for a model of Z size [depth]. */
    fun offsets(amount: Int, depth: Float, seed: Long): List<Vec3f> {
        val random = Lcg48(seed)
        fun next() = random.nextFloat() * 2.0f - 1.0f
        if (depth > FLAT) {
            return List(amount) { if (it == 0) Vec3f(0.0f) else Vec3f(next() * SPREAD, next() * SPREAD, next() * SPREAD) }
        }
        val spacing = spacing(depth)
        var z = -spacing * (amount - 1) / 2.0f
        return List(amount) {
            val offset = if (it == 0) Vec3f(0.0f, 0.0f, z) else Vec3f(next() * FLAT_SPREAD, next() * FLAT_SPREAD, z)
            z += spacing
            offset
        }
    }
}
