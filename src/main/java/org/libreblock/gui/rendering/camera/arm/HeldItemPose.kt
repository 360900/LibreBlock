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

package org.libreblock.gui.rendering.camera.arm

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.models.raw.display.ModelDisplay
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

/** The pose of a first-person held item in hand space: rendering/camera rules 54 and 55, then the display transform of rendering/items rule 26. */
object HeldItemPose {

    private fun rad(degrees: Float) = degrees * PI.toFloat() / 180.0f
    private fun sin(value: Float) = sin(value.toDouble()).toFloat()

    /** [side] is 1 for the right arm and -1 for the left, [swing] the whack swing value a and [equip] the lowered height v. */
    fun matrix(side: Float, swing: Float, equip: Float, display: ModelDisplay?): Mat4f = MMat4f().apply {
        val pi = PI.toFloat()
        val root = sin(sqrt(swing) * pi)
        translateAssign(Vec3f(0.56f * side, -0.52f - 0.6f * equip, -0.72f))
        translateAssign(Vec3f(side * -0.4f * root, 0.2f * sin(sqrt(swing) * 2.0f * pi), -0.2f * sin(swing * pi)))
        rotateYAssign(rad(side * (45.0f - 20.0f * sin(swing * swing * pi))))
        rotateZAssign(rad(side * root * -20.0f))
        rotateXAssign(rad(root * -80.0f))
        rotateYAssign(rad(-45.0f * side))
        if (display != null) {
            val left = side < 0.0f
            translateAssign(if (left) Vec3f(-display.translation.x, display.translation.y, display.translation.z) else display.translation)
            rotateRadAssign(if (left) Vec3f(display.rotation.x, -display.rotation.y, -display.rotation.z) else display.rotation)
            scaleAssign(display.scale)
        }
        translateAssign(Vec3f(-0.5f))
    }.unsafe
}
