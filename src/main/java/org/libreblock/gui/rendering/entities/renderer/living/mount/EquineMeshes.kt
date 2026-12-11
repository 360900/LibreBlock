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

package org.libreblock.gui.rendering.entities.renderer.living.mount

import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import kotlin.math.PI

/** Equine meshes of rendering/entity-models behaviors 124 and 157. */
object EquineMeshes {
    const val HORSE_SCALE = 1.1f
    const val DONKEY_SCALE = 0.87f
    const val MULE_SCALE = 0.92f

    /** Behavior 124: the adult equine mesh with layer inflation [g]; [donkey] adds the chests and long ears, [saddle] the saddle parts of behavior 157. */
    fun adult(g: Float = 0.0f, scale: Float = 1.0f, donkey: Boolean = false, saddle: Boolean = false): BlockEntityModel = EntityMesh.mesh(64, 64, g, scale) {
        part("body", 0, 11, 5) {
            box(0, 32, -5, -8, -17, 10, 10, 22, 0.05f)
            part("tail", 0, -5, 2, PI / 6) { box(42, 36, -1.5f, 0, 0, 3, 14, 4) }
            if (donkey) {
                part("left_chest", 6, -8, 0, yaw = -PI / 2) { box(26, 21, -4, 0, -2, 8, 8, 3) }
                part("right_chest", -6, -8, 0, yaw = PI / 2) { box(26, 21, -4, 0, -2, 8, 8, 3) }
            }
            if (saddle) part("saddle") { box(26, 0, -5, -8, -9, 10, 9, 9, 0.5f) }
        }
        part("head_parts", 0, 4, -12, PI / 6) {
            box(0, 35, -2.05f, -6, -2, 4, 12, 7, 0.0f)
            part("head") {
                box(0, 13, -3, -11, -2, 6, 5, 7)
                if (donkey) {
                    part("left_ear", 1.25f, -10, 4, PI / 12, 0, PI / 12) { box(0, 12, -1, -7, 0, 2, 7, 1) }
                    part("right_ear", -1.25f, -10, 4, PI / 12, 0, -PI / 12) { box(0, 12, -1, -7, 0, 2, 7, 1) }
                } else {
                    part("left_ear") { box(19, 16, 0.55f, -13, 4, 2, 3, 1, g - 0.001f) }
                    part("right_ear") { box(19, 16, -2.55f, -13, 4, 2, 3, 1, g - 0.001f) }
                }
            }
            part("mane") { box(56, 36, -1, -11, 5.01f, 2, 16, 2) }
            part("upper_mouth") { box(0, 25, -2, -11, -7, 4, 5, 5) }
            if (saddle) {
                part("left_saddle_mouth") { box(29, 5, 2, -9, -6, 1, 2, 2) }
                part("right_saddle_mouth") { box(29, 5, -3, -9, -6, 1, 2, 2) }
                part("left_saddle_line", pitch = -PI / 6) { box(32, 2, 3.1f, -6, -8, 0, 3, 16) }
                part("right_saddle_line", pitch = -PI / 6) { box(32, 2, -3.1f, -6, -8, 0, 3, 16) }
                part("head_saddle") { box(1, 1, -3, -11, -1.9f, 6, 5, 6, 0.22f) }
                part("mouth_saddle_wrap") { box(19, 0, -2, -11, -4, 4, 5, 2, 0.2f) }
            }
        }
        part("left_hind_leg", 4, 14, 7) { box(48, 21, -3, -1.01f, -1, 4, 11, 4, mirror = true) }
        part("right_hind_leg", -4, 14, 7) { box(48, 21, -1, -1.01f, -1, 4, 11, 4) }
        part("left_front_leg", 4, 14, -10) { box(48, 21, -3, -1.01f, -1.9f, 4, 11, 4, mirror = true) }
        part("right_front_leg", -4, 14, -10) { box(48, 21, -1, -1.01f, -1.9f, 4, 11, 4) }
    }

    /** Behavior 124: the baby horse, baby skeleton horse and baby zombie horse mesh. */
    fun babyHorse(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("body", 0, 12.5f, 0) {
            box(0, 13, -4, -3.5f, -7, 8, 7, 14)
            part("tail", 0, -1, 7, -0.7418f) { box(24, 34, -1.5f, -1.5f, -1, 3, 3, 8) }
        }
        part("left_hind_leg", 2.4f, 16, 5.4f) { box(12, 46, -1.5f, -1, -1.5f, 3, 9, 3) }
        part("right_hind_leg", -2.4f, 16, 5.4f) { box(0, 46, -1.5f, -1, -1.5f, 3, 9, 3) }
        part("left_front_leg", 2.4f, 16, -5.4f) { box(12, 34, -1.5f, -1, -1.5f, 3, 9, 3) }
        part("right_front_leg", -2.4f, 16, -5.4f) { box(0, 34, -1.5f, -1, -1.5f, 3, 9, 3) }
        part("head_parts", 0, 10, -6, 0.6109f) {
            box(30, 0, -2, -6, -2, 4, 8, 4)
            part("head", 0, -6.0516f, -0.2951f) {
                box(0, 0, -3, -3.9484f, -6.705f, 6, 4, 9)
                part("left_ear", 2, -4.2484f, 1.9451f, roll = 0.2618f) { box(0, 4, -1, -2.5f, -0.8f, 2, 3, 1) }
                part("right_ear", -2, -4.2484f, 1.645f, roll = -0.2618f) { box(0, 0, -1, -2.5f, -0.5f, 2, 3, 1) }
            }
        }
    }

    /** Behavior 124: the baby donkey and baby mule mesh; every part but the body is inside the body. */
    fun babyDonkey(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("body", 1, 14, 0) {
            box(0, 13, -5, -3, -7, 8, 6, 14)
            part("tail", 0, -1.5f, 6.5f) { part("tail_cube", pitch = -0.7418f) { box(24, 33, -2.5f, -1, -0.5f, 3, 3, 8) } }
            part("left_hind_leg", 2.25f, 3.5f, 5.25f) { box(12, 44, -2.5f, -1.5f, -1.5f, 3, 8, 3) }
            part("right_hind_leg", -2.4f, 3.5f, 5.4f) { box(0, 44, -2.5f, -1.5f, -1.5f, 3, 8, 3) }
            part("left_front_leg", 2.4f, 3.5f, -5.3f) { box(12, 33, -2.5f, -1.5f, -1.5f, 3, 8, 3) }
            part("right_front_leg", -2.4f, 3.5f, -5.4f) { box(0, 33, -2.5f, -1.5f, -1.5f, 3, 8, 3) }
            part("head_parts", 0, -3, -5) {
                part("neck", pitch = 0.3927f) { box(30, 9, -3, -6, -3, 4, 8, 4) }
                part("head", 0, -5, -3) {
                    part("head_cube", 0, -1, 1, 0.3927f) { box(0, 0, -4, -3.6f, -8.4f, 6, 4, 9) }
                    part("left_ear", 2, -3.5f, -1, 0.48f, 0, 0.48f) { box(0, 0, -2, -6.5f, -0.3f, 2, 7, 1) }
                    part("right_ear", -2, -3.5f, -1, 0.48f, 0, -0.48f) { box(22, 0, -2, -6.5f, -0.3f, 2, 7, 1, mirror = true) }
                }
            }
            part("left_chest", -1, 10, 0)
            part("right_chest", -1, 10, 0)
        }
    }
}
