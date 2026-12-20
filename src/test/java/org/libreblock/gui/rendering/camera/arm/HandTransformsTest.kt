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
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.animation.BinaryAnimator
import org.libreblock.data.entities.entities.swing.SwingTypes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import java.util.Random

/** Spec rendering/camera rules 46 and 54 to 62. */
class HandTransformsTest {

    private fun assertMatrix(expected: Mat4f, actual: Mat4f, delta: Float = 3.0E-4f) {
        for (row in 0 until 4) for (column in 0 until 4) {
            assertEquals(expected[row, column], actual[row, column], delta, "[$row, $column]")
        }
    }

    private fun matrix(block: MMat4f.() -> Unit) = MMat4f().apply(block).unsafe

    private fun MMat4f.base(s: Float) {
        translateAssign(-s, 3.6f, 3.5f)
        rotateZAssign((s * 120.0f).rad)
        rotateXAssign(200.0f.rad)
        rotateYAssign((s * -135.0f).rad)
        translateAssign(s * 5.6f, 0.0f, 0.0f)
    }

    @Test
    fun `item arm transform`() {
        assertMatrix(matrix { translateAssign(0.56f, -0.52f, -0.72f) }, matrix { HandTransforms.itemArm(this, 1.0f, 0.0f) })
        assertMatrix(matrix { translateAssign(0.56f, -1.12f, -0.72f) }, matrix { HandTransforms.itemArm(this, 1.0f, 1.0f) })
    }

    @Test
    fun `empty arm with none swing is idle`() {
        val expected = matrix {
            translateAssign(0.64000005f, -0.6f, -0.71999997f)
            rotateYAssign(45.0f.rad)
            base(1.0f)
        }
        assertMatrix(expected, matrix { HandTransforms.arm(this, 1.0f, SwingTypes.NONE, 0.5f, 0.0f) })
        assertMatrix(expected, matrix { HandTransforms.arm(this, 1.0f, null, 0.0f, 0.0f) })
    }

    @Test
    fun `whack swing`() {
        val expected = matrix {
            translateAssign(0.241723f, -0.712780f, -0.92f)
            rotateYAssign(30.8579f.rad)
            rotateZAssign((-15.9139f).rad)
            rotateXAssign((-63.655f).rad)
            rotateYAssign((-45.0f).rad)
        }
        assertMatrix(expected, matrix {
            HandTransforms.itemArm(this, 1.0f, 0.0f)
            HandTransforms.itemSwing(this, 1.0f, SwingTypes.WHACK, 0.5f)
        })
    }

    @Test
    fun `whack arm`() {
        val expected = matrix {
            translateAssign(-0.3f * 0.79569f + 0.64000005f, 0.4f * -0.96377f - 0.6f, -0.4f - 0.71999997f)
            rotateYAssign(45.0f.rad)
            rotateYAssign((0.79569f * 70.0f).rad)
            rotateZAssign((0.70711f * -20.0f).rad)
            base(1.0f)
        }
        assertMatrix(expected, matrix { HandTransforms.arm(this, 1.0f, SwingTypes.WHACK, 0.5f, 0.0f) }, 1.0E-3f)
    }

    @Test
    fun `left block`() {
        val expected = matrix {
            translateAssign(-0.41857864f, -0.44f, -0.57857864f)
            rotateXAssign((-102.25f).rad)
            rotateYAssign((-13.365f).rad)
            rotateZAssign((-78.05f).rad)
        }
        assertMatrix(expected, matrix {
            HandTransforms.itemArm(this, -1.0f, 0.0f)
            HandTransforms.block(this, -1.0f, false)
        })
        assertMatrix(matrix { translateAssign(-0.56f, -0.52f, -0.72f) }, matrix {
            HandTransforms.itemArm(this, -1.0f, 0.0f)
            HandTransforms.block(this, -1.0f, true)
        })
    }

    @Test
    fun `eat at start`() {
        assertMatrix(matrix { translateAssign(0.56f, -0.52f, -0.72f) }, matrix { HandTransforms.eat(this, 1.0f, 31.0f - 0.0f + 1.0f, 32, 0.0f) }, 1.0E-6f)
    }

    @Test
    fun `eat halfway`() {
        val expected = matrix {
            translateAssign(0.0f, 0.0707107f, 0.0f)
            translateAssign(0.6f, -0.5f, 0.0f)
            rotateYAssign(90.0f.rad)
            rotateXAssign(10.0f.rad)
            rotateZAssign(30.0f.rad)
            translateAssign(0.56f, -0.52f, -0.72f)
        }
        assertMatrix(expected, matrix { HandTransforms.eat(this, 1.0f, 16.0f - 0.0f + 1.0f, 32, 0.0f) }, 3.0E-4f)
    }

    @Test
    fun `eat at full remaining overshoots`() {
        val j = (1.0 - Math.pow((32.0f - 0.0f + 1.0f).toDouble() / 32.0, 27.0)).toFloat()
        assertEquals(-1.30f, j, 0.01f)
    }

    @Test
    fun bow() {
        val t = 72000 - (71990 - 0.0f + 1.0f)
        assertEquals(9.0f, t)
        assertEquals(0.3675f, HandTransforms.bowProgress(t), 1.0E-6f)
        val expected = matrix {
            translateAssign(-0.2785682f, 0.18344387f, 0.15731531f)
            rotateXAssign((-13.935f).rad)
            rotateYAssign(35.3f.rad)
            rotateZAssign((-9.785f).rad)
            translateAssign(0.0f, -0.000898f, 0.0f)
            translateAssign(0.0f, 0.0f, 0.0147f)
            scaleAssign(1.0f, 1.0f, 1.0735f)
            rotateYAssign((-45.0f).rad)
        }
        assertMatrix(expected, matrix { HandTransforms.bow(this, 1.0f, t) })
    }

    @Test
    fun brush() {
        assertEquals(45.676f, HandTransforms.brushAngle(200, 0.0f), 2.0E-3f)
        assertEquals(-75.676f, HandTransforms.brushAngle(195, 0.0f), 2.0E-3f)
    }

    @Test
    fun `crossbow charge ticks`() {
        val crossbow = object : Item(minecraft("crossbow")) {}
        val random = Random(0)
        fun stack(level: Int) = ItemStack(crossbow, components = ItemComponents(mapOf(minecraft("enchantments") to mapOf("minecraft:quick_charge" to level))))
        assertEquals(listOf(25, 20, 15, 10), (0..3).map { UseAnimations.chargeTicks(stack(it), random) })
        assertEquals(25, UseAnimations.chargeTicks(ItemStack(crossbow), random))
    }

    @Test
    fun `spear attack at rest`() {
        assertMatrix(Mat4f(), matrix { SpearAnimation.firstPersonAttack(this, 1.0f, 0.0f, 0.0f, true) }, 1.0E-6f)
    }

    @Test
    fun `first-person arm is rolled 0_1 about its own pivot`() {
        val right = MMat4f().apply { HandTransforms.armRoll(this, 1.0f) }.unsafe
        val pivot = de.bixilon.kmath.vec.vec4.f.Vec4f(-5.0f / 16.0f, 2.0f / 16.0f, 0.0f, 1.0f)
        val fixed = right * pivot
        assertEquals(pivot.x, fixed.x, 1e-6f); assertEquals(pivot.y, fixed.y, 1e-6f)
        assertMatrix(matrix { translateAssign(-5.0f / 16.0f, 2.0f / 16.0f, 0.0f); rotateZAssign(0.1f); translateAssign(5.0f / 16.0f, -2.0f / 16.0f, 0.0f) }, right, 1e-6f)
        val left = MMat4f().apply { HandTransforms.armRoll(this, -1.0f) }.unsafe
        assertMatrix(matrix { translateAssign(5.0f / 16.0f, 2.0f / 16.0f, 0.0f); rotateZAssign(-0.1f); translateAssign(-5.0f / 16.0f, -2.0f / 16.0f, 0.0f) }, left, 1e-6f)
    }

    @Test
    fun `ease in out sine uses the table cosine`() {
        assertEquals(0.20609185f, BinaryAnimator.inOutSine(0.3f))
        assertEquals(0.7939081f, BinaryAnimator.inOutSine(0.7f))
        assertEquals(1.0f, BinaryAnimator.inOutSine(1.0f))
    }
}
