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
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/** The fog position of the first-person hand pass, see spec `other/gaps-5` Part 3; the ramps mirror the fog shader include. */
object HandFog {

    /** The view rotation: [view] without its translation (statement 25). */
    fun rotation(view: Mat4f): Mat4f = MMat4f(view).apply {
        this[0, 3] = 0.0f
        this[1, 3] = 0.0f
        this[2, 3] = 0.0f
    }.unsafe

    /** The start of every hand pose: the inverse of the view [rotation], then the damage tilt and view bobbing [shaking] (statement 25). */
    fun pose(rotation: Mat4f, shaking: Mat4f): Mat4f = rotation.transpose() * shaking

    /** The fog position p of the view space vertex [v] (statement 26). */
    fun position(rotation: Mat4f, v: Vec3f): Vec3f = rotation.transpose() * v

    fun spherical(p: Vec3f) = sqrt(p.x * p.x + p.y * p.y + p.z * p.z)

    fun cylindrical(p: Vec3f) = max(sqrt(p.x * p.x + p.z * p.z), abs(p.y))

    fun ramp(distance: Float, start: Float, end: Float) = when {
        distance <= start -> 0.0f
        distance >= end -> 1.0f
        else -> (distance - start) / (end - start)
    }

    /** Hand fog amount (statement 27). */
    fun amount(p: Vec3f, start: Float, end: Float, renderStart: Float, renderEnd: Float) = max(ramp(spherical(p), start, end), ramp(cylindrical(p), renderStart, renderEnd))
}
