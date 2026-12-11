/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.post

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.d.Vec3d
import java.nio.ByteBuffer
import kotlin.math.floor

object PostGlobals {
    const val DAY = 24000L

    fun gameTime(time: Long, partial: Float) = ((time % DAY) + partial) / DAY.toFloat()

    fun values(camera: Vec3d, glint: Float, gameTime: Float, screen: Vec2i, blur: Int, rgss: Boolean): List<UniformValue> {
        val x = floor(camera.x)
        val y = floor(camera.y)
        val z = floor(camera.z)
        return listOf(
            UniformValue.ivec3(x.toInt(), y.toInt(), z.toInt()),
            UniformValue.float(glint),
            UniformValue.vec3((x - camera.x).toFloat(), (y - camera.y).toFloat(), (z - camera.z).toFloat()),
            UniformValue.float(gameTime),
            UniformValue.vec2(screen.x.toFloat(), screen.y.toFloat()),
            UniformValue.int(blur),
            UniformValue.int(if (rgss) 1 else 0),
        )
    }

    fun pack(camera: Vec3d, glint: Float, gameTime: Float, screen: Vec2i, blur: Int, rgss: Boolean): ByteBuffer = UniformValue.pack(values(camera, glint, gameTime, screen, blur, rgss))
}
