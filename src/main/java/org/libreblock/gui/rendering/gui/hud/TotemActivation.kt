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

package org.libreblock.gui.rendering.gui.hud

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.util.math.SineTable
import java.util.Random
import kotlin.math.abs

class TotemActivation {
    var item: ItemStack? = null
        private set
    var remainingTicks = 0
        private set
    var offX = 0.0f
        private set
    var offY = 0.0f
        private set

    val active: Boolean get() = item != null && remainingTicks > 0

    data class Transform(
        val translation: Vec3f,
        val scale: Float,
        val rotateYDeg: Float,
        val rotateXDeg: Float,
        val rotateZDeg: Float,
        val light: Int = FULL_BRIGHT,
        val overlay: Int = OverlayTexture.NO_OVERLAY,
    )

    fun activate(stack: ItemStack, entityRandom: Random) {
        item = stack.copy(count = stack.count)
        remainingTicks = DURATION
        offX = entityRandom.nextFloat() * 2.0f - 1.0f
        offY = entityRandom.nextFloat() * 2.0f - 1.0f
    }

    fun activate(stack: ItemStack, offX: Float, offY: Float, remainingTicks: Int = DURATION) {
        item = stack.copy(count = stack.count)
        this.remainingTicks = remainingTicks
        this.offX = offX
        this.offY = offY
    }

    fun tick(paused: Boolean, levelRunsNormally: Boolean) {
        if (paused || !levelRunsNormally) return
        if (remainingTicks <= 0) return
        remainingTicks--
        if (remainingTicks <= 0) {
            item = null
        }
    }

    fun reset() {
        item = null
        remainingTicks = 0
        offX = 0.0f
        offY = 0.0f
    }

    fun copyFrom(other: TotemActivation) {
        item = other.item?.let { it.copy(count = it.count) }
        remainingTicks = other.remainingTicks; offX = other.offX; offY = other.offY
    }

    fun transform(worldPartialTicks: Float, windowWidth: Float, windowHeight: Float): Transform? {
        if (!active) return null
        return computeTransform(remainingTicks, worldPartialTicks, offX, offY, windowWidth, windowHeight)
    }

    companion object {
        const val DURATION = 40
        const val FULL_BRIGHT = 15728880
        private const val PI_F = 3.1415927f

        fun worldPartialTick(frozen: Boolean, stepTicks: Int, paused: Boolean, pausedPartial: Float, livePartial: Float): Float = when {
            frozen && stepTicks <= 0 -> 1.0f
            paused -> pausedPartial
            else -> livePartial
        }

        fun smooth(s: Float): Float {
            val s2 = s * s
            val s3 = s2 * s
            return 10.25f * s3 * s2 - 24.95f * s2 * s2 + 25.5f * s3 - 13.8f * s2 + 4.0f * s
        }

        /** Statement 72 of spec ui/hud: translate, scale, then rotate about y, x and z. */
        fun matrix(transform: Transform): Mat4f = MMat4f().apply {
            translateAssign(transform.translation)
            scaleAssign(transform.scale, transform.scale, transform.scale)
            rotateYAssign(transform.rotateYDeg.rad)
            rotateXAssign(transform.rotateXDeg.rad)
            rotateZAssign(transform.rotateZDeg.rad)
        }.unsafe

        fun computeTransform(
            remainingTicks: Int,
            worldPartialTicks: Float,
            offX: Float,
            offY: Float,
            windowWidth: Float,
            windowHeight: Float,
        ): Transform {
            val s = (DURATION - remainingTicks + worldPartialTicks) / DURATION.toFloat()
            val w = smooth(s) * PI_F
            val aspect = if (windowHeight != 0.0f) windowWidth / windowHeight else 1.0f
            val ax = offX * 0.3f * aspect
            val ay = offY * 0.3f
            val sinW = SineTable.sin(w.toDouble())
            val absSin2W = abs(SineTable.sin((2.0f * w).toDouble()))
            val cos8S = SineTable.cos((8.0f * s).toDouble())
            return Transform(
                translation = Vec3f(ax * absSin2W, ay * absSin2W, -10.0f + 9.0f * sinW),
                scale = 0.8f,
                rotateYDeg = 900.0f * abs(sinW),
                rotateXDeg = 6.0f * cos8S,
                rotateZDeg = 6.0f * cos8S,
                light = FULL_BRIGHT,
                overlay = OverlayTexture.NO_OVERLAY,
            )
        }
    }
}
