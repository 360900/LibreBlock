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

package org.libreblock.gui.rendering.map

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.animation.BinaryAnimator
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.Arms.Companion.opposite
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.world.map.WorldMaps
import org.libreblock.util.math.SineTable
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sqrt

object FirstPersonMapLayout {
    private const val PI_F = PI.toFloat()

    enum class SwingType {
        NONE,
        WHACK,
        STAB,
    }

    enum class HandMode {
        TWO_HANDED_MAP,
        ONE_HANDED_MAP,
        PLAIN_ARM,
        NORMAL_ITEM,
        NONE,
    }

    data class LayoutSelection(
        val main: HandMode,
        val off: HandMode,
    )

    data class Tilt(val t: Float, val m: Float)

    fun hasMapId(stack: ItemStack?): Boolean = stack?.components?.mapId != null

    fun sideSign(arm: Arms): Float = if (arm == Arms.RIGHT) 1.0f else -1.0f

    fun armForHand(hand: Hands, mainArm: Arms): Arms = if (hand == Hands.MAIN) mainArm else mainArm.opposite

    fun selectLayout(mainStack: ItemStack?, offStack: ItemStack?): LayoutSelection {
        if (hasMapId(mainStack) && offStack == null) {
            return LayoutSelection(HandMode.TWO_HANDED_MAP, HandMode.NONE)
        }
        val main = when {
            hasMapId(mainStack) -> HandMode.ONE_HANDED_MAP
            mainStack == null -> HandMode.PLAIN_ARM
            else -> HandMode.NORMAL_ITEM
        }
        val off = when {
            hasMapId(offStack) -> HandMode.ONE_HANDED_MAP
            offStack == null -> HandMode.NONE
            else -> HandMode.NORMAL_ITEM
        }
        return LayoutSelection(main, off)
    }

    fun handSwingProgress(hand: Hands, swingHand: Hands?, swingProgress: Float): Float {
        return if (swingHand == hand || (swingHand == null && hand == Hands.MAIN)) swingProgress else 0.0f
    }

    fun interpolatedPitch(previous: Float, current: Float, partial: Float) = when {
        partial <= 0.0f -> previous
        partial >= 1.0f -> current
        else -> previous + partial * (current - previous)
    }

    fun twoHandedTilt(pitch: Float): Tilt {
        val t = (1.0f - pitch / 45.0f + 0.1f).coerceIn(0.0f, 1.0f)
        val m = -SineTable.cos((t * PI).toDouble()) * 0.5f + 0.5f
        return Tilt(t, m)
    }

    fun extractHandMaps(maps: WorldMaps, mainStack: ItemStack?, offStack: ItemStack?) {
        extractHandMap(maps, mainStack)
        extractHandMap(maps, offStack)
    }

    private fun extractHandMap(maps: WorldMaps, stack: ItemStack?) {
        val id = stack?.components?.mapId ?: return
        val record = maps[id] ?: return
        maps.textures.extract(id, record)
    }

    fun applyFinalMapTransform(matrix: MMat4f) {
        matrix.rotateYAssign(180.0f.rad)
        matrix.rotateZAssign(180.0f.rad)
        matrix.scaleAssign(0.38f)
        matrix.translateAssign(-0.5f, -0.5f, 0.0f)
        matrix.scaleAssign(1.0f / 128.0f)
    }

    fun applyBaseArmPlacement(matrix: MMat4f, side: Float, a: Float, q: Float, h: Float) {
        val x = side * (-0.3f * SineTable.sin((q * PI_F).toDouble()) + 0.64000005f)
        val y = 0.4f * SineTable.sin((q * 2.0f * PI_F).toDouble()) - 0.6f - 0.6f * h
        val z = -0.4f * SineTable.sin((a * PI_F).toDouble()) - 0.71999997f
        matrix.translateAssign(x, y, z)
        matrix.rotateYAssign((45.0f * side).rad)
    }

    fun applySpearAttack(matrix: MMat4f, animation: Float, side: Float, translation: Float, rotate: Boolean) {
        val starting = BinaryAnimator.inOutSine(invLerp(animation, 0.0f, 0.05f))
        val middle = outBack(invLerp(animation, 0.05f, 0.2f))
        val ending = inOutExpo(invLerp(animation, 0.4f, 1.0f))

        matrix.translateAssign(
            side * 0.1f * (starting - middle),
            -0.075f * (starting - ending) + translation,
            0.65f * (starting - middle),
        )
        if (rotate) {
            matrix.rotateXAssign((-70.0f * (starting - ending)).rad)
        }
        matrix.translateAssign(0.0f, -translation, -0.25f * (ending - middle))
    }

    fun oneHandedArmMatrix(
        basePose: Mat4f,
        side: Float,
        h: Float,
        w: Float,
        swingOnHand: Boolean,
        swingType: SwingType,
    ): Mat4f {
        val m = MMat4f().apply { set(basePose) }
        m.translateAssign(0.125f * side, -0.125f, 0.0f)
        m.rotateZAssign((10.0f * side).rad)
        when {
            !swingOnHand || swingType == SwingType.NONE -> {
                applyBaseArmPlacement(m, side, 0.0f, 0.0f, h)
            }
            swingType == SwingType.WHACK -> {
                val q = sqrt(w)
                applyBaseArmPlacement(m, side, w, q, h)
                m.rotateYAssign((side * SineTable.sin((q * PI_F).toDouble()) * 70.0f).rad)
                m.rotateZAssign((side * SineTable.sin((w * w * PI_F).toDouble()) * -20.0f).rad)
            }
            swingType == SwingType.STAB -> {
                applyBaseArmPlacement(m, side, 0.0f, 0.0f, h)
                applySpearAttack(m, w, side, 0.0f, rotate = true)
            }
        }
        m.translateAssign(-side, 3.6f, 3.5f)
        m.rotateZAssign((120.0f * side).rad)
        m.rotateXAssign(200.0f.rad)
        m.rotateYAssign((-135.0f * side).rad)
        m.translateAssign(5.6f * side, 0.0f, 0.0f)
        return m.unsafe
    }

    fun oneHandedMapMatrix(
        basePose: Mat4f,
        side: Float,
        h: Float,
        w: Float,
        swingOnHand: Boolean,
        swingType: SwingType,
    ): Mat4f {
        val m = MMat4f().apply { set(basePose) }
        m.translateAssign(0.125f * side, -0.125f, 0.0f)
        m.translateAssign(0.51f * side, -0.08f - 1.2f * h, -0.75f)
        if (swingOnHand) {
            when (swingType) {
                SwingType.WHACK -> {
                    val sqrtW = sqrt(w)
                    val k = SineTable.sin((sqrtW * PI_F).toDouble())
                    m.translateAssign(
                        -0.5f * side * k,
                        0.4f * SineTable.sin((sqrtW * 2.0f * PI_F).toDouble()) - 0.3f * k,
                        -0.3f * SineTable.sin((w * PI_F).toDouble()),
                    )
                    m.rotateXAssign((-45.0f * k).rad)
                    m.rotateYAssign((-30.0f * side * k).rad)
                }
                SwingType.STAB -> {
                    applySpearAttack(m, w, side, -0.3f, rotate = true)
                }
                SwingType.NONE -> Unit
            }
        }
        applyFinalMapTransform(m)
        return m.unsafe
    }

    data class TwoHandedBase(val matrix: Mat4f, val swung: Boolean, val tilt: Tilt)

    fun twoHandedBase(
        basePose: Mat4f,
        pitch: Float,
        h: Float,
        w: Float,
        swingHand: Hands?,
        swingType: SwingType,
    ): TwoHandedBase {
        val m = MMat4f().apply { set(basePose) }
        val swung = swingHand != null && swingType != SwingType.NONE
        if (swingHand != null) {
            when (swingType) {
                SwingType.WHACK -> {
                    m.translateAssign(0.0f, 0.1f * SineTable.sin((w * PI_F).toDouble()), -0.4f * SineTable.sin((sqrt(w) * PI_F).toDouble()))
                }
                SwingType.STAB -> {
                    applySpearAttack(m, w, 1.0f, 0.0f, rotate = false)
                }
                SwingType.NONE -> Unit
            }
        }
        val tilt = twoHandedTilt(pitch)
        m.translateAssign(0.0f, 0.04f - 1.2f * h - 0.5f * tilt.m, -0.72f)
        m.rotateXAssign((-85.0f * tilt.m).rad)
        return TwoHandedBase(m.unsafe, swung, tilt)
    }

    fun twoHandedHoldingArmMatrix(twoHandedBase: Mat4f, side: Float): Mat4f {
        val m = MMat4f().apply { set(twoHandedBase) }
        m.rotateYAssign(90.0f.rad)
        m.rotateYAssign(92.0f.rad)
        m.rotateXAssign(45.0f.rad)
        m.rotateZAssign((-41.0f * side).rad)
        m.translateAssign(0.3f * side, -1.1f, 0.45f)
        return m.unsafe
    }

    fun twoHandedMapMatrix(base: TwoHandedBase, w: Float): Mat4f {
        val m = MMat4f().apply { set(base.matrix) }
        if (base.swung) {
            m.rotateXAssign((20.0f * SineTable.sin((sqrt(w) * PI_F).toDouble())).rad)
        }
        m.scaleAssign(2.0f)
        applyFinalMapTransform(m)
        return m.unsafe
    }

    private fun invLerp(value: Float, a: Float, b: Float): Float = ((value - a) / (b - a)).coerceIn(0.0f, 1.0f)

    private fun outBack(x: Float): Float {
        val xm1 = (x - 1.0)
        return (1.0 + 2.70158 * xm1 * xm1 * xm1 + 1.70158 * xm1 * xm1).toFloat()
    }

    private fun inOutExpo(x: Float): Float = when {
        x <= 0.0f -> 0.0f
        x >= 1.0f -> 1.0f
        x < 0.5f -> (2.0.pow(20.0 * x - 10.0) / 2.0).toFloat()
        else -> ((2.0 - 2.0.pow(-20.0 * x + 10.0)) / 2.0).toFloat()
    }
}
