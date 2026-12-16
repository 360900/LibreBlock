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

package org.libreblock.gui.rendering.entities.feature.text

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/** Entity name tag and score line drawing (other/gaps-14). */
object NameTagLogic {
    /** Statement 4: the lift above the attachment point, along the entity frame's vertical. */
    const val LIFT = 0.5f
    const val STEP = EntityRenderLogic.NAME_TAG_STEP
    const val SCALE = 0.025f
    const val EARS_PEN_Y = -10.0f
    const val CHAT_ONLY_OPACITY = 0.25f
    const val MIN_SOLID_LIGHT = 2
    const val DISCRETE_DISTANCE = 32.0

    /** rendering/entity-models 6 and 7: a gate holds while the squared camera distance is below the squared [distance] (statement 19.2 test vectors). */
    fun within(distance2: Double, distance: Double) = distance2 < distance * distance

    /** Statement 17: the 32-block gate of a discrete living entity other than an armor stand. */
    fun discreteGate(living: Boolean, armorStand: Boolean, discrete: Boolean, distance2: Double) = !living || armorStand || !discrete || within(distance2, DISCRETE_DISTANCE)

    /** Statement 5.1. */
    fun opacity(chatOnly: Boolean, option: Float) = if (chatOnly) CHAT_ONLY_OPACITY else option

    /** Statement 5.2: black with alpha floor(o × 255). */
    fun background(opacity: Float) = floor(opacity * 255.0f).toInt() shl 24

    /** Statement 5.3: floor(max((o + 0.75) × 0.5, 0.5) × 255). */
    fun textAlpha(opacity: Float) = floor(max((opacity + 0.75f) * 0.5f, 0.5f) * 255.0f).toInt()

    /** Choose glyphs separately in submission order, including for an empty line with a backdrop. */
    inline fun passes(discrete: Boolean, opacity: Float, draw: (opaque: Boolean, alpha: Int, background: Int) -> Unit) {
        if (!discrete) draw(true, 255, 0)
        draw(false, textAlpha(opacity), background(opacity))
    }

    /** Statement 6: each light channel raised to at least 2. */
    fun solidLight(light: LightLevel) = LightLevel(max(light.block, MIN_SOLID_LIGHT), max(light.sky, MIN_SOLID_LIGHT))

    /** [solidLight] of a packed light, block light in bits 4 to 7 and sky light in bits 20 to 23. */
    fun solidLight(packed: Int): Int {
        val block = max((packed ushr 4) and 0x0F, MIN_SOLID_LIGHT)
        val sky = max((packed ushr 20) and 0x0F, MIN_SOLID_LIGHT)
        return (block shl 4) or (sky shl 20)
    }

    /** Statement 4: the pen starts at minus half the rounded-up text width. */
    fun penX(width: Float) = -ceil(width) / 2.0f

    fun penY(ears: Boolean) = if (ears) EARS_PEN_Y else 0.0f

    /** Statement 4.1: the vertical distance from the render position to the text origin, a name above a score line one [step] higher. */
    fun height(attachment: Float, step: Float) = height(attachment.toDouble(), step)

    fun height(attachment: Double, step: Float) = step + (attachment + LIFT).toFloat()

    /**
     * Statement 4: [base] (the render position, or the spawner frame of statement 19.5), moved by ([x], [y], [z]) (render offset, step, attachment and lift),
     * turned to face the camera of [yaw] and [pitch], scaled to text units with text Y down, and moved to the pen ([penX], [penY]).
     */
    fun matrix(base: Mat4f, x: Float, y: Float, z: Float, yaw: Float, pitch: Float, penX: Float, penY: Float): MMat4f = MMat4f(base).apply {
        translateAssign(Vec3f(x, y, z))
        rotateYAssign((180.0f - yaw).rad)
        rotateXAssign((-pitch).rad)
        scaleAssign(Vec3f(SCALE, -SCALE, SCALE))
        translateAssign(Vec3f(penX, penY, 0.0f))
    }

    /** Statement 11: the squared distance from [camera] to the origin of [base] moved by ([x], [y], [z]). */
    fun origin2(base: Mat4f, x: Float, y: Float, z: Float, camera: Vec3f): Double {
        val dx = (base[0, 0] * x + base[0, 1] * y + base[0, 2] * z + base[0, 3] - camera.x).toDouble()
        val dy = (base[1, 0] * x + base[1, 1] * y + base[1, 2] * z + base[1, 3] - camera.y).toDouble()
        val dz = (base[2, 0] * x + base[2, 1] * y + base[2, 2] * z + base[2, 3] - camera.z).toDouble()
        return dx * dx + dy * dy + dz * dz
    }
}
