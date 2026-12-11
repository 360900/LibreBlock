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

package org.libreblock.gui.rendering.entities.renderer.boss

import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.wrapDegrees
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/** The ender dragon mesh, flight history and animation (rendering/entity-models behaviors 69 and 103). */
object EnderDragonModel {
    const val SHADOW = 0.5f
    const val NECKS = 5
    const val TAILS = 12
    private const val TAU = (2 * PI).toFloat()
    private val SITTING = intArrayOf(5, 6, 7, 10)

    val MESH: BlockEntityModel = EntityMesh.mesh(256, 256) {
        part("head", 0, 20, -62) {
            box(176, 44, -6, -1, -24, 12, 5, 16)
            box(112, 30, -8, -8, -10, 16, 16, 16)
            for (x in intArrayOf(-5, 3)) {
                box(0, 0, x, -12, -4, 2, 4, 6, mirror = true)
                box(112, 0, x, -3, -22, 2, 2, 4, mirror = true)
            }
            part("jaw", 0, 4, -8) { box(176, 65, -6, 0, -16, 12, 4, 16) }
        }
        for (i in 0 until NECKS) part("neck_$i", 0, 20, -12 - 10 * i) { segment() }
        for (i in 0 until TAILS) part("tail_$i", 0, 10, 60 + 10 * i) { segment() }
        part("body", 0, 20, 8) {
            box(0, 0, -12, -16, -16, 24, 24, 64)
            for (z in intArrayOf(-10, 10, 30)) box(220, 53, -1, -22, z, 2, 6, 12)
            part("left_wing", 12, -15, -6) {
                box(112, 88, 0, -4, -4, 56, 8, 8, mirror = true)
                box(-56, 88, 0, 0, 2, 56, 0, 56, mirror = true)
                part("left_wing_tip", 56, 0, 0) {
                    box(112, 136, 0, -2, -2, 56, 4, 4, mirror = true)
                    box(-56, 144, 0, 0, 2, 56, 0, 56, mirror = true)
                }
            }
            part("right_wing", -12, -15, -6) {
                box(112, 88, -56, -4, -4, 56, 8, 8)
                box(-56, 88, -56, 0, 2, 56, 0, 56)
                part("right_wing_tip", -56, 0, 0) {
                    box(112, 136, -56, -2, -2, 56, 4, 4)
                    box(-56, 144, -56, 0, 2, 56, 0, 56)
                }
            }
            for ((side, x) in listOf("left" to 12, "right" to -12)) part("${side}_front_leg", x, 0, -6, pitch = 1.3f) {
                box(112, 104, -4, -4, -4, 8, 24, 8)
                part("${side}_front_leg_tip", 0, 20, -1, pitch = -0.5f) {
                    box(226, 138, -3, -1, -3, 6, 24, 6)
                    part("${side}_front_foot", 0, 23, 0, pitch = 0.75f) { box(144, 104, -4, 0, -12, 8, 4, 16) }
                }
            }
            for ((side, x) in listOf("left" to 16, "right" to -16)) part("${side}_hind_leg", x, -4, 34, pitch = 1.0f) {
                box(0, 0, -8, -4, -8, 16, 32, 16)
                part("${side}_hind_leg_tip", 0, 32, -4, pitch = 0.5f) {
                    box(196, 0, -6, -2, 0, 12, 32, 12)
                    part("${side}_hind_foot", 0, 31, 4, pitch = 0.75f) { box(112, 0, -9, 0, -20, 18, 6, 24) }
                }
            }
        }
    }

    private fun EntityMesh.PartBuilder.segment() {
        box(192, 104, -5, -5, -5, 10, 10, 10)
        box(48, 0, -1, -9, -3, 2, 4, 6)
    }

    fun sitting(phase: Int) = phase in SITTING

    /** The flap time and the 64-sample ring of (Y, yaw) records of behavior 103. */
    class Flight {
        private val ys = DoubleArray(64)
        private val yaws = FloatArray(64)
        private var newest = 0
        private var recorded = false
        var previousFlap = 0.0f
        var flap = 0.0f

        /** One dragon tick of the flap time; [horizontal] and [vertical] are the movement in blocks per tick. */
        fun tickFlap(dying: Boolean, sitting: Boolean, ai: Boolean, horizontal: Double, vertical: Double) {
            previousFlap = flap
            if (dying) return
            val speed = (0.2 / (horizontal * 10.0 + 1.0) * 2.0.pow(vertical)).toFloat()
            flap += if (sitting) 0.1f else speed
            if (!ai) flap = 0.5f
        }

        fun record(y: Double, yaw: Float) {
            val wrapped = wrapDegrees(yaw)
            if (!recorded) {
                ys.fill(y); yaws.fill(wrapped)
                recorded = true
                return
            }
            newest = (newest + 1) and 63
            ys[newest] = y; yaws[newest] = wrapped
        }

        private fun index(k: Int) = (newest - k) and 63

        fun y(k: Int, partial: Float): Double {
            val older = ys[index(k + 1)]
            return older + partial * (ys[index(k)] - older)
        }

        fun yaw(k: Int, partial: Float): Float {
            val older = yaws[index(k + 1)]
            return older + partial * wrapDegrees(yaws[index(k)] - older)
        }

        fun flap(partial: Float) = previousFlap + partial * (flap - previousFlap)
    }

    /** The offset g(i, S, P) in degrees; [egg] is the squared distance to the egg position centre. */
    fun offset(i: Int, base: Double, part: Double, phase: Int, egg: Double): Float = when {
        phase == 3 || phase == 4 -> i / max(egg / 4.0, 1.0).toFloat()
        sitting(phase) -> i.toFloat()
        i == 6 -> 0.0f
        else -> (part - base).toFloat()
    }

    /** Bounce b of the flap angle f. */
    fun bounce(f: Float): Float {
        val b0 = sin(f - 1.0f) + 1.0f
        return (b0 * b0 + 2.0f * b0) * 0.05f
    }

    /** Behavior 103 animation at flap time [flap]; history samples at [partial]. */
    fun animate(pose: ModelPose, flap: Float, flight: Flight, partial: Float, phase: Int, egg: Double) {
        val f = flap * TAU
        pose["jaw"].pitch = (sin(f) + 1.0f) * 0.2f
        val b = bounce(f)
        pose["root"].apply { x = 0.0f; y = (b - 2.0f) * 16.0f; z = -48.0f; pitch = rad(b * 2.0f) }

        val baseYaw = flight.yaw(6, partial)
        val baseY = flight.y(6, partial)
        val r2 = wrapDegrees(flight.yaw(5, partial) - flight.yaw(10, partial))
        val r = wrapDegrees(flight.yaw(5, partial) + r2 / 2.0f)
        var x = 0.0f
        var y = 20.0f
        var z = -12.0f
        for (i in 0 until NECKS) {
            val k = 5 - i
            val neck = pose["neck_$i"]
            neck.yaw = rad(wrapDegrees(flight.yaw(k, partial) - baseYaw)) * 1.5f
            neck.pitch = cos(0.45f * i + f) * 0.15f + rad(offset(i, baseY, flight.y(k, partial), phase, egg)) * 7.5f
            neck.roll = -rad(wrapDegrees(flight.yaw(k, partial) - r)) * 1.5f
            neck.offset(x, y, z)
            x -= sin(neck.yaw) * cos(neck.pitch) * 10.0f
            y += sin(neck.pitch) * 10.0f
            z -= cos(neck.yaw) * cos(neck.pitch) * 10.0f
        }
        pose["head"].apply {
            offset(x, y, z)
            yaw = rad(wrapDegrees(flight.yaw(0, partial) - baseYaw))
            pitch = rad(wrapDegrees(offset(6, baseY, flight.y(0, partial), phase, egg))) * 7.5f
            roll = -rad(wrapDegrees(flight.yaw(0, partial) - r))
        }
        pose["body"].roll = -rad(r2) * 1.5f

        val wingPitch = 0.125f - cos(f) * 0.2f
        val wingRoll = -(sin(f) + 0.125f) * 0.8f
        val tipRoll = (sin(f + 2.0f) + 0.5f) * 0.75f
        pose["left_wing"].rotation(wingPitch, -0.25f, wingRoll)
        pose["left_wing_tip"].roll = tipRoll
        pose["right_wing"].rotation(wingPitch, 0.25f, -wingRoll)
        pose["right_wing_tip"].roll = -tipRoll
        for (side in arrayOf("left", "right")) {
            pose["${side}_hind_leg"].pitch = 1.0f + 0.1f * b
            pose["${side}_hind_leg_tip"].pitch = 0.5f + 0.1f * b
            pose["${side}_hind_foot"].pitch = 0.75f + 0.1f * b
            pose["${side}_front_leg"].pitch = 1.3f + 0.1f * b
            pose["${side}_front_leg_tip"].pitch = -0.5f - 0.1f * b
            pose["${side}_front_foot"].pitch = 0.75f + 0.1f * b
        }

        val tailYaw = flight.yaw(11, partial)
        val tailY = flight.y(11, partial)
        x = 0.0f; y = 10.0f; z = 60.0f
        var bend = 0.0f
        for (i in 0 until TAILS) {
            val k = 12 + i
            bend += sin(0.45f * i + f) * 0.05f
            val tail = pose["tail_$i"]
            tail.yaw = rad(wrapDegrees(flight.yaw(k, partial) - tailYaw) * 1.5f + 180.0f)
            tail.pitch = bend + rad((flight.y(k, partial) - tailY).toFloat()) * 7.5f
            tail.roll = rad(wrapDegrees(flight.yaw(k, partial) - r)) * 1.5f
            tail.offset(x, y, z)
            y += sin(tail.pitch) * 10.0f
            z -= cos(tail.yaw) * cos(tail.pitch) * 10.0f
            x -= sin(tail.yaw) * cos(tail.pitch) * 10.0f
        }
    }
}
