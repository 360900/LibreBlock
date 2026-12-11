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

package org.libreblock.gui.rendering.entities.renderer.living.quadruped

import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.PartBuilder
import kotlin.math.PI

/** Meshes of the cow, pig, sheep and chicken (rendering/entity-models behaviors 59 to 63 and 130 to 133). */
object FarmMeshes {
    private val HALF_PI = (PI / 2).toFloat()

    /** Behavior 59: four standard legs of [size] pixels at X ±[x]; [mirrorLeft] and [mirrorRight] select the mirrored sides. */
    fun PartBuilder.legs(size: Int, x: Number, mirrorLeft: Boolean, mirrorRight: Boolean) {
        val y = 24 - size
        val px = x.toFloat()
        part("right_hind_leg", -px, y, 7) { box(0, 16, -2, 0, -2, 4, size, 4, mirror = mirrorRight) }
        part("left_hind_leg", px, y, 7) { box(0, 16, -2, 0, -2, 4, size, 4, mirror = mirrorLeft) }
        part("right_front_leg", -px, y, -5) { box(0, 16, -2, 0, -2, 4, size, 4, mirror = mirrorRight) }
        part("left_front_leg", px, y, -5) { box(0, 16, -2, 0, -2, 4, size, 4, mirror = mirrorLeft) }
    }

    enum class CowType { NORMAL, WARM, COLD }

    /** Behavior 60: the normal, warm and cold cow meshes. */
    fun cow(type: CowType = CowType.NORMAL): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("head", 0, 4, -8) {
            box(0, 0, -4, -4, -6, 8, 8, 6)
            when (type) {
                CowType.NORMAL -> {
                    box(1, 33, -3, 1, -7, 6, 3, 1)
                    box(22, 0, -5, -5, -5, 1, 3, 1)
                    box(22, 0, 4, -5, -5, 1, 3, 1)
                }

                CowType.WARM -> {
                    box(1, 33, -3, 1, -7, 6, 3, 1)
                    box(27, 0, -8, -3, -5, 4, 2, 2)
                    box(39, 0, -8, -5, -5, 2, 2, 2)
                    box(27, 0, 4, -3, -5, 4, 2, 2, mirror = true)
                    box(39, 0, 6, -5, -5, 2, 2, 2, mirror = true)
                }

                CowType.COLD -> {
                    box(9, 33, -3, 1, -7, 6, 3, 1)
                    part("right_horn", -4.5f, -2.5f, -3.5f, pitch = 1.5708f) { box(0, 40, -1.5f, -4.5f, -0.5f, 2, 6, 2) }
                    part("left_horn", 5.5f, -2.5f, -5, pitch = 1.5708f) { box(0, 32, -1.5f, -3, -0.5f, 2, 6, 2) }
                }
            }
        }
        part("body", 0, 5, 2, pitch = HALF_PI) {
            if (type == CowType.COLD) box(20, 32, -6, -10, -7, 12, 18, 10, 0.5f)
            box(18, 4, -6, -10, -7, 12, 18, 10)
            box(52, 0, -2, 2, -8, 4, 6, 1)
        }
        legs(12, 4, mirrorLeft = true, mirrorRight = false)
    }

    /** Behavior 130. */
    fun babyCow(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("head", 0, 13.569f, -5.1667f) {
            box(0, 18, -3, -4.569f, -4.8333f, 6, 6, 5)
            box(8, 29, 3, -5.569f, -3.8333f, 1, 2, 1)
            box(4, 29, -4, -5.569f, -3.8333f, 1, 2, 1, mirror = true)
            box(12, 29, -2, -1.569f, -5.8333f, 4, 3, 1)
        }
        part("body", 3, 19, -5) { box(0, 0, -7, -7, -1, 8, 6, 12) }
        part("right_front_leg", -2.5f, 18, -3.5f) { box(22, 18, -1.5f, 0, -1.5f, 3, 6, 3) }
        part("left_front_leg", 2.5f, 18, -3.5f) { box(34, 18, -1.5f, 0, -1.5f, 3, 6, 3) }
        part("right_hind_leg", -2.5f, 18, 3.5f) { box(22, 27, -1.5f, 0, -1.5f, 3, 6, 3) }
        part("left_hind_leg", 2.5f, 18, 3.5f) { box(34, 27, -1.5f, 0, -1.5f, 3, 6, 3) }
    }

    /** Behavior 61: the normal ([cold] false) or cold pig. */
    fun pig(cold: Boolean = false, g: Float = 0.0f): BlockEntityModel = EntityMesh.mesh(64, 64, g) {
        part("head", 0, 12, -6) {
            box(0, 0, -4, -4, -8, 8, 8, 8)
            box(16, 16, -2, 0, -9, 4, 3, 1)
        }
        part("body", 0, 11, 2, pitch = HALF_PI) {
            box(28, 8, -5, -10, -7, 10, 16, 8)
            if (cold) box(28, 32, -5, -10, -7, 10, 16, 8, g + 0.5f)
        }
        legs(6, 3, mirrorLeft = true, mirrorRight = false)
    }

    /** Behavior 131: the head boxes keep their own inflation, body and legs stay uninflated. */
    fun babyPig(): BlockEntityModel = EntityMesh.mesh(32, 32) {
        part("body", 0, 19, 0.5f) { box(0, 0, -3.5f, -3, -4.5f, 7, 6, 9) }
        part("head", 0, 19, -2) {
            box(0, 15, -3.5f, -5, -5, 7, 6, 6, 0.025f)
            box(6, 27, -1.5f, -1.975f, -6, 3, 2, 1, 0.015f)
        }
        part("left_front_leg", 2.5f, 22, -3) { box(0, 0, -1, 0, -1, 2, 2, 2) }
        part("right_front_leg", -2.5f, 22, -3) { box(23, 0, -1, 0, -1, 2, 2, 2) }
        part("left_hind_leg", 2.5f, 22, 4) { box(0, 4, -1, 0, -1, 2, 2, 2) }
        part("right_hind_leg", -2.5f, 22, 4) { box(23, 4, -1, 0, -1, 2, 2, 2) }
    }

    /** Behavior 62: the sheep body. */
    fun sheep(): BlockEntityModel = EntityMesh.mesh(64, 32) {
        part("head", 0, 6, -8) { box(0, 0, -3, -4, -6, 6, 6, 8) }
        part("body", 0, 5, 2, pitch = HALF_PI) { box(28, 8, -4, -10, -7, 8, 16, 6) }
        legs(12, 3, mirrorLeft = false, mirrorRight = true)
    }

    /** Behavior 62: the adult fur model. */
    fun sheepFur(): BlockEntityModel = EntityMesh.mesh(64, 32) {
        part("head", 0, 6, -8) { box(0, 0, -3, -4, -4, 6, 6, 6, 0.6f) }
        part("body", 0, 5, 2, pitch = HALF_PI) { box(28, 8, -4, -10, -7, 8, 16, 6, 1.75f) }
        part("right_hind_leg", -3, 12, 7) { box(0, 16, -2, 0, -2, 4, 6, 4, 0.5f) }
        part("left_hind_leg", 3, 12, 7) { box(0, 16, -2, 0, -2, 4, 6, 4, 0.5f) }
        part("right_front_leg", -3, 12, -5) { box(0, 16, -2, 0, -2, 4, 6, 4, 0.5f) }
        part("left_front_leg", 3, 12, -5) { box(0, 16, -2, 0, -2, 4, 6, 4, 0.5f) }
    }

    /** Behavior 132; also the baby wool model. */
    fun babySheep(): BlockEntityModel = EntityMesh.mesh(64, 32) {
        part("body", 0, 17, 0.5f) { box(0, 10, -3, -2, -4.5f, 6, 4, 9) }
        part("head", 0, 15.5f, -2.5f) { box(0, 0, -2.5f, -4.5f, -3.5f, 5, 5, 5) }
        part("right_hind_leg", -2, 19, 3) { box(0, 23, -1, 0, -1, 2, 5, 2) }
        part("left_hind_leg", 2, 19, 3) { box(24, 12, -1, 0, -1, 2, 5, 2) }
        part("right_front_leg", -2, 19, -2) { box(8, 23, -1, 0, -1, 2, 5, 2) }
        part("left_front_leg", 2, 19, -2) { box(24, 5, -1, 0, -1, 2, 5, 2) }
    }

    /** Behavior 63: the normal ([cold] false) or cold chicken. */
    fun chicken(cold: Boolean = false): BlockEntityModel = EntityMesh.mesh(64, 32) {
        part("head", 0, 15, -4) {
            box(0, 0, -2, -6, -2, 4, 6, 3)
            if (cold) box(44, 0, -3, -7, -2.015f, 6, 3, 4)
            part("beak") { box(14, 0, -2, -4, -4, 4, 2, 2) }
            part("wattle") { box(14, 4, -1, -2, -3, 2, 2, 2) }
        }
        part("body", 0, 16, 0, pitch = HALF_PI) {
            box(0, 9, -3, -4, -3, 6, 8, 6)
            if (cold) box(38, 9, 0, 3, -1, 0, 3, 5)
        }
        part("right_leg", -2, 19, 1) { box(26, 0, -1, 0, -3, 3, 5, 3) }
        part("left_leg", 1, 19, 1) { box(26, 0, -1, 0, -3, 3, 5, 3) }
        part("right_wing", -4, 13, 0) { box(24, 13, 0, 0, -3, 1, 4, 6) }
        part("left_wing", 4, 13, 0) { box(24, 13, -1, 0, -3, 1, 4, 6) }
    }

    /** Behavior 133. */
    fun babyChicken(): BlockEntityModel = EntityMesh.mesh(16, 16) {
        part("body", 0, 20.25f, -1.25f) {
            box(0, 0, -2, -2.25f, -0.75f, 4, 4, 4)
            box(10, 8, -1, -0.25f, -1.75f, 2, 1, 1)
        }
        part("left_leg", 1, 22, 0.5f) {
            box(2, 2, -0.5f, 0, 0, 1, 2, 0)
            box(0, 1, -0.5f, 2, -1, 1, 0, 1)
        }
        part("right_leg", -1, 22, 0.5f) {
            box(0, 2, -0.5f, 0, 0, 1, 2, 0)
            box(0, 0, -0.5f, 2, -1, 1, 0, 1)
        }
        part("right_wing", 2, 20, 0) { box(6, 8, 0, 0, -1, 1, 0, 2) }
        part("left_wing", -2, 20, 0) { box(4, 8, -1, 0, -1, 1, 0, 2) }
    }
}
