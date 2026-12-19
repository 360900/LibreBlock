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

package org.libreblock.gui.rendering.camera.fog

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.util.math.SineTable
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.tan

enum class FogType { ATMOSPHERIC, WATER, LAVA, POWDER_SNOW }

/** Everything the fog of one frame depends on (rendering/sky, rules 28 to 46). */
data class FogInput(
    val type: FogType = FogType.ATMOSPHERIC,
    val renderChunks: Int = 12,
    val spectator: Boolean = false,
    val fireResistance: Boolean = false,
    val localPlayer: Boolean = true,
    /** Remaining blindness ticks, -1 when infinite, null without blindness. */
    val blindness: Int? = null,
    /** Darkness effect blend factor, null without darkness. */
    val darkness: Float? = null,
    /** Brightening factor outside water: the night vision scale, 0 without night vision or with darkness. */
    val nightVision: Float = 0.0f,
    val waterVision: Float = 0.0f,
    val fogColor: EnvColor = EnvColor.BLACK,
    val fogStart: Float = 0.0f,
    val fogEnd: Float = 1024.0f,
    val skyFogEnd: Float = 512.0f,
    val cloudFogEnd: Float = 2048.0f,
    val cloudRangeChunks: Int = 128,
    val waterFogColor: EnvColor = EnvColor.rgb(0x050533),
    val waterStart: Float = -8.0f,
    val waterEnd: Float = 96.0f,
    val skyColor: EnvColor = EnvColor.BLACK,
    val sunrise: EnvColor = EnvColor.TRANSPARENT,
    val sunAngle: Float = 0.0f,
    val forward: Vec3d = Vec3d(0.0, 0.0, -1.0),
    val rain: Float = 0.0f,
    val thunder: Float = 0.0f,
    val rainFog: Float = 0.0f,
    val cameraY: Double = 64.0,
    val minY: Int = -64,
    val superflat: Boolean = false,
    val bossFog: Boolean = false,
    val bossDarkening: Float = 0.0f,
)

data class FogResult(
    val color: EnvColor,
    val start: Float,
    val end: Float,
    val skyEnd: Float,
    val cloudEnd: Float,
    val renderStart: Float,
    val renderEnd: Float,
    val skipSky: Boolean,
)

object FogCalculator {
    val LAVA = EnvColor.rgb(0x991900)
    val POWDER_SNOW = EnvColor.rgb(0x9fbbcc)
    const val NEAR_PLANE = 0.05

    fun calculate(input: FogInput): FogResult {
        val render = input.renderChunks * 16.0f
        val color = color(input)
        val span = (render / 10.0f).coerceIn(4.0f, 64.0f)
        var start: Float
        var end: Float
        var sky: Float
        var cloud: Float
        when {
            input.type == FogType.LAVA -> {
                if (input.spectator) {
                    start = -8.0f; end = render * 0.5f
                } else if (input.fireResistance) {
                    start = 0.0f; end = 5.0f
                } else {
                    start = 0.25f; end = 1.0f
                }
                sky = end; cloud = end
            }

            input.type == FogType.POWDER_SNOW -> {
                if (input.spectator) {
                    start = -8.0f; end = render * 0.5f
                } else {
                    start = 0.0f; end = 2.0f
                }
                sky = end; cloud = end
            }

            input.blindness != null -> {
                val distance = blindnessDistance(input.blindness, render)
                start = 0.25f * distance; end = distance; sky = 0.8f * distance; cloud = sky
            }

            input.darkness != null -> {
                val distance = render + input.darkness * (15.0f - render)
                start = 0.75f * distance; end = distance; sky = distance; cloud = distance
            }

            input.type == FogType.WATER -> {
                start = input.waterStart
                end = if (input.localPlayer) input.waterEnd * maxOf(0.25f, input.waterVision) else input.waterEnd
                sky = end; cloud = end
            }

            else -> {
                start = input.fogStart - 160.0f * input.rainFog
                end = maxOf(input.fogEnd - 256.0f * input.rainFog, minOf(96.0f, input.fogEnd))
                sky = minOf(input.skyFogEnd, render)
                cloud = minOf(input.cloudRangeChunks * 16.0f, input.cloudFogEnd)
                if (input.bossFog) {
                    start = minOf(start, 10.0f)
                    end = minOf(end, 96.0f)
                    sky = end; cloud = end
                }
            }
        }
        val skip = input.bossFog || input.type == FogType.LAVA || input.type == FogType.POWDER_SNOW || input.blindness != null || input.darkness != null
        return FogResult(color, start, end, sky, cloud, render - span, render, skip)
    }

    fun blindnessDistance(remaining: Int, render: Float): Float {
        if (remaining == -1) return 5.0f
        val t = (remaining / 20.0f).coerceIn(0.0f, 1.0f)
        return render + t * (5.0f - render)
    }

    fun voidDarkness(cameraY: Double, minY: Int, superflat: Boolean): Float {
        val range = if (superflat) 1.0 else 32.0
        return ((range + minY - cameraY) / range).coerceIn(0.0, 1.0).toFloat()
    }

    /** Atmospheric fog color: directional sunrise term, weather darkened sky and the sky blend (rules 31 to 34). */
    fun atmospheric(input: FogInput): EnvColor {
        var fog = input.fogColor.copy(a = 1.0f)
        if (input.renderChunks >= 4) {
            val side = if (SineTable.sin(input.sunAngle * (PI / 180.0)) > 0.0f) -1.0 else 1.0
            val factor = (input.forward.x * side).toFloat()
            if (factor > 0.0f && input.sunrise.a > 0.0f) fog = fog.lerpRgb(factor * input.sunrise.a, input.sunrise)
        }
        val sky = input.skyColor.scale(1.0f - 0.5f * input.rain, 1.0f - 0.5f * input.rain, 1.0f - 0.4f * input.rain).let { val t = 1.0f - 0.5f * input.thunder; it.scale(t, t, t) }
        val e = minOf(input.skyFogEnd / 16.0f, input.renderChunks.toFloat())
        val t = 0.25f + 0.75f * (e / 32.0f).coerceIn(0.0f, 1.0f)
        val f = 1.0f - t.pow(0.25f)
        return fog.lerpRgb(f, sky)
    }

    fun color(input: FogInput): EnvColor {
        var color = when (input.type) {
            FogType.LAVA -> LAVA
            FogType.POWDER_SNOW -> POWDER_SNOW
            FogType.WATER -> input.waterFogColor.copy(a = 1.0f)
            FogType.ATMOSPHERIC -> atmospheric(input)
        }
        var darkness = voidDarkness(input.cameraY, input.minY, input.superflat)
        if (input.blindness != null) {
            darkness = if (input.blindness != -1 && input.blindness <= 19) maxOf(darkness, input.blindness / 20.0f) else 1.0f
        } else if (input.darkness != null) {
            darkness = maxOf(darkness, input.darkness)
        }
        if (darkness > 0.0f && input.type != FogType.LAVA && input.type != FogType.POWDER_SNOW) {
            val scale = (1.0f - darkness) * (1.0f - darkness)
            color = color.scale(scale, scale, scale)
        }
        if (input.bossDarkening > 0.0f) color = color.lerpRgb(input.bossDarkening, color.scale(0.7f, 0.6f, 0.6f))
        val brighten = when (input.type) {
            FogType.WATER -> if (input.localPlayer) input.waterVision else 1.0f
            else -> input.nightVision
        }
        if (brighten > 0.0f && color.r != 0.0f && color.g != 0.0f && color.b != 0.0f) {
            val target = 1.0f / maxOf(color.r, color.g, color.b)
            color = color.lerpRgb(brighten, color.scale(target, target, target))
        }
        return color
    }

    /** Water vision amount from the time the eye spent in water (rule 37). */
    fun waterVision(time: Int): Float {
        if (time >= 600) return 1.0f
        val a = (time / 100.0f).coerceIn(0.0f, 1.0f)
        val b = if (time < 100) 0.0f else ((time - 100) / 500.0f).coerceIn(0.0f, 1.0f)
        return a * 0.6f + b * 0.39999998f
    }

    fun waterVision(time: Int, eyeInWater: Boolean) = if (eyeInWater) waterVision(time) else 0.0f

    fun tickWaterVision(time: Int, eyeInWater: Boolean, spectator: Boolean) = (if (eyeInWater) time + if (spectator) 10 else 1 else time - 10).coerceIn(0, 600)

    /** Night vision scale (rule 38); [remaining] is -1 when infinite. */
    fun nightVision(remaining: Int, partial: Float): Float {
        if (remaining == -1 || remaining > 200) return 1.0f
        return 0.7f + 0.3f * SineTable.sin((remaining - partial) * PI * 0.2)
    }

    /** Rain fog multiplier step toward its target (rule 41). */
    fun rainFog(current: Float, rain: Float, skyLight: Int, precipitation: Boolean, ticks: Float): Float {
        val s = ((skyLight - 8) / 7.0f).coerceIn(0.0f, 1.0f)
        val target = rain * s * if (precipitation) 1.0f else 0.5f
        return current + (target - current) * ticks * 0.2f
    }

    /** A non-empty fluid in a block: its fog type, surface height for camera detection and whether it tests the camera position. */
    class Fluid(val type: FogType, val surface: Double, val usesCamera: Boolean)

    /** Fog type from the camera block and the five near-plane points (rule 28). */
    fun type(camera: Vec3d, forward: Vec3d, up: Vec3d, left: Vec3d, halfHeight: Double, halfWidth: Double, fluid: (Int, Int, Int) -> Fluid?, powderSnow: (Int, Int, Int) -> Boolean): FogType {
        val x = floor(camera.x).toInt()
        val y = floor(camera.y).toInt()
        val z = floor(camera.z).toInt()
        fluid(x, y, z)?.let { if (it.usesCamera && camera.y < y + it.surface) return it.type }
        val f = forward * NEAR_PLANE
        val u = up * halfHeight
        val l = left * halfWidth
        for (offset in arrayOf(f, f + u + l, f + u - l, f - u + l, f - u - l)) {
            val point = camera + offset
            val bx = floor(point.x).toInt()
            val by = floor(point.y).toInt()
            val bz = floor(point.z).toInt()
            val inside = fluid(bx, by, bz)
            if (inside != null && !inside.usesCamera) {
                if (point.y <= by + inside.surface) return inside.type
                continue
            }
            if (powderSnow(bx, by, bz)) return FogType.POWDER_SNOW
        }
        return FogType.ATMOSPHERIC
    }

    /** Background pixel behind a terrain fragment, with the premultiplied cloud target laid over it when improved transparency is on (rule 39a). */
    fun background(sky: EnvColor, cloud: EnvColor, cloudDepth: Float, fragmentDepth: Float, improvedTransparency: Boolean): EnvColor {
        if (!improvedTransparency || cloudDepth < fragmentDepth) return sky
        val divisor = if (cloud.a == 0.0f) 1.0f else cloud.a
        val unpremultiplied = EnvColor(cloud.r / divisor, cloud.g / divisor, cloud.b / divisor)
        return sky.lerpRgb(cloud.a, unpremultiplied)
    }

    /** A terrain fragment fogged as fog.glsl does it: with improved fog the target blends toward the sky pixel (rule 39a). */
    fun fragment(color: EnvColor, environmental: Float, render: Float, fog: EnvColor, sky: EnvColor, improved: Boolean): EnvColor {
        val t = ((environmental - 0.9f) / 0.1f).coerceIn(0.0f, 1.0f)
        val background = maxOf(t * t * (3.0f - 2.0f * t), render)
        val target = if (improved) fog.lerpRgb(background, sky) else fog
        return color.lerpRgb(maxOf(environmental, render), target)
    }

    /** Half-height and half-width of the near plane used by the fog type test (rule 28). */
    fun nearPlane(fov: Float, width: Int, height: Int): Pair<Double, Double> {
        val half = tan(fov * PI / 360.0) * NEAR_PLANE
        return half to half * (width.toDouble() / height.toDouble())
    }
}
