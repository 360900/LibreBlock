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

package org.libreblock.gui.rendering.entities.renderer.living.aquatic

import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import kotlin.math.PI

/** Code meshes of rendering/entity-models behavior 119: cod, salmon, small and large tropical fish and the three pufferfish sizes. */
object FishMeshes {
    private const val QUARTER_PI = (PI / 4.0).toFloat()

    fun cod() = EntityMesh.mesh(32, 32) {
        part("body", 0, 22, 0) { box(0, 0, -1, -2, 0, 2, 4, 7) }
        part("head", 0, 22, 0) { box(11, 0, -1, -2, -3, 2, 4, 3) }
        part("nose", 0, 22, -3) { box(0, 0, -1, -2, -1, 2, 3, 1) }
        part("right_fin", -1, 23, 0, roll = -QUARTER_PI) { box(22, 1, -2, 0, -1, 2, 0, 2) }
        part("left_fin", 1, 23, 0, roll = QUARTER_PI) { box(22, 4, 0, 0, -1, 2, 0, 2) }
        part("tail_fin", 0, 22, 7) { box(22, 3, 0, -2, 0, 0, 4, 4) }
        part("top_fin", 0, 20, 0) { box(20, -6, 0, -1, -1, 0, 1, 6) }
    }

    /** The salmon mesh at mesh scale [scale]: 0.5 small, 1 medium, 1.5 large. */
    fun salmon(scale: Float = 1.0f) = EntityMesh.mesh(32, 32, scale = scale) {
        part("body_front", 0, 20, -7.2f) {
            box(0, 0, -1.5f, -2.5f, 0, 3, 5, 8)
            part("top_front_fin", 0, -4.5f, 5) { box(2, 1, 0, 0, 0, 0, 2, 3) }
        }
        part("body_back", 0, 20, 0.8000002f) {
            box(0, 13, -1.5f, -2.5f, 0, 3, 5, 8)
            part("back_fin", 0, 0, 8) { box(20, 10, 0, -2.5f, 0, 0, 5, 6) }
            part("top_back_fin", 0, -4.5f, -1) { box(0, 2, 0, 0, 0, 0, 2, 4) }
        }
        part("head", 0, 20, -7.2f) { box(22, 0, -1, -2, -3, 2, 4, 3) }
        part("right_fin", -1.5f, 21.5f, -7.2f, roll = -QUARTER_PI) { box(-4, 0, -2, 0, 0, 2, 0, 2) }
        part("left_fin", 1.5f, 21.5f, -7.2f, roll = QUARTER_PI) { box(0, 0, 0, 0, 0, 2, 0, 2) }
    }

    /** The small tropical fish; [g] is the layer inflation (0 body, 0.008 pattern). */
    fun smallTropical(g: Float = 0.0f) = EntityMesh.mesh(32, 32, inflate = g) {
        part("body", 0, 22, 0) { box(0, 0, -1, -1.5f, -3, 2, 3, 6) }
        part("tail", 0, 22, 3) { box(22, -6, 0, -1.5f, 0, 0, 3, 6) }
        part("right_fin", -1, 22.5f, 0, yaw = QUARTER_PI) { box(2, 16, -2, -1, 0, 2, 2, 0) }
        part("left_fin", 1, 22.5f, 0, yaw = -QUARTER_PI) { box(2, 12, 0, -1, 0, 2, 2, 0) }
        part("top_fin", 0, 20.5f, -3) { box(10, -5, 0, -3, 0, 0, 3, 6) }
    }

    /** The large tropical fish; [g] is the layer inflation (0 body, 0.008 pattern). */
    fun largeTropical(g: Float = 0.0f) = EntityMesh.mesh(32, 32, inflate = g) {
        part("body", 0, 19, 0) { box(0, 20, -1, -3, -3, 2, 6, 6) }
        part("tail", 0, 19, 3) { box(21, 16, 0, -3, 0, 0, 6, 5) }
        part("right_fin", -1, 20, 0, yaw = QUARTER_PI) { box(2, 16, -2, 0, 0, 2, 2, 0) }
        part("left_fin", 1, 20, 0, yaw = -QUARTER_PI) { box(2, 12, 0, 0, 0, 2, 2, 0) }
        part("top_fin", 0, 16, -3) { box(20, 11, 0, -4, 0, 0, 4, 6) }
        part("bottom_fin", 0, 22, -3) { box(20, 21, 0, 0, 0, 0, 4, 6) }
    }

    fun smallPufferfish() = EntityMesh.mesh(32, 32) {
        part("body", 0, 23, 0) { box(0, 27, -1.5f, -2, -1.5f, 3, 2, 3) }
        part("right_eye", 0, 20, 0) { box(24, 6, -1.5f, 0, -1.5f, 1, 1, 1) }
        part("left_eye", 0, 20, 0) { box(28, 6, 0.5f, 0, -1.5f, 1, 1, 1) }
        part("back_fin", 0, 22, 1.5f) { box(-3, 0, -1.5f, 0, 0, 3, 0, 3) }
        part("right_fin", -1.5f, 22, -1.5f) { box(25, 0, -1, 0, 0, 1, 0, 2) }
        part("left_fin", 1.5f, 22, -1.5f) { box(25, 0, 0, 0, 0, 1, 0, 2) }
    }

    fun mediumPufferfish() = EntityMesh.mesh(32, 32) {
        part("body", 0, 22, 0) { box(12, 22, -2.5f, -5, -2.5f, 5, 5, 5) }
        part("right_blue_fin", -2.5f, 18, -1.5f) { box(24, 0, -2, 0, 0, 2, 0, 2) }
        part("left_blue_fin", 2.5f, 18, -1.5f) { box(24, 3, 0, 0, 0, 2, 0, 2) }
        part("top_front_fin", 0, 17, -2.5f, pitch = QUARTER_PI) { box(19, 17, -2.5f, -1, 0, 5, 1, 0) }
        part("top_back_fin", 0, 17, 2.5f, pitch = -QUARTER_PI) { box(11, 17, -2.5f, -1, 0, 5, 1, 0) }
        part("right_front_fin", -2.5f, 22, -2.5f, yaw = -QUARTER_PI) { box(5, 17, -1, -5, 0, 1, 5, 0) }
        part("right_back_fin", -2.5f, 22, 2.5f, yaw = QUARTER_PI) { box(9, 17, -1, -5, 0, 1, 5, 0) }
        part("left_back_fin", 2.5f, 22, 2.5f, yaw = -QUARTER_PI) { box(1, 17, 0, -5, 0, 1, 5, 0) }
        part("left_front_fin", 2.5f, 22, -2.5f, yaw = QUARTER_PI) { box(1, 17, 0, -5, 0, 1, 5, 0) }
        part("bottom_back_fin", -2.5f, 22, 2.5f, pitch = QUARTER_PI) { box(18, 20, 0, 0, 0, 5, 1, 0) }
        part("bottom_front_fin", 0, 22, -2.5f, pitch = -QUARTER_PI) { box(17, 19, -2.5f, 0, 0, 5, 1, 1) }
    }

    fun bigPufferfish() = EntityMesh.mesh(32, 32) {
        part("body", 0, 22, 0) { box(0, 0, -4, -8, -4, 8, 8, 8) }
        part("right_blue_fin", -4, 15, -2) { box(24, 0, -2, 0, -1, 2, 1, 2) }
        part("left_blue_fin", 4, 15, -2) { box(24, 3, 0, 0, -1, 2, 1, 2) }
        part("top_front_fin", 0, 14, -4, pitch = QUARTER_PI) { box(15, 17, -4, -1, 0, 8, 1, 0) }
        part("top_middle_fin", 0, 14, 0) { box(14, 16, -4, -1, 0, 8, 1, 1) }
        part("top_back_fin", 0, 14, 4, pitch = -QUARTER_PI) { box(23, 18, -4, -1, 0, 8, 1, 0) }
        part("right_front_fin", -4, 22, -4, yaw = -QUARTER_PI) { box(5, 17, -1, -8, 0, 1, 8, 0) }
        part("left_front_fin", 4, 22, -4, yaw = QUARTER_PI) { box(1, 17, 0, -8, 0, 1, 8, 0) }
        part("bottom_front_fin", 0, 22, -4, pitch = -QUARTER_PI) { box(15, 20, -4, 0, 0, 8, 1, 0) }
        part("bottom_middle_fin", 0, 22, 0) { box(15, 20, -4, 0, 0, 8, 1, 0) }
        part("bottom_back_fin", 0, 22, 4, pitch = QUARTER_PI) { box(15, 20, -4, 0, 0, 8, 1, 0) }
        part("right_back_fin", -4, 22, 4, yaw = QUARTER_PI) { box(9, 17, -1, -8, 0, 1, 8, 0) }
        part("left_back_fin", 4, 22, 4, yaw = -QUARTER_PI) { box(9, 17, 0, -8, 0, 1, 8, 0) }
    }
}
