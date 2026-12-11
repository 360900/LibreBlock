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

package org.libreblock.data.entities.entities.animation

import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.physics.VanillaMath.PI
import kotlin.math.pow
import kotlin.math.sqrt

/** Elytra wing angles (entity/mob-client-ticks, Notation). */
class ElytraAnimation {
    var x = 0.0f
        private set
    var y = 0.0f
        private set
    var z = 0.0f
        private set
    private var oldX = 0.0f
    private var oldY = 0.0f
    private var oldZ = 0.0f

    fun tick(entity: LivingEntity) {
        oldX = x
        oldY = y
        oldZ = z
        val targetX: Float
        var targetY = 0.0f
        val targetZ: Float
        if (entity.isFlyingWithElytra) {
            var ratio = 1.0f
            val velocity = entity.physics.velocity
            if (velocity.y < 0.0) ratio = 1.0f - (-(velocity.y / sqrt(velocity.x * velocity.x + velocity.y * velocity.y + velocity.z * velocity.z))).pow(1.5).toFloat()
            targetX = EntityAngles.lerp(ratio, PI / 12.0f, PI / 9.0f)
            targetZ = EntityAngles.lerp(ratio, -PI / 12.0f, -PI / 2.0f)
        } else if (entity.pose == Poses.SNEAKING) {
            targetX = PI * 2.0f / 9.0f
            targetY = 0.08726646f
            targetZ = -PI / 4.0f
        } else {
            targetX = PI / 12.0f
            targetZ = -PI / 12.0f
        }
        x += (targetX - x) * 0.3f
        y += (targetY - y) * 0.3f
        z += (targetZ - z) * 0.3f
    }

    fun x(partial: Float) = EntityAngles.lerp(partial, oldX, x)
    fun y(partial: Float) = EntityAngles.lerp(partial, oldY, y)
    fun z(partial: Float) = EntityAngles.lerp(partial, oldZ, z)
}
