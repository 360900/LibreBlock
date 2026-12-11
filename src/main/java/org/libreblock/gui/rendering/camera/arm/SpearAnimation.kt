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


package org.libreblock.gui.rendering.camera.arm

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kutil.primitive.FloatUtil.rad
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** First-person spear poses of spec rendering/entity-models statement 154, as cited by rendering/camera rules 46, 55 and 62. */
object SpearAnimation {

    fun inverseLerp(value: Float, a: Float, b: Float): Float {
        val t = (value - a) / (b - a)
        if (t.isNaN()) return if (value >= b) 1.0f else 0.0f
        return t.coerceIn(0.0f, 1.0f)
    }

    fun inOutSine(x: Float) = (-(cos(PI * x) - 1.0) / 2.0).toFloat()
    fun outBack(x: Float): Float = 1.0f + 2.70158f * (x - 1.0f).pow(3) + 1.70158f * (x - 1.0f).pow(2)
    fun inOutExpo(x: Float): Float = when {
        x <= 0.0f -> 0.0f
        x >= 1.0f -> 1.0f
        x < 0.5f -> 2.0f.pow(20.0f * x - 10.0f) / 2.0f
        else -> (2.0f - 2.0f.pow(-20.0f * x + 10.0f)) / 2.0f
    }

    fun outCubic(x: Float) = 1.0f - (1.0f - x).pow(3)
    fun outQuart(x: Float) = 1.0f - (1.0f - x).pow(4)

    /** Spear hit feedback of entity/combat-visuals 30 (event 2), [t] ticks after the last kinetic hit. */
    fun hitFeedback(t: Float) = 0.4f * (outQuart(((t - 1.0f) / 2.0f).coerceIn(0.0f, 1.0f)) - inOutSine(((t - 3.0f) / 7.0f).coerceIn(0.0f, 1.0f)))
    fun inOutElastic(x: Float): Float {
        if (x <= 0.0f) return 0.0f
        if (x >= 1.0f) return 1.0f
        val wave = sin((20.0 * x - 11.125) * PI * 4.0 / 9.0).toFloat()
        return if (x < 0.5f) -2.0f.pow(20.0f * x - 10.0f) * wave / 2.0f else 2.0f.pow(-20.0f * x + 10.0f) * wave / 2.0f + 1.0f
    }

    fun outCirc(x: Float) = sqrt(1.0f - (x - 1.0f).pow(2))
    fun inCirc(x: Float) = 1.0f - sqrt(1.0f - x * x)
    fun inOutBack(x: Float): Float {
        val c = 2.5949094f
        if (x < 0.5f) return 4.0f * x * x * (7.189819f * x - c) / 2.0f
        val d = 2.0f * x - 2.0f
        return (d * d * (3.5949094f * d + c) + 2.0f) / 2.0f
    }

    /** First-person spear attack with swing animation [a], translation [d] and the rotate flag. */
    fun firstPersonAttack(matrix: MMat4f, s: Float, a: Float, d: Float, rotate: Boolean) {
        val starting = inOutSine(inverseLerp(a, 0.0f, 0.05f))
        val middle = outBack(inverseLerp(a, 0.05f, 0.2f))
        val ending = inOutExpo(inverseLerp(a, 0.4f, 1.0f))
        matrix.translateAssign(s * 0.1f * (starting - middle), -0.075f * (starting - ending) + d, 0.65f * (starting - middle))
        if (rotate) matrix.rotateXAssign((-70.0f * (starting - ending)).rad)
        matrix.translateAssign(0.0f, -d, -0.25f * (ending - middle))
    }

    /** Use parameters of a kinetic weapon held for [t] ticks; durations are the condition maximum durations (0 when absent). */
    class Use(t: Float, delay: Int, dismount: Int, knockback: Int, damage: Int) {
        val raise = inverseLerp(t, 0.0f, delay.toFloat())
        val start = inverseLerp(raise, 0.0f, 0.5f)
        val middle = inverseLerp(raise, 0.5f, 0.8f)
        val end = inverseLerp(raise, 0.8f, 1.0f)
        val sway = (dismount + delay).let { inverseLerp(t, it - 20.0f, it.toFloat()) }
        val lower = (knockback + delay).let { outCubic(inOutElastic(inverseLerp(t - 20.0f, it - 40.0f, it.toFloat()))) }
        val back = (damage + delay).let { inverseLerp(t, it - 5.0f, it.toFloat()) }
        val intensity = 2.0f * outCirc(sway) - 2.0f * inCirc(back)
        val slow = sin(t * 19.0 * PI / 180.0).toFloat() * intensity
        val fast = sin(t * 30.0 * PI / 180.0).toFloat() * intensity
    }

    /** First-person spear use; [hit] is the kinetic hit amount. */
    fun firstPersonUse(matrix: MMat4f, s: Float, use: Use, hit: Float) {
        matrix.translateAssign(
            s * (use.raise * 0.15f - use.end * 0.05f - use.sway * 0.1f + use.slow * 0.005f),
            use.raise * -0.075f + use.middle * 0.075f + use.fast * 0.01f,
            use.start * 0.05f - use.end * 0.05f + use.slow * 0.005f,
        )
        matrix.translateAssign(0.0f, 0.1f, 0.0f)
        matrix.rotateXAssign((-65.0f * inOutBack(use.raise) - 35.0f * use.lower + 100.0f * use.back - 0.5f * use.fast).rad)
        matrix.translateAssign(0.0f, -0.1f, 0.0f)
        matrix.translateAssign(s * 0.15f, 0.0f, 0.0f)
        matrix.rotateYAssign((-s * (-90.0f * inverseLerp(use.raise, 0.5f, 0.55f) + 90.0f * use.sway + 2.0f * use.slow)).rad)
        matrix.translateAssign(s * -0.15f, 0.0f, 0.0f)
        matrix.translateAssign(0.0f, -hit, 0.0f)
    }
}
