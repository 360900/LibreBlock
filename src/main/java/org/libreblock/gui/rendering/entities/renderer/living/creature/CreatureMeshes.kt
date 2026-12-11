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

package org.libreblock.gui.rendering.entities.renderer.living.creature

import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Code meshes of rendering/entity-models for flying, aquatic and amphibian creatures: bat (109), bee (110), allay (111),
 * parrot (114), squid (115, 139), dolphin (116), turtle (117), axolotl (120), frog (121) and tadpole (143).
 * Spec parts named `root` below the model root are renamed `<family>_root`, the model root already being `root`.
 */
object CreatureMeshes {
    private const val PI_F = PI.toFloat()
    const val TENTACLES = 8

    fun bat() = EntityMesh.mesh(32, 32) {
        part("body", 0, 17, 0) {
            box(0, 0, -1.5f, 0, -1, 3, 5, 2)
            part("right_wing", -1.5f, 0, 0) {
                box(12, 0, -2, -2, 0, 2, 7, 0)
                part("right_wing_tip", -2, 0, 0) { box(16, 0, -6, -2, 0, 6, 8, 0) }
            }
            part("left_wing", 1.5f, 0, 0) {
                box(12, 7, 0, -2, 0, 2, 7, 0)
                part("left_wing_tip", 2, 0, 0) { box(16, 8, 0, -2, 0, 6, 8, 0) }
            }
            part("feet", 0, 5, 0) { box(16, 16, -1.5f, 0, 0, 3, 2, 0) }
        }
        part("head", 0, 17, 0) {
            box(0, 7, -2, -3, -1, 4, 3, 2)
            part("right_ear", -1.5f, -2, 0) { box(1, 15, -2.5f, -4, 0, 3, 5, 0) }
            part("left_ear", 1.1f, -3, 0) { box(8, 15, -0.1f, -3, 0, 3, 5, 0) }
        }
    }

    fun bee() = EntityMesh.mesh(64, 64) {
        part("bone", 0, 19, 0) {
            part("body") {
                box(0, 0, -3.5f, -4, -5, 7, 7, 10)
                part("stinger") { box(26, 7, 0, -1, 5, 0, 1, 2) }
                part("left_antenna", 0, -2, -5) { box(2, 0, 1.5f, -2, -3, 1, 2, 3) }
                part("right_antenna", 0, -2, -5) { box(2, 3, -2.5f, -2, -3, 1, 2, 3) }
            }
            part("right_wing", -1.5f, -4, -3, yaw = -0.2618f) { box(0, 18, -9, 0, 0, 9, 0, 6, inflate = 0.001f) }
            part("left_wing", 1.5f, -4, -3, yaw = 0.2618f) { box(0, 18, 0, 0, 0, 9, 0, 6, inflate = 0.001f, mirror = true) }
            part("front_legs", 1.5f, 3, -2) { box(26, 1, -5, 0, 0, 7, 2, 0) }
            part("middle_legs", 1.5f, 3, 0) { box(26, 3, -5, 0, 0, 7, 2, 0) }
            part("back_legs", 1.5f, 3, 2) { box(26, 5, -5, 0, 0, 7, 2, 0) }
        }
    }

    fun babyBee() = EntityMesh.mesh(32, 32) {
        part("bone", 0, 19.6667f, -1.8567f) {
            box(6, 12, 1, -1.6667f, -2.1633f, 1, 2, 2)
            box(0, 12, -2, -1.6667f, -2.1933f, 1, 2, 2)
            part("body", 0, 1.3333f, 2.3567f) {
                box(0, 0, -2, -2, -2.5f, 4, 4, 5)
                part("stinger", 0, 0.5f, 2.5f) { box(13, 2, 0, -0.5f, 0, 0, 1, 1) }
            }
            part("right_wing", -1, -0.6667f, 0.8567f, 0.2182f, 0.3491f, 0) { box(3, 9, -3, 0, 0, 3, 0, 3) }
            part("left_wing", 1, -0.6667f, 0.8567f, 0.2182f, -0.3491f, 0) { box(-3, 9, 0, 0, 0, 3, 0, 3, mirror = true) }
            part("front_legs", 0, 3.3333f, 1.8567f) { box(13, 0, -1.5f, 0, 0, 3, 1, 0) }
            part("middle_legs", 0, 3.3333f, 2.8567f) { box(13, 1, -1.5f, 0, 0, 3, 1, 0) }
            part("back_legs", 0, 3.3333f, 3.8567f) { box(13, 2, -1.5f, 0, 0, 3, 1, 0) }
        }
    }

    fun allay() = EntityMesh.mesh(32, 32) {
        part("allay_root", 0, 23.5f, 0) {
            part("head", 0, -3.99f, 0) { box(0, 0, -2.5f, -5, -2.5f, 5, 5, 5) }
            part("body", 0, -4, 0) {
                box(0, 10, -1.5f, 0, -1, 3, 4, 2)
                box(0, 16, -1.5f, 0, -1, 3, 5, 2, inflate = -0.2f)
                part("right_arm", -1.75f, 0.5f, 0) { box(23, 0, -0.75f, -0.5f, -1, 1, 4, 2, inflate = -0.01f) }
                part("left_arm", 1.75f, 0.5f, 0) { box(23, 6, -0.25f, -0.5f, -1, 1, 4, 2, inflate = -0.01f) }
                part("right_wing", -0.5f, 0, 0.6f) { box(16, 14, 0, 1, 0, 0, 5, 8) }
                part("left_wing", 0.5f, 0, 0.6f) { box(16, 14, 0, 1, 0, 0, 5, 8) }
            }
        }
    }

    fun parrot() = EntityMesh.mesh(32, 32) {
        part("body", 0, 16.5f, -3, pitch = 0.4937f) { box(2, 8, -1.5f, 0, -1.5f, 3, 6, 3) }
        part("tail", 0, 21.07f, 1.16f, pitch = 1.015f) { box(22, 1, -1.5f, -1, -1, 3, 4, 1) }
        part("left_wing", 1.5f, 16.94f, -2.76f, -0.6981f, -PI_F, 0) { box(19, 8, -0.5f, 0, -1.5f, 1, 5, 3) }
        part("right_wing", -1.5f, 16.94f, -2.76f, -0.6981f, -PI_F, 0) { box(19, 8, -0.5f, 0, -1.5f, 1, 5, 3) }
        part("head", 0, 15.69f, -2.76f) {
            box(2, 2, -1, -1.5f, -1, 2, 3, 2)
            part("head2", 0, -2, -1) { box(10, 0, -1, -0.5f, -2, 2, 1, 4) }
            part("beak1", 0, -0.5f, -1.5f) { box(11, 7, -0.5f, -1, -0.5f, 1, 2, 1) }
            part("beak2", 0, -1.75f, -2.45f) { box(16, 7, -0.5f, 0, -0.5f, 1, 2, 1) }
            part("feather", 0, -2.15f, 0.15f, pitch = -0.2214f) { box(2, 18, 0, -4, -2, 0, 5, 4) }
        }
        part("left_leg", 1, 22, -1.05f, pitch = -0.0299f) { box(14, 18, -0.5f, 0, -0.5f, 1, 2, 1) }
        part("right_leg", -1, 22, -1.05f, pitch = -0.0299f) { box(14, 18, -0.5f, 0, -0.5f, 1, 2, 1) }
    }

    /** Behaviors 115 and 139: body and eight tentacles at [radius] around Y [y], tentacle i yawed π/2 − iπ/4. */
    fun squid(baby: Boolean): BlockEntityModel {
        val radius = if (baby) 3.0f else 5.0f
        val y = if (baby) 18.5f else 15.0f
        return EntityMesh.mesh(if (baby) 32 else 64, 32) {
            if (baby) part("body", 0, 13, 0) { box(0, 0, -4, -5, -4, 8, 10, 8) } else part("body", 0, 8, 0) { box(0, 0, -6, -8, -6, 12, 16, 12, inflate = 0.02f) }
            for (i in 0 until TENTACLES) {
                val angle = i * PI_F / 4.0f
                part("tentacle$i", radius * cos(angle), y, radius * sin(angle), yaw = PI_F / 2.0f - angle) {
                    if (baby) box(0, 18, -1, -0.5f, -1, 2, 6, 2) else box(48, 0, -1, 0, -1, 2, 18, 2)
                }
            }
        }
    }

    fun dolphin() = EntityMesh.mesh(64, 64) {
        part("body", 0, 22, -5) {
            box(22, 0, -4, -7, 0, 8, 7, 13)
            part("back_fin", pitch = PI_F / 3.0f) { box(51, 0, -0.5f, 0, 8, 1, 4, 5) }
            part("left_fin", 2, -2, 4, PI_F / 3.0f, 0, 2.0f * PI_F / 3.0f) { box(48, 20, -0.5f, -4, 0, 1, 4, 7, mirror = true) }
            part("right_fin", -2, -2, 4, PI_F / 3.0f, 0, -2.0f * PI_F / 3.0f) { box(48, 20, -0.5f, -4, 0, 1, 4, 7) }
            part("tail", 0, -2.5f, 11, pitch = -0.10471976f) {
                box(0, 19, -2, -2.5f, 0, 4, 5, 11)
                part("tail_fin", 0, 0, 9) { box(19, 20, -5, -0.5f, 0, 10, 1, 6) }
            }
            part("head", 0, -4, -3) {
                box(0, 0, -4, -3, -3, 8, 7, 6)
                part("nose") { box(0, 13, -1, 2, -7, 2, 2, 4) }
            }
        }
    }

    fun babyDolphin() = EntityMesh.mesh(64, 64) {
        part("body", 0, 21.5f, 0) {
            box(20, 0, -3, -2.5f, -4, 6, 5, 8)
            part("head", 0, 1, -4) {
                box(0, 0, -3, -3.5f, -4, 6, 5, 4)
                part("nose", 0, 0.5f, -4) { box(0, 9, -1, -1, -2, 2, 2, 2) }
            }
            part("left_fin", 1.8f, 0.85f, -2.6f, 0.8727f, 0, 1.7017f) { box(34, 18, -0.5f, -1.5f, -0.5f, 1, 3, 6) }
            part("right_fin", -1.8f, 0.85f, -2.6f, 0.8727f, 0, -1.7017f) { box(48, 18, -0.5f, -1.5f, -0.5f, 1, 3, 6, mirror = true) }
            part("tail", 0, 1, 4) {
                box(0, 13, -2, -1.5f, 0, 4, 3, 7)
                part("tail_fin", 0, 0, 6) { box(22, 13, -4, -0.5f, -1, 8, 1, 4) }
            }
            part("back_fin", 0, -1, -2.7f, pitch = 0.8727f) { box(42, 0, -0.5f, -1, 1, 1, 3, 4) }
        }
    }

    fun turtle() = EntityMesh.mesh(128, 64) {
        part("head", 0, 19, -10) { box(3, 0, -3, -1, -3, 6, 5, 6) }
        part("body", 0, 11, -10, pitch = PI_F / 2.0f) {
            box(7, 37, -9.5f, 3, -10, 19, 20, 6)
            box(31, 1, -5.5f, 3, -13, 11, 18, 3)
        }
        part("egg_belly", 0, 11, -10, pitch = PI_F / 2.0f) { box(70, 33, -4.5f, 3, -14, 9, 18, 1) }
        part("right_hind_leg", -3.5f, 22, 11) { box(1, 23, -2, 0, 0, 4, 1, 10) }
        part("left_hind_leg", 3.5f, 22, 11) { box(1, 12, -2, 0, 0, 4, 1, 10) }
        part("right_front_leg", -5, 21, -4) { box(27, 30, -13, 0, -2, 13, 1, 5) }
        part("left_front_leg", 5, 21, -4) { box(27, 24, 0, 0, -2, 13, 1, 5) }
    }

    fun babyTurtle() = EntityMesh.mesh(16, 16) {
        part("body", 0, 22.9f, 1) { box(0, 0, -2, -1, -2, 4, 2, 4) }
        part("head", 0, 22.9f, -1) { box(0, 6, -1.5f, -2, -3, 3, 3, 3) }
        part("right_hind_leg", -2, 23.9f, 2.5f) { box(-1, 0, -2, 0, -0.5f, 2, 0, 1) }
        part("left_hind_leg", 2, 23.9f, 2.5f) { box(-1, 1, 0, 0, -0.5f, 2, 0, 1) }
        part("right_front_leg", -2, 23.9f, -0.5f) { box(8, 6, -2, 0, -0.5f, 2, 0, 1) }
        part("left_front_leg", 2, 23.9f, -0.5f) { box(8, 7, 0, 0, -0.5f, 2, 0, 1) }
    }

    fun tadpole() = EntityMesh.mesh(16, 16) {
        part("body", 0, 22, -3) { box(0, 0, -1.5f, -1, 0, 3, 2, 3) }
        part("tail", 0, 22, 0) { box(0, 0, 0, -1, 0, 0, 2, 7) }
    }

    fun frog() = EntityMesh.mesh(48, 48) {
        part("frog_root", 0, 24, 0) {
            part("body", 0, -2, 4) {
                box(3, 1, -3.5f, -2, -8, 7, 3, 9)
                box(23, 22, -3.5f, -1, -8, 7, 0, 9)
                part("head", 0, -2, -1) {
                    box(0, 13, -3.5f, -2, -7, 7, 3, 9)
                    box(23, 13, -3.5f, -1, -7, 7, 0, 9)
                    part("eyes", -0.5f, 0, 2) {
                        part("right_eye", -1.5f, -3, -6.5f) { box(0, 0, -1.5f, -1, -1.5f, 3, 2, 3) }
                        part("left_eye", 2.5f, -3, -6.5f) { box(0, 5, -1.5f, -1, -1.5f, 3, 2, 3) }
                    }
                }
                part("croaking_body", 0, -1, -5) { box(26, 5, -3.5f, -0.1f, -2.9f, 7, 2, 3, inflate = -0.1f) }
                part("tongue", 0, -1.01f, 1) { box(17, 13, -2, 0, -7.1f, 4, 0, 7) }
                part("left_arm", 4, -1, -6.5f) {
                    box(0, 32, -1, 0, -1, 2, 3, 3)
                    part("left_hand", 0, 3, -1) { box(18, 40, -4, 0.01f, -4, 8, 0, 8) }
                }
                part("right_arm", -4, -1, -6.5f) {
                    box(0, 38, -1, 0, -1, 2, 3, 3)
                    part("right_hand", 0, 3, 0) { box(2, 40, -4, 0.01f, -5, 8, 0, 8) }
                }
            }
            part("left_leg", 3.5f, -3, 4) {
                box(14, 25, -1, 0, -2, 3, 3, 4)
                part("left_foot", 2, 3, 0) { box(2, 32, -4, 0.01f, -4, 8, 0, 8) }
            }
            part("right_leg", -3.5f, -3, 4) {
                box(0, 25, -2, 0, -2, 3, 3, 4)
                part("right_foot", -2, 3, 0) { box(18, 32, -4, 0.01f, -4, 8, 0, 8) }
            }
        }
    }

    /** Behavior 120. The fin's cube origin is not stated; it is placed at 0,−3,−9 (one pixel above the body, down to its bottom, like the baby fin). */
    fun axolotl() = EntityMesh.mesh(64, 64) {
        part("body", 0, 19.5f, 5) {
            box(0, 11, -4, -2, -9, 8, 4, 10, inflate = 0.0f)
            box(2, 17, 0, -3, -9, 0, 5, 9, inflate = 0.0f)
            part("head", 0, 0, -9) {
                box(0, 1, -4, -3, -5, 8, 5, 5, inflate = 0.001f)
                part("top_gills", 0, -3, -1) { box(3, 37, -4, -3, 0, 8, 3, 0, inflate = 0.001f) }
                part("left_gills", -4, 0, -1) { box(0, 40, -3, -5, 0, 3, 7, 0, inflate = 0.001f) }
                part("right_gills", 4, 0, -1) { box(11, 40, 0, -5, 0, 3, 7, 0, inflate = 0.001f) }
            }
            part("right_hind_leg", -3.5f, 1, -1) { box(2, 13, -2, 0, 0, 3, 5, 0, inflate = 0.001f) }
            part("left_hind_leg", 3.5f, 1, -1) { box(2, 13, -1, 0, 0, 3, 5, 0, inflate = 0.001f) }
            part("right_front_leg", -3.5f, 1, -8) { box(2, 13, -2, 0, 0, 3, 5, 0, inflate = 0.001f) }
            part("left_front_leg", 3.5f, 1, -8) { box(2, 13, -1, 0, 0, 3, 5, 0, inflate = 0.001f) }
            part("tail", 0, 0, 1) { box(2, 19, 0, -3, 0, 0, 5, 12) }
        }
    }

    fun babyAxolotl() = EntityMesh.mesh(32, 32) {
        part("axolotl_root", 0, 24, 0) {
            part("body", 0, -1.25f, 1.75f) {
                box(0, 0, -2, -0.75f, -2.75f, 4, 2, 6)
                box(0, 12, 0, -1.75f, -2.75f, 0, 3, 5)
                part("head", 0, 0.25f, -2.75f) {
                    box(0, 8, -3, -2, -4, 6, 3, 4)
                    part("left_gills", 3, -0.5f, -2) { box(20, 8, 0, -3.5f, 0, 3, 5, 0) }
                    part("right_gills", -3, -0.5f, -2) { box(20, 3, -3, -3.5f, 0, 3, 5, 0) }
                    part("top_gills", 0, -2, -2) { box(20, 0, -3, -3, 0, 6, 3, 0) }
                }
                part("right_front_leg", -2, 0.25f, -1.25f) { box(20, 16, -3, 0, -0.5f, 3, 0, 1) }
                part("left_front_leg", 2, 0.25f, -1.25f) { box(20, 13, 0, 0, -0.5f, 3, 0, 1) }
                part("left_hind_leg", 2, 0.25f, 1.75f) { box(20, 14, 0, 0, -0.5f, 3, 0, 1) }
                part("right_hind_leg", -2, 0.25f, 1.75f, 0, 1.5708f, 1.5708f) {
                    part("right_hind_leg_plane", 0, 0, 0, -1.5708f, 0, 1.5708f) { box(20, 14, 0, 0, -0.5f, 3, 0, 1) }
                }
                part("tail", 0, -0.25f, 3.25f) { box(10, 9, 0, -1.5f, -1, 0, 3, 8) }
            }
        }
    }
}
