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

import de.bixilon.kutil.math.simple.FloatMath.clamp
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.protocol.network.session.play.tick.TickUtil
import kotlin.math.sqrt
import kotlin.time.Duration
import kotlin.time.TimeSource

abstract class LivingEntityRenderer<E : LivingEntity>(renderer: EntitiesRenderer, entity: E) : EntityRenderer<E>(renderer, entity) {
    open val whiteOverlayProgress: Float get() = 0.0f
    val packedOverlay: Int get() = OverlayTexture.pack(whiteOverlayProgress, entity.redOverlay)

    fun applyOverlay(base: RGBColor): RGBColor = OverlayTexture.mix(base, OverlayTexture.sample(packedOverlay))

    override fun updateMatrix(delta: Duration) {
        super.updateMatrix(delta)
        if (entity.deathTime > 0 && entity.deathFlipAngle != 0.0f) {
            val partial = ((TimeSource.Monotonic.markNow() - entity.lastTickTime) / TickUtil.TIME_PER_TICK).toFloat().clamp(0.0f, 1.0f)
            val f = minOf(1.0f, sqrt((entity.deathTime + partial - 1.0f) / 20.0f * 1.6f))
            if (f > 0.0f) {
                val yaw = entity.renderInfo.rotation.yaw.rad
                matrix.rotateYAssign(-yaw)
                matrix.rotateZAssign((f * entity.deathFlipAngle).rad)
                matrix.rotateYAssign(yaw)
            }
        }
        when (entity.pose) {
            Poses.SLEEPING -> matrix.apply { rotateXAssign(90.0f.rad) } // TODO
            else -> Unit
        }
    }
}
