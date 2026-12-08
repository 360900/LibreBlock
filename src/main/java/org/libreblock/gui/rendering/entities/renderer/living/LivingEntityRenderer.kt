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

package org.libreblock.gui.rendering.entities.renderer.living

import de.bixilon.kutil.math.interpolation.Interpolator
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.event.events.damage.DamageEvent
import org.libreblock.data.entities.event.events.damage.DamageListener
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.ColorInterpolation
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

abstract class LivingEntityRenderer<E : LivingEntity>(renderer: EntitiesRenderer, entity: E) : EntityRenderer<E>(renderer, entity), DamageListener {
    val damage = Interpolator(ChatColors.WHITE.rgb(), ColorInterpolation::interpolateRGB) // TODO delta^2 or no interpolation at all?


    override fun updateMatrix(delta: Duration) {
        super.updateMatrix(delta)
        when (entity.pose) {
            Poses.SLEEPING -> matrix.apply { rotateXAssign(90.0f.rad) } // TODO
            else -> Unit
        }
    }

    override fun update(time: ValueTimeMark, delta: Duration) {
        if (damage.delta >= 1.0f) {
            damage.push(ChatColors.WHITE.rgb())
        }
        damage.add((delta / 1.seconds).toFloat(), 0.1f) // TODO: 1 second?
        super.update(time, delta)
    }

    override fun onDamage(type: DamageEvent) {
        damage.push(ChatColors.RED.rgb())
    }
}
