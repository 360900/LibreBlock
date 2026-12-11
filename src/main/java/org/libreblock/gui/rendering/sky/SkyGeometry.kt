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

package org.libreblock.gui.rendering.sky

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.util.math.LegacyRandom
import org.libreblock.util.math.SineTable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Sky dome, celestial bodies, stars, sunrise fan, occluder, end sky and end flash geometry (rendering/sky, rules 8 to 15). */
object SkyGeometry {
    const val DOME_RADIUS = 512.0f
    const val DOME_HEIGHT = 16.0f
    const val CELESTIAL_HEIGHT = 100.0f
    const val SUN_SIZE = 30.0f
    const val MOON_SIZE = 20.0f
    const val END_FLASH_SIZE = 60.0f
    const val STAR_SEED = 10842L
    const val STAR_ATTEMPTS = 1500

    private fun rad(degrees: Float) = degrees * (PI / 180.0)

    /** Triangle fan: centre, then nine ring points from -180 to +180 degrees (table sine). */
    val DOME: List<Vec3f> = listOf(Vec3f(0.0f, DOME_HEIGHT, 0.0f)) + (0..8).map {
        val angle = rad(-180.0f + 45.0f * it)
        Vec3f(DOME_RADIUS * SineTable.cos(angle), DOME_HEIGHT, DOME_RADIUS * SineTable.sin(angle))
    }

    /** Fog amount of a dome fragment: spherical ramp from 0 to the sky end, cylindrical step above it. */
    fun domeFog(spherical: Float, cylindrical: Float, skyEnd: Float): Float {
        val ramp = if (skyEnd <= 0.0f) 1.0f else (spherical / skyEnd).coerceIn(0.0f, 1.0f)
        return maxOf(ramp, if (cylindrical > skyEnd) 1.0f else 0.0f)
    }

    fun rotateX(p: Vec3f, angle: Double): Vec3f {
        val c = cos(angle).toFloat()
        val s = sin(angle).toFloat()
        return Vec3f(p.x, p.y * c - p.z * s, p.y * s + p.z * c)
    }

    fun rotateY(p: Vec3f, angle: Double): Vec3f {
        val c = cos(angle).toFloat()
        val s = sin(angle).toFloat()
        return Vec3f(p.x * c + p.z * s, p.y, -p.x * s + p.z * c)
    }

    /** The -90 degree vertical rotation: (x, y, z) to (-z, y, x). */
    fun yaw(p: Vec3f) = Vec3f(-p.z, p.y, p.x)

    /** A star vertex turned by the star angle and the vertical rotation (rules 10 and 11). */
    fun star(p: Vec3f, angle: Float) = yaw(rotateX(p, rad(angle)))

    /** A sun or moon corner (x, z in -1 to 1) scaled, raised, turned by its angle and the vertical rotation. */
    fun celestial(x: Float, z: Float, size: Float, angle: Float) = yaw(rotateX(Vec3f(x * size, CELESTIAL_HEIGHT, z * size), rad(angle)))

    /** Sun and moon sprite color at the frame's rain level (rule 10). */
    fun celestialColor(rain: Float) = EnvColor(1.0f, 1.0f, 1.0f, 1.0f - rain)

    /** Corner order and sprite coordinates of the sun, end flash and (reversed) moon quads (rule 11). */
    val CORNERS = arrayOf(Vec2f(-1.0f, -1.0f), Vec2f(1.0f, -1.0f), Vec2f(1.0f, 1.0f), Vec2f(-1.0f, 1.0f))
    val CORNER_UV = arrayOf(Vec2f(0.0f, 0.0f), Vec2f(1.0f, 0.0f), Vec2f(1.0f, 1.0f), Vec2f(0.0f, 1.0f))
    val MOON_UV = CORNER_UV.map { Vec2f(1.0f - it.x, 1.0f - it.y) }.toTypedArray()

    fun starCorners(center: Vec3f, size: Float, roll: Float): List<Vec3f> {
        val length = sqrt(center.x * center.x + center.y * center.y + center.z * center.z)
        val d = Vec3f(-center.x / length, -center.y / length, -center.z / length)
        var x = Vec3f(d.z, 0.0f, -d.x)
        val xl = sqrt(x.x * x.x + x.z * x.z)
        x = Vec3f(x.x / xl, 0.0f, x.z / xl)
        val y = Vec3f(d.y * x.z - d.z * x.y, d.z * x.x - d.x * x.z, d.x * x.y - d.y * x.x)
        val c = cos(roll.toDouble()).toFloat()
        val s = sin(roll.toDouble()).toFloat()
        return listOf(Vec2f(size, -size), Vec2f(size, size), Vec2f(-size, size), Vec2f(-size, -size)).map {
            val a = it.x * c + it.y * s
            val b = -it.x * s + it.y * c
            Vec3f(center.x + a * x.x + b * y.x, center.y + a * x.y + b * y.y, center.z + a * x.z + b * y.z)
        }
    }

    /** Star quads from the source seeded 10842 (rule 12), before the star angle. */
    val STARS: List<List<Vec3f>> by lazy {
        val random = LegacyRandom(STAR_SEED)
        val stars = ArrayList<List<Vec3f>>()
        repeat(STAR_ATTEMPTS) {
            val x = random.nextFloat() * 2.0f - 1.0f
            val y = random.nextFloat() * 2.0f - 1.0f
            val z = random.nextFloat() * 2.0f - 1.0f
            val size = 0.15f + random.nextFloat() * 0.1f
            val square = x * x + y * y + z * z
            if (square <= 0.010000001f || square >= 1.0f) return@repeat
            val scale = 1.0f / sqrt(square) * 100.0f
            val center = Vec3f(x * scale, y * scale, z * scale)
            val roll = (random.nextDouble() * PI.toFloat().toDouble() * 2.0).toFloat()
            stars += starCorners(center, size, roll)
        }
        stars
    }

    /** Sunrise fan before its transforms: centre (0, 100, 0), then 17 ring points (rule 13, table sine). */
    fun sunriseFanLocal(): List<Vec3f> = listOf(Vec3f(0.0f, CELESTIAL_HEIGHT, 0.0f)) + (0..16).map {
        val angle = rad(22.5f * it)
        val c = SineTable.cos(angle)
        Vec3f(120.0f * SineTable.sin(angle), 120.0f * c, -40.0f * c)
    }

    /** Depth scale by the sunrise alpha, rotation about z by 90 or 270 degrees, then 90 degrees about x. */
    fun sunriseFanTransform(alpha: Float, sunAngle: Float): (Vec3f) -> Vec3f {
        val east = SineTable.sin(rad(sunAngle)) < 0.0f
        return { if (east) Vec3f(it.y, -alpha * it.z, -it.x) else Vec3f(-it.y, -alpha * it.z, it.x) }
    }

    fun sunriseFan(alpha: Float, sunAngle: Float) = sunriseFanLocal().map(sunriseFanTransform(alpha, sunAngle))

    /** The matrix of a linear map, from the images of the unit axes. */
    /** [projection] with its reversed depth row (rendering/shaders-core, rule 3) rebuilt for [near] and [far]; a camera transform multiplied into it (tilt, bobbing, distortion) stays applied. */
    fun depthRange(projection: Mat4f, near: Float, far: Float, zeroToOne: Boolean): Mat4f {
        val matrix = MMat4f(projection)
        val scale = if (zeroToOne) near / (far - near) else (far + near) / (far - near)
        for (column in 0..3) matrix[2, column] = -scale * projection[3, column]
        matrix[2, 3] += (if (zeroToOne) 1.0f else 2.0f) * far * near / (far - near)
        return matrix.unsafe
    }

    fun linear(transform: (Vec3f) -> Vec3f): Mat4f {
        val matrix = MMat4f()
        for ((column, axis) in listOf(Vec3f(1.0f, 0.0f, 0.0f), Vec3f(0.0f, 1.0f, 0.0f), Vec3f(0.0f, 0.0f, 1.0f)).withIndex()) {
            val image = transform(axis)
            matrix[0, column] = image.x
            matrix[1, column] = image.y
            matrix[2, column] = image.z
        }
        return matrix.unsafe
    }

    fun celestialModel(angle: Float) = linear { yaw(rotateX(it, rad(angle))) }

    fun sunriseFanModel(alpha: Float, sunAngle: Float) = linear(sunriseFanTransform(alpha, sunAngle))

    fun endFlashModel(xAngle: Float, yAngle: Float) = linear { rotateY(rotateX(it, rad(-90.0f - xAngle)), rad(180.0f - yAngle)) }

    fun smoothstep(edge0: Float, edge1: Float, value: Float): Float {
        val t = ((value - edge0) / (edge1 - edge0)).coerceIn(0.0f, 1.0f)
        return t * t * (3.0f - 2.0f * t)
    }

    /** Start and end elevation angles of the sky occluder (rule 14). */
    fun occluder(eyeBelowMinimum: Boolean, underwater: Boolean) = when {
        eyeBelowMinimum -> Vec2f(15.0f, 10.0f)
        underwater -> Vec2f(40.0f, 20.0f)
        else -> Vec2f(-1.0f, -8.0f)
    }

    private val END_BASE = arrayOf(Vec3f(-100.0f, -100.0f, -100.0f), Vec3f(-100.0f, -100.0f, 100.0f), Vec3f(100.0f, -100.0f, 100.0f), Vec3f(100.0f, -100.0f, -100.0f))
    val END_UV = arrayOf(Vec2f(0.0f, 0.0f), Vec2f(0.0f, 16.0f), Vec2f(16.0f, 16.0f), Vec2f(16.0f, 0.0f))

    private fun rotateZ(p: Vec3f, angle: Double): Vec3f {
        val c = cos(angle).toFloat()
        val s = sin(angle).toFloat()
        return Vec3f(p.x * c - p.y * s, p.x * s + p.y * c, p.z)
    }

    /** The six end sky faces: bottom, north, south, top, east and west, each facing the centre (rule 15). */
    val END_FACES: List<List<Vec3f>> = listOf<(Vec3f) -> Vec3f>(
        { it },
        { rotateX(it, PI / 2) },
        { rotateX(it, -PI / 2) },
        { rotateX(it, PI) },
        { rotateZ(it, PI / 2) },
        { rotateZ(it, -PI / 2) },
    ).map { rotation -> END_BASE.map { rotation(it).round() } }

    private fun Vec3f.round() = Vec3f(Math.round(x).toFloat(), Math.round(y).toFloat(), Math.round(z).toFloat())

    fun endFlash(x: Float, z: Float, xAngle: Float, yAngle: Float) = endFlashModel(xAngle, yAngle) * Vec3f(x * END_FLASH_SIZE, CELESTIAL_HEIGHT, z * END_FLASH_SIZE)
}
