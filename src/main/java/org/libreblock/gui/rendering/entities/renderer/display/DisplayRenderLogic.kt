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

package org.libreblock.gui.rendering.entities.renderer.display

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.data.entities.entities.display.DisplayTransformation
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import kotlin.math.PI
import kotlin.math.max

/** Behaviors 86 to 89: display billboards, transformation, light and the text display layout. */
object DisplayRenderLogic {
    const val TEXT_SCALE = -0.025f
    const val LINE_HEIGHT = 10
    const val SHADOW = 0x01
    const val SEE_THROUGH = 0x02
    const val DEFAULT_BACKGROUND = 0x04
    const val ALIGN_LEFT = 0x08
    const val ALIGN_RIGHT = 0x10
    const val CHAT_ONLY_OPACITY = 0.25f

    /** protocol/entity-metadata index 15: 0 fixed, 1 vertical, 2 horizontal, 3 center; other values read as fixed. */
    enum class Billboard {
        FIXED, VERTICAL, HORIZONTAL, CENTER;

        companion object {
            fun of(id: Int) = entries.getOrNull(id) ?: FIXED
        }
    }

    /** Behavior 87: the Y and X angles in degrees, applied Y then X. */
    fun billboard(billboard: Billboard, entityYaw: Float, entityPitch: Float, cameraYaw: Float, cameraPitch: Float) = when (billboard) {
        Billboard.FIXED -> Vec2f(-entityYaw, entityPitch)
        Billboard.HORIZONTAL -> Vec2f(-entityYaw, -cameraPitch)
        Billboard.VERTICAL -> Vec2f(180.0f - cameraYaw, entityPitch)
        Billboard.CENTER -> Vec2f(180.0f - cameraYaw, -cameraPitch)
    }

    fun billboard(matrix: MMat4f, angles: Vec2f) {
        matrix.rotateYAssign(rad(angles.x))
        matrix.rotateXAssign(rad(angles.y))
    }

    /** Translation × left rotation × scale × right rotation. */
    fun transformation(matrix: MMat4f, transformation: DisplayTransformation) {
        matrix.translateAssign(transformation.translation)
        rotate(matrix, transformation.left)
        matrix.scaleAssign(transformation.scale)
        rotate(matrix, transformation.right)
    }

    /** Multiplies by the rotation of quaternion (x, y, z, w), normalized first. */
    fun rotate(matrix: MMat4f, q: Vec4f) {
        val n = q.x * q.x + q.y * q.y + q.z * q.z + q.w * q.w
        if (n == 0.0f) return
        val s = 2.0f / n
        val x = q.x
        val y = q.y
        val z = q.z
        val w = q.w
        val rotation = MMat4f()
        rotation[0, 0] = 1.0f - s * (y * y + z * z)
        rotation[0, 1] = s * (x * y - z * w)
        rotation[0, 2] = s * (x * z + y * w)
        rotation[1, 0] = s * (x * y + z * w)
        rotation[1, 1] = 1.0f - s * (x * x + z * z)
        rotation[1, 2] = s * (y * z - x * w)
        rotation[2, 0] = s * (x * z - y * w)
        rotation[2, 1] = s * (y * z + x * w)
        rotation[2, 2] = 1.0f - s * (x * x + y * y)
        matrix *= rotation
    }

    /** protocol/entity-metadata F5: −1 is none, otherwise block light in bits 4 to 7 and sky light in bits 20 to 23. */
    fun brightness(value: Int) = if (value == -1) null else LightLevel((value shr 4) and 0x0F, (value shr 20) and 0x0F)

    /** protocol/entity-metadata index 24 of the item display; 0 (none) and unknown values give no display transform. */
    fun context(id: Int) = when (id) {
        1 -> DisplayPositions.THIRD_PERSON_LEFT_HAND
        2 -> DisplayPositions.THIRD_PERSON_RIGHT_HAND
        3 -> DisplayPositions.FIRST_PERSON_LEFT_HAND
        4 -> DisplayPositions.FIRST_PERSON_RIGHT_HAND
        5 -> DisplayPositions.HEAD
        6 -> DisplayPositions.GUI
        7 -> DisplayPositions.GROUND
        8 -> DisplayPositions.FIXED
        9 -> DisplayPositions.ON_SHELF
        else -> null
    }

    /** Behavior 88: the item display turns 180 degrees around Y before drawing its item. */
    fun itemTurn(matrix: MMat4f) = matrix.rotateYAssign(PI.toFloat())

    /** Behavior 89: alignment from the flags, left winning over right, otherwise center. */
    fun alignment(flags: Int) = when {
        flags and ALIGN_LEFT != 0 -> HorizontalAlignments.LEFT
        flags and ALIGN_RIGHT != 0 -> HorizontalAlignments.RIGHT
        else -> HorizontalAlignments.CENTER
    }

    /** Behavior 89 and edge case 12: line count × 10 − 1, an empty text counting as one line. */
    fun height(lines: Int) = max(lines, 1) * LINE_HEIGHT - 1

    fun lineY(index: Int) = index * LINE_HEIGHT

    fun lineX(alignment: HorizontalAlignments, width: Float, lineWidth: Float) = when (alignment) {
        HorizontalAlignments.LEFT -> 0.0f
        HorizontalAlignments.RIGHT -> width - lineWidth
        HorizontalAlignments.CENTER -> width / 2.0f - lineWidth / 2.0f
    }

    /** The text pose: 180 degrees around Y, then −0.025 on each axis. */
    fun textPose(matrix: MMat4f) {
        matrix.rotateYAssign(PI.toFloat())
        matrix.scaleAssign(Vec3f(TEXT_SCALE))
    }

    /** The first line starts at 1 minus half the width on X and minus the height on Y. */
    fun blockOffset(width: Float, height: Int) = Vec2f(1.0f - width / 2.0f, -height.toFloat())

    /** The background corners (−1, −1) and (width, height) in text units. */
    fun backgroundCorners(width: Float, height: Int) = Pair(Vec2f(-1.0f, -1.0f), Vec2f(width, height.toFloat()))

    /** The ARGB background: black at trunc(o × 255) with the default background bit, else the stored interpolated colour. */
    fun background(flags: Int, stored: Int, chatOnly: Boolean, opacity: Float): Int {
        if (flags and DEFAULT_BACKGROUND == 0) return stored
        val o = if (chatOnly) CHAT_ONLY_OPACITY else opacity
        return (o * 255.0f).toInt() shl 24
    }

    fun argb(color: Int) = RGBAColor((color shr 16) and 0xFF, (color shr 8) and 0xFF, color and 0xFF, (color ushr 24) and 0xFF)

    /** Text of alpha 255 on a background of alpha 0 draws with the solid features. */
    fun solidText(alpha: Int, background: Int) = alpha == 0xFF && background ushr 24 == 0

    /** The low 8 bits of the interpolated opacity. */
    fun textAlpha(opacity: Int) = opacity and 0xFF
}
