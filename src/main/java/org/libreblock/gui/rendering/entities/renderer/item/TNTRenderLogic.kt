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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import kotlin.math.floor

/** Behavior 85: the primed TNT swell, white flash and block placement, shared with the tnt minecart of behavior 82. */
object TNTRenderLogic {
    const val LIFT = 0.5f
    const val SHADOW = 0.5f

    private val FLASH_OVERLAY = OverlayTexture.pack(1.0f, false)

    /** clamp(1 − fuse/10, 0, 1)⁴ × 0.3 for a fuse remaining including the partial tick. */
    fun swell(fuse: Float): Float {
        val f = (1.0f - fuse / 10.0f).coerceIn(0.0f, 1.0f)
        return f * f * f * f * 0.3f
    }

    /** White flash when the fuse remaining is nonnegative and floor(fuse/5) is even. */
    fun flashes(fuse: Float) = fuse >= 0.0f && floor(fuse / 5.0f).toInt() % 2 == 0

    fun overlay(fuse: Float) = if (flashes(fuse)) FLASH_OVERLAY else OverlayTexture.NO_OVERLAY

    /** Lift 0.5, scale 1 + swell below a fuse remaining of 10, −90 degrees around Y, translate −0.5, −0.5, 0.5, +90 degrees around Y. */
    fun transform(matrix: MMat4f, fuse: Float) {
        matrix.translateAssign(Vec3f(0.0f, LIFT, 0.0f))
        if (fuse < 10.0f) matrix.scaleAssign(Vec3f(1.0f + swell(fuse)))
        matrix.rotateYAssign(rad(-90.0f))
        matrix.translateAssign(Vec3f(-0.5f, -0.5f, 0.5f))
        matrix.rotateYAssign(rad(90.0f))
    }
}
