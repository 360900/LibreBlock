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
import kotlin.math.PI

/** Meshes of rabbit, feline, fox, wolf, iron golem, snow golem, strider, armadillo, goat, panda and polar bear (behaviors 64, 65, 91 to 97, 134 to 138). */
object PetMeshes {
    private const val PI_F = PI.toFloat()
    private const val HALF_PI = (PI / 2.0).toFloat()

    /** Behavior 64: adult rabbit (64×64). */
    fun rabbit(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("body", 0, 23, 4, pitch = -0.3927f) {
            box(0, 0, -4, -6, -9, 8, 6, 10)
            part("tail", 0, -4.9916f, 0.0125f) { box(20, 16, -2, -3.0084f, -1.0125f, 4, 4, 4) }
            part("head", 0, -5.2929f, -8.1213f, pitch = 0.3927f) {
                box(0, 16, -2.5f, -3, -4, 5, 5, 5)
                part("left_ear", 1.5f, -3.7071f, -0.8787f) { box(32, 0, -1, -4.2929f, -0.1213f, 2, 5, 1) }
                part("right_ear", -1.5f, -3.7071f, -0.8787f) { box(26, 0, -1, -4.2929f, -0.1213f, 2, 5, 1) }
            }
            part("frontlegs", 0, -1.5349f, -6.3108f) {
                part("right_front_leg", -2, 1.9239f, 0.3827f, pitch = 0.3927f) { box(36, 18, -0.9f, -1, -0.9f, 2, 4, 2) }
                part("left_front_leg", 2, 1.9239f, 0.4827f, pitch = 0.3927f) { box(44, 18, -1, -1, -1, 2, 4, 2) }
            }
        }
        part("backlegs", 0, 23, 4) {
            part("right_hind_leg", -3, 0.5f, 0) {
                part("right_haunch", 0, -0.5f, 0, yaw = 0.3927f) { box(20, 24, -1, 0, -5, 2, 1, 6) }
            }
            part("left_hind_leg", 3, 0.5f, 0) {
                part("left_haunch", 0, -0.5f, 0, yaw = -0.3927f) { box(36, 24, -1, 0, -5, 2, 1, 6) }
            }
        }
    }

    /** Behaviors 64 and 134: baby rabbit (32×32). */
    fun babyRabbit(): BlockEntityModel = EntityMesh.mesh(32, 32) {
        part("body", 0, 23, 1.6f) {
            part("body_cube", 0, -2, -1.6f, pitch = -0.5236f) { box(0, 8, -2, -2, -3, 4, 3, 6) }
            part("tail", 0, -2.2f, 2) {
                part("tail_cube", -0.1f, 0, 0, pitch = -0.5236f) { box(0, 21, -1.4f, -2.0268f, -1.0177f, 3, 3, 3) }
            }
            part("head", 0, -5, -2.6f) {
                box(0, 0, -2.5f, -3, -3, 5, 4, 4)
                part("right_ear", -1.5f, -3.5f, -0.5f) { box(18, 0, -1, -3.5f, -0.5f, 2, 4, 1) }
                part("left_ear", 1.5f, -3.5f, -0.5f) { box(24, 0, -1, -3.5f, -0.5f, 2, 4, 1) }
            }
            part("frontlegs", 0, -2.5f, -2.6f) {
                part("left_front_leg", 1, 1, -0.5f, pitch = 0.3927f) {
                    part("left_front_leg_cube", 0, 1, 0, pitch = -0.3927f) { box(18, 8, -0.5f, -1.5f, -0.5f, 1, 3, 1) }
                }
                part("right_front_leg", -1, 1, -0.5f, pitch = 0.3927f) {
                    part("right_front_leg_cube", 0, 1, 0, pitch = -0.3927f) { box(14, 8, -0.5f, -1.5f, -0.5f, 1, 3, 1) }
                }
            }
        }
        part("backlegs", 0, 23, 2) {
            part("left_hind_leg", 1.5f, 0.5f, 0.5f, yaw = 3.1416f) {
                part("left_haunch", 1, 0, 0.5f, yaw = -0.7854f) { box(10, 17, -2, -0.5f, 0, 2, 1, 3) }
            }
            part("right_hind_leg", -1.5f, 0.5f, 0.5f, yaw = 3.1416f) {
                part("right_haunch", 0.5f, 0, -0.9f, yaw = 0.7854f) { box(0, 17, -2, -0.5f, 0, 2, 1, 3) }
            }
        }
    }

    /** Behavior 91: adult feline (ocelot scale 1, cat scale 0.8, collar inflate 0.01). */
    fun feline(g: Float = 0.0f, scale: Float = 1.0f): BlockEntityModel = EntityMesh.mesh(64, 32, g, scale) {
        part("head", 0, 15, -9) {
            box(0, 0, -2.5f, -2, -3, 5, 4, 5)
            box(0, 24, -1.5f, -0.001f, -4, 3, 2, 2)
            box(0, 10, -2, -3, 0, 1, 1, 2)
            box(6, 10, 1, -3, 0, 1, 1, 2)
        }
        part("body", 0, 12, -10, pitch = HALF_PI) { box(20, 0, -2, 3, -8, 4, 16, 6) }
        part("tail1", 0, 15, 8, pitch = 0.9f) { box(0, 15, -0.5f, 0, 0, 1, 8, 1) }
        part("tail2", 0, 20, 14) { box(4, 15, -0.5f, 0, 0, 1, 8, 1, -0.02f) }
        part("right_hind_leg", -1.1f, 18, 5) { box(8, 13, -1, 0, 1, 2, 6, 2) }
        part("left_hind_leg", 1.1f, 18, 5) { box(8, 13, -1, 0, 1, 2, 6, 2) }
        part("right_front_leg", -1.2f, 14.1f, -5) { box(40, 0, -1, 0, 0, 2, 10, 2) }
        part("left_front_leg", 1.2f, 14.1f, -5) { box(40, 0, -1, 0, 0, 2, 10, 2) }
    }

    /** Behavior 137: baby cat or ocelot (collar uses scale 1.01). */
    fun babyFeline(scale: Float = 1.0f): BlockEntityModel = EntityMesh.mesh(32, 32, scale = scale) {
        part("head", 0, 20, -3.125f) {
            box(0, 0, -2.5f, -3, -2.875f, 5, 4, 4)
            box(18, 0, -2, -4, -0.875f, 1, 1, 2)
            box(24, 0, 1, -4, -0.875f, 1, 1, 2)
            box(18, 3, -1.5f, -1, -3.875f, 3, 2, 1)
        }
        part("left_front_leg", 1, 22, -1.5f) { box(18, 18, -0.5f, 0, -1, 1, 2, 2) }
        part("right_front_leg", -1, 22, -1.5f) { box(12, 18, -0.5f, 0, -1, 1, 2, 2) }
        part("left_hind_leg", 1, 22, 2.5f) { box(18, 22, -0.5f, 0, -1, 1, 2, 2) }
        part("right_hind_leg", -1, 22, 2.5f) { box(12, 22, -0.5f, 0, -1, 1, 2, 2) }
        part("body", 0, 20.5f, 0.5f) { box(0, 8, -2, -1.5f, -3.5f, 4, 3, 7) }
        part("tail1", 0, 19.107f, 3.9151f, pitch = -0.567232f) { box(0, 18, -0.5f, -0.107f, 0.0849f, 1, 1, 5) }
        part("tail2")
    }

    /** Behavior 92: adult fox (48×32). */
    fun fox(): BlockEntityModel = EntityMesh.mesh(48, 32) {
        part("head", -1, 16.5f, -3) {
            box(1, 5, -3, -2, -5, 8, 6, 6)
            part("right_ear") { box(8, 1, -3, -4, -4, 2, 2, 1) }
            part("left_ear") { box(15, 1, 3, -4, -4, 2, 2, 1) }
            part("nose") { box(6, 18, -1, 2.01f, -8, 4, 2, 3) }
        }
        part("body", 0, 16, -6, pitch = HALF_PI) {
            box(24, 15, -3, 3.999f, -3.5f, 6, 11, 6)
            part("tail", -4, 15, -1, pitch = -0.05235988f) { box(30, 0, 2, 0, -1, 4, 9, 5) }
        }
        part("right_hind_leg", -5, 17.5f, 7) { box(13, 24, 2, 0.5f, -1, 2, 6, 2, 0.001f) }
        part("left_hind_leg", -1, 17.5f, 7) { box(4, 24, 2, 0.5f, -1, 2, 6, 2, 0.001f) }
        part("right_front_leg", -5, 17.5f, 0) { box(13, 24, 2, 0.5f, -1, 2, 6, 2, 0.001f) }
        part("left_front_leg", -1, 17.5f, 0) { box(4, 24, 2, 0.5f, -1, 2, 6, 2, 0.001f) }
    }

    /** Behavior 136: baby fox (32×32). */
    fun babyFox(): BlockEntityModel = EntityMesh.mesh(32, 32) {
        part("head", 0, 18.125f, 0.125f) {
            box(0, 0, -3, -2.125f, -5.125f, 6, 5, 5)
            box(18, 20, -1, 0.875f, -7.125f, 2, 2, 2)
            box(22, 8, -3, -4.125f, -4.125f, 2, 2, 1)
            box(22, 11, 1, -4.125f, -4.125f, 2, 2, 1)
        }
        part("right_hind_leg", -1.5f, 22, 4) { box(22, 4, -1, 0, -1, 2, 2, 2) }
        part("left_hind_leg", 1.5f, 22, 4) { box(22, 0, -1, 0, -1, 2, 2, 2) }
        part("right_front_leg", -1.5f, 22, 0) { box(22, 4, -1, 0, -1, 2, 2, 2) }
        part("left_front_leg", 1.5f, 22, 0) { box(22, 0, -1, 0, -1, 2, 2, 2) }
        part("body", 0, 20, 2) {
            box(0, 10, -2.5f, -2, -3, 5, 4, 6)
            part("tail", 0, -0.5f, 3) { box(0, 20, -1.5f, -1.48f, -1, 3, 3, 6) }
        }
    }

    /** Behavior 93: adult wolf (64×32); armor uses g = 0.2. */
    fun wolf(g: Float = 0.0f): BlockEntityModel = EntityMesh.mesh(64, 32, g) {
        part("head", -1, 13.5f, -7) {
            part("real_head") {
                box(0, 0, -2, -3, -2, 6, 6, 4)
                box(16, 14, -2, -5, 0, 2, 2, 1)
                box(16, 14, 2, -5, 0, 2, 2, 1)
                box(0, 10, -0.5f, -0.001f, -5, 3, 3, 4)
            }
        }
        part("body", 0, 14, 2, pitch = HALF_PI) { box(18, 14, -3, -2, -3, 6, 9, 6) }
        part("upper_body", -1, 14, -3, pitch = HALF_PI) { box(21, 0, -3, -3, -3, 8, 6, 7) }
        part("right_hind_leg", -2.5f, 16, 7) { box(0, 18, 0, 0, -1, 2, 8, 2, mirror = true) }
        part("left_hind_leg", 0.5f, 16, 7) { box(0, 18, 0, 0, -1, 2, 8, 2) }
        part("right_front_leg", -2.5f, 16, -4) { box(0, 18, 0, 0, -1, 2, 8, 2, mirror = true) }
        part("left_front_leg", 0.5f, 16, -4) { box(0, 18, 0, 0, -1, 2, 8, 2) }
        part("tail", -1, 12, 8, pitch = PI_F / 5.0f) {
            part("real_tail") { box(9, 18, 0, 0, -1, 2, 8, 2) }
        }
    }

    /** Behavior 135: baby wolf (32×32). */
    fun babyWolf(): BlockEntityModel = EntityMesh.mesh(32, 32) {
        part("head", 0, 18.25f, -4) {
            box(0, 12, -2.99f, -3.25f, -3, 6, 5, 5, 0.025f)
            box(17, 12, -1.5f, -0.24f, -5, 3, 2, 2)
            part("right_ear", -2, -4.25f, -0.5f) { box(0, 5, -1, -1, -0.5f, 2, 2, 1) }
            part("left_ear", 2, -4.25f, -0.5f) { box(20, 5, -1, -1, -0.5f, 2, 2, 1) }
        }
        part("body", 0, 19, 0) { box(0, 0, -3, -2, -4, 6, 4, 8) }
        part("right_hind_leg", -1.5f, 21, 3) { box(0, 22, -1, 0, -1, 2, 3, 2) }
        part("left_hind_leg", 1.5f, 21, 3) { box(8, 22, -1, 0, -1, 2, 3, 2) }
        part("right_front_leg", -1.5f, 21, -3) { box(0, 0, -1, 0, -1, 2, 3, 2) }
        part("left_front_leg", 1.5f, 21, -3) { box(20, 0, -1, 0, -1, 2, 3, 2) }
        part("tail", 0, 19, 3, pitch = -0.5236f) {
            part("tail_cube", 0, -0.6f, 0.2f, pitch = -3.1f) { box(22, 16, -1, -5.7f, -1, 2, 6, 2) }
        }
    }

    /** Behavior 94: iron golem (128×128). */
    fun ironGolem(): BlockEntityModel = EntityMesh.mesh(128, 128) {
        part("head", 0, -7, -2) {
            box(0, 0, -4, -12, -5.5f, 8, 10, 8)
            box(24, 0, -1, -5, -7.5f, 2, 4, 2)
        }
        part("body", 0, -7, 0) {
            box(0, 40, -9, -2, -6, 18, 12, 11)
            box(0, 70, -4.5f, 10, -3, 9, 5, 6, 0.5f)
        }
        part("right_arm", 0, -7, 0) { box(60, 21, -13, -2.5f, -3, 4, 30, 6) }
        part("left_arm", 0, -7, 0) { box(60, 58, 9, -2.5f, -3, 4, 30, 6) }
        part("right_leg", -4, 11, 0) { box(37, 0, -3.5f, -3, -3, 6, 16, 5) }
        part("left_leg", 5, 11, 0) { box(60, 0, -3.5f, -3, -3, 6, 16, 5, mirror = true) }
    }

    /** Behavior 95: snow golem (64×64). */
    fun snowGolem(): BlockEntityModel = EntityMesh.mesh(64, 64, -0.5f) {
        part("head", 0, 4, 0) { box(0, 0, -4, -8, -4, 8, 8, 8) }
        part("left_arm", 5, 6, 1, roll = 1.0f) { box(32, 0, -1, 0, -1, 12, 2, 2) }
        part("right_arm", -5, 6, -1, yaw = PI_F, roll = -1.0f) { box(32, 0, -1, 0, -1, 12, 2, 2) }
        part("upper_body", 0, 13, 0) { box(0, 16, -5, -10, -5, 10, 10, 10) }
        part("lower_body", 0, 24, 0) { box(0, 36, -6, -12, -6, 12, 12, 12) }
    }

    /** Behavior 96: adult strider (64×128). */
    fun strider(): BlockEntityModel = EntityMesh.mesh(64, 128) {
        part("body", 0, 1, 0) {
            box(0, 0, -8, -6, -8, 16, 14, 16)
            part("right_bottom_bristle", -8, 4, -8, roll = -1.2217305f) { box(16, 65, -12, 0, 0, 12, 0, 16, mirror = true) }
            part("right_middle_bristle", -8, -1, -8, roll = -1.134464f) { box(16, 49, -12, 0, 0, 12, 0, 16, mirror = true) }
            part("right_top_bristle", -8, -5, -8, roll = -0.87266463f) { box(16, 33, -12, 0, 0, 12, 0, 16, mirror = true) }
            part("left_top_bristle", 8, -6, -8, roll = 0.87266463f) { box(16, 33, 0, 0, 0, 12, 0, 16) }
            part("left_middle_bristle", 8, -2, -8, roll = 1.134464f) { box(16, 49, 0, 0, 0, 12, 0, 16) }
            part("left_bottom_bristle", 8, 3, -8, roll = 1.2217305f) { box(16, 65, 0, 0, 0, 12, 0, 16) }
        }
        part("right_leg", -4, 8, 0) { box(0, 32, -2, 0, -2, 4, 16, 4) }
        part("left_leg", 4, 8, 0) { box(0, 55, -2, 0, -2, 4, 16, 4) }
    }

    /** Behavior 138: baby strider (32×32). */
    fun babyStrider(): BlockEntityModel = EntityMesh.mesh(32, 32) {
        part("body", 0, 16.75f, 0) {
            box(0, 0, -3.5f, -3.75f, -4, 7, 7, 8)
            part("back_bristle", 0, -4.25f, 2) { box(0, 21, -3.5f, -2.5f, 0, 7, 3, 0) }
            part("middle_bristle", 0, -4.25f, 0) { box(0, 18, -3.5f, -2.5f, 0, 7, 3, 0) }
            part("front_bristle", 0, -4.25f, -2) { box(0, 15, -3.5f, -2.5f, 0, 7, 3, 0) }
        }
        part("right_leg", -1.5f, 20, 0) { box(0, 24, -1, 0, -1, 2, 4, 2) }
        part("left_leg", 1.5f, 20, 0) { box(8, 24, -1, 0, -1, 2, 4, 2) }
    }

    /** Behavior 97: adult armadillo (64×64). */
    fun armadillo(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("body", 0, 21, 4) {
            part("body_boxes") {
                box(0, 20, -4, -7, -10, 8, 8, 12, 0.3f)
                box(0, 40, -4, -7, -10, 8, 8, 12)
            }
            part("tail", 0, -3, 1, pitch = 0.5061f) { box(44, 53, -0.5f, -0.0865f, 0.0933f, 1, 6, 1) }
            part("head", 0, -2, -11) {
                part("head_cube", pitch = -0.3927f) { box(43, 15, -1.5f, -1, -1, 3, 5, 2) }
                part("right_ear", -1, -1, 0) {
                    part("right_ear_cube", -0.5f, 0, -0.6f, 0.1886f, -0.3864f, -0.0718f) { box(43, 10, -2, -3, 0, 2, 5, 0) }
                }
                part("left_ear", 1, -2, 0) {
                    part("left_ear_cube", 0.5f, 1, -0.6f, 0.1886f, 0.3864f, 0.0718f) { box(47, 10, 0, -3, 0, 2, 5, 0) }
                }
            }
        }
        part("right_hind_leg", -2, 21, 4) { box(51, 31, -1, 0, -1, 2, 3, 2) }
        part("left_hind_leg", 2, 21, 4) { box(42, 31, -1, 0, -1, 2, 3, 2) }
        part("right_front_leg", -2, 21, -4) { box(51, 43, -1, 0, -1, 2, 3, 2) }
        part("left_front_leg", 2, 21, -4) { box(42, 43, -1, 0, -1, 2, 3, 2) }
        part("cube", 0, 24, 0) { box(0, 0, -5, -10, -6, 10, 10, 10) }
    }

    /** Behavior 97: baby armadillo (64×64). */
    fun babyArmadillo(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("body", 0, 20, 0.5f) {
            part("body_boxes") {
                box(0, 0, -2.5f, -2, -3.5f, 5, 4, 7, 0.3f)
                box(0, 11, -2.5f, -2, -3, 5, 4, 6)
            }
            part("tail", 0, 0, 3.4f) {
                part("tail_cube", 0, 1.5f, 1, pitch = -1.0472f) { box(22, 11, -0.5f, -0.5f, -2, 1, 1, 4) }
            }
            part("head", 0, 0, -3.2f) {
                part("head_cube", pitch = 0.7417649f) {
                    box(20, 17, -1, -2, -4, 2, 2, 4)
                    part("right_ear", -1, -2, -0.3f, -0.4363f, -0.1134f, 0.0524f) { box(28, 8, -1.8f, -2, 0, 2, 3, 0, mirror = true) }
                    part("left_ear", 1, -2, -0.3f, -0.4363f, 0.1134f, -0.0524f) { box(28, 8, -0.2f, -2, 0, 2, 3, 0) }
                }
            }
        }
        part("right_hind_leg", -1.5f, 22, 2.5f) { box(20, 27, -1, 0, -1, 2, 2, 2, mirror = true) }
        part("left_hind_leg", 1.5f, 22, 2.5f) { box(20, 27, -1, 0, -1, 2, 2, 2) }
        part("right_front_leg", 1.5f, 22, -1.5f) { box(20, 23, -1, 0, -1, 2, 2, 2) }
        part("left_front_leg", -1.5f, 22, -1.5f) { box(24, 0, -1, 0, -1, 2, 2, 2, mirror = true) }
        part("cube", 0, 20.7f, 0.5f) { box(0, 25, -3, -3, -3, 6, 6, 6, 0.3f) }
    }

    /** Behavior 97: adult goat (64×64). */
    fun goat(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("head", 1, 14, 0) {
            box(2, 61, -6, -11, -10, 3, 2, 1)
            box(2, 61, 2, -11, -10, 3, 2, 1, mirror = true)
            box(23, 52, -0.5f, -3, -14, 0, 7, 5, mirror = true)
            part("left_horn") { box(12, 55, -0.01f, -16, -10, 2, 7, 2) }
            part("right_horn") { box(12, 55, -2.99f, -16, -10, 2, 7, 2) }
            part("nose", 0, -8, -8, pitch = 0.9599f) { box(34, 46, -3, -4, -8, 5, 7, 10) }
        }
        part("body", 0, 24, 0) {
            box(1, 1, -4, -17, -7, 9, 11, 16)
            box(0, 28, -5, -18, -8, 11, 14, 11)
        }
        part("left_hind_leg", 1, 14, 4) { box(36, 29, 0, 4, 0, 3, 6, 3) }
        part("right_hind_leg", -3, 14, 4) { box(49, 29, 0, 4, 0, 3, 6, 3) }
        part("left_front_leg", 1, 14, -6) { box(49, 2, 0, 0, 0, 3, 10, 3) }
        part("right_front_leg", -3, 14, -6) { box(35, 2, 0, 0, 0, 3, 10, 3) }
    }

    /** Behavior 97: baby goat (64×64). */
    fun babyGoat(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("head", 0, 15.5f, -3, pitch = 0.4363f) {
            box(0, 0, -2, -3.8126f, -5.1548f, 4, 4, 6)
            part("inner_head", 0, -1.3126f, -1.1548f) { box(0, 0, -2, -2.5f, -4, 4, 4, 6) }
            part("left_horn", -1.5f, -1.5f, -1, pitch = -PI_F / 8.0f) { box(24, 0, 2, -4.5f, 0, 1, 2, 1, mirror = true) }
            part("right_horn", -1.5f, -1.5f, -1, pitch = -PI_F / 8.0f) { box(24, 0, 0, -4.5f, 0, 1, 2, 1, mirror = true) }
            part("left_ear", 1.7f, -2.3126f, 0.1452f, yaw = PI_F / 6.0f) { box(0, 12, 0, -0.5f, -0.5f, 2, 1, 1) }
            part("right_ear", -1.7f, -2.3126f, 0.1452f, yaw = -PI_F / 6.0f) { box(0, 12, -2, -0.5f, -0.5f, 2, 1, 1, mirror = true) }
        }
        part("body", 0, 17.8f, 0) {
            box(0, 10, -3, -2.3f, -4.5f, 6, 5, 9)
            box(0, 24, -2.5f, -2.2f, -4, 5, 4, 8)
        }
        part("left_hind_leg", 1.5f, 19.5f, 3) { box(29, 12, -1, -0.5f, -1, 2, 5, 2) }
        part("right_hind_leg", -1.5f, 19.5f, 3) { box(21, 12, -1, -0.5f, -1, 2, 5, 2) }
        part("right_front_leg", -1.5f, 19.5f, -2) { box(21, 5, -1, -0.5f, -1, 2, 5, 2) }
        part("left_front_leg", 1.5f, 19.5f, -2) { box(29, 5, -1, -0.5f, -1, 2, 5, 2) }
    }

    /** Behavior 97: adult panda (64×64). */
    fun panda(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("head", 0, 11.5f, -17) {
            box(0, 6, -6.5f, -5, -4, 13, 10, 9)
            box(45, 16, -3.5f, 0, -6, 7, 5, 2)
            box(52, 25, 3.5f, -8, -1, 5, 4, 1)
            box(52, 25, -8.5f, -8, -1, 5, 4, 1)
        }
        part("body", 0, 10, 0, pitch = HALF_PI) { box(0, 25, -9.5f, -13, -6.5f, 19, 26, 13) }
        part("right_hind_leg", -5.5f, 15, 9) { box(40, 0, -3, 0, -3, 6, 9, 6) }
        part("left_hind_leg", 5.5f, 15, 9) { box(40, 0, -3, 0, -3, 6, 9, 6) }
        part("right_front_leg", -5.5f, 15, -9) { box(40, 0, -3, 0, -3, 6, 9, 6) }
        part("left_front_leg", 5.5f, 15, -9) { box(40, 0, -3, 0, -3, 6, 9, 6) }
    }

    /** Behavior 97: baby panda (64×64). */
    fun babyPanda(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("body", 0, 18.5f, 2.5f) { box(0, 11, -4.5f, -3.5f, -5.5f, 9, 7, 11) }
        part("head", 0, 19, -3) {
            box(0, 0, -3.5f, -3, -5, 7, 6, 5)
            box(24, 6, -2, 1, -6, 4, 2, 1)
            box(24, 0, -4.5f, -4, -3.5f, 3, 3, 1)
            box(33, 0, 1.5f, -4, -3.5f, 3, 3, 1)
        }
        part("right_hind_leg", -3, 22, 6.5f) { box(0, 34, -1.5f, 0, -1.5f, 3, 2, 3) }
        part("left_hind_leg", 3, 22, 6.5f) { box(12, 34, -1.5f, 0, -1.5f, 3, 2, 3) }
        part("right_front_leg", -3, 22, -1.5f) { box(0, 29, -1.5f, 0, -1.5f, 3, 2, 3) }
        part("left_front_leg", 3, 22, -1.5f) { box(12, 29, -1.5f, 0, -1.5f, 3, 2, 3) }
    }

    /** Behavior 97: adult polar bear (128×64, mesh scale 1.2). */
    fun polarBear(): BlockEntityModel = EntityMesh.mesh(128, 64, scale = 1.2f) {
        part("head", 0, 10, -16) {
            box(0, 0, -3.5f, -3, -3, 7, 7, 7)
            box(0, 44, -2.5f, 1, -6, 5, 3, 3)
            box(26, 0, -4.5f, -4, -1, 2, 2, 1)
            box(26, 0, 2.5f, -4, -1, 2, 2, 1, mirror = true)
        }
        part("body", -2, 9, 12, pitch = HALF_PI) {
            box(0, 19, -5, -13, -7, 14, 14, 11)
            box(39, 0, -4, -25, -7, 12, 12, 10)
        }
        part("right_hind_leg", -4.5f, 14, 6) { box(50, 22, -2, 0, -2, 4, 10, 8) }
        part("left_hind_leg", 4.5f, 14, 6) { box(50, 22, -2, 0, -2, 4, 10, 8) }
        part("right_front_leg", -3.5f, 14, -8) { box(50, 40, -2, 0, -2, 4, 10, 6) }
        part("left_front_leg", 3.5f, 14, -8) { box(50, 40, -2, 0, -2, 4, 10, 6) }
    }

    /** Behavior 97: baby polar bear (64×64). */
    fun babyPolarBear(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("body", 0, 17.5f, 0) { box(0, 9, -4, -3.5f, -6, 8, 7, 12) }
        part("head", 0, 18.625f, -5.75f) {
            box(0, 0, -3, -2.625f, -4.25f, 6, 5, 4)
            box(20, 3, -2, 0.375f, -6.25f, 4, 2, 2)
            box(20, 0, -4, -3.625f, -2.75f, 2, 2, 1)
            box(26, 0, 2, -3.625f, -2.75f, 2, 2, 1)
        }
        part("right_hind_leg", -2.5f, 21.5f, 4.5f) { box(0, 34, -1.5f, -0.5f, -1.5f, 3, 3, 3) }
        part("left_hind_leg", 2.5f, 21.5f, 4.5f) { box(12, 34, -1.5f, -0.5f, -1.5f, 3, 3, 3) }
        part("right_front_leg", -2.5f, 21.5f, -4.5f) { box(0, 28, -1.5f, -0.5f, -1.5f, 3, 3, 3) }
        part("left_front_leg", 2.5f, 21.5f, -4.5f) { box(12, 28, -1.5f, -0.5f, -1.5f, 3, 3, 3) }
    }
}
