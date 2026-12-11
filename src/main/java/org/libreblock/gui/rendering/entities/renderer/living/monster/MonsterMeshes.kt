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

package org.libreblock.gui.rendering.entities.renderer.living.monster

import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.retain
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.scaled
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Monster meshes of rendering/entity-models behaviors 66 to 80, 84, 105 to 107, 112, 113 and 140 to 145. */
object MonsterMeshes {
    private const val PI_F = PI.toFloat()

    /** Behavior 66; [g] inflates every cube (2 for the charged layer). */
    fun creeper(g: Float = 0.0f): BlockEntityModel = EntityMesh.mesh(64, 32, g) {
        part("head", 0, 6, 0) { box(0, 0, -4, -8, -4, 8, 8, 8) }
        part("body", 0, 6, 0) { box(16, 16, -4, 0, -2, 8, 12, 4) }
        for ((name, x, z) in CREEPER_LEGS) part(name, x, 18, z) { box(0, 16, -2, 0, -2, 4, 6, 4) }
    }

    private val CREEPER_LEGS = listOf(Triple("right_hind_leg", -2, 4), Triple("left_hind_leg", 2, 4), Triple("right_front_leg", -2, -4), Triple("left_front_leg", 2, -4))

    /** The spider legs in the order hind, middle hind, middle front, front with their Z, default yaw and default roll (right side signs). */
    val SPIDER_LEGS = listOf(
        SpiderLeg("hind_leg", 2.0f, PI_F / 4, -PI_F / 4, 0.0f),
        SpiderLeg("middle_hind_leg", 1.0f, PI_F / 8, -0.58119464f, PI_F),
        SpiderLeg("middle_front_leg", 0.0f, -PI_F / 8, -0.58119464f, PI_F / 2),
        SpiderLeg("front_leg", -1.0f, -PI_F / 4, -PI_F / 4, 3 * PI_F / 2),
    )

    class SpiderLeg(val name: String, val z: Float, val yaw: Float, val roll: Float, val phase: Float)

    /** Behavior 67; the cave spider uses mesh scale 0.7. */
    fun spider(scale: Float = 1.0f): BlockEntityModel = EntityMesh.mesh(64, 32, scale = scale) {
        part("head", 0, 15, -3) { box(32, 4, -4, -4, -8, 8, 8, 8) }
        part("body0", 0, 15, 0) { box(0, 0, -3, -3, -3, 6, 6, 6) }
        part("body1", 0, 15, 9) { box(0, 12, -5, -4, -6, 10, 8, 12) }
        for (leg in SPIDER_LEGS) {
            part("right_${leg.name}", -4, 15, leg.z, 0, leg.yaw, leg.roll) { box(18, 0, -15, -1, -1, 16, 2, 2) }
            part("left_${leg.name}", 4, 15, leg.z, 0, -leg.yaw, -leg.roll) { box(18, 0, -1, -1, -1, 16, 2, 2, mirror = true) }
        }
    }

    /** One body segment of a silverfish or an endermite: size and texture offset. */
    class Segment(val width: Float, val height: Float, val depth: Float, val u: Int, val v: Int)

    val SILVERFISH = listOf(Segment(3f, 2f, 2f, 0, 0), Segment(4f, 3f, 2f, 0, 4), Segment(6f, 4f, 3f, 0, 9), Segment(3f, 3f, 3f, 0, 16), Segment(2f, 2f, 3f, 0, 22), Segment(2f, 1f, 2f, 11, 0), Segment(1f, 1f, 2f, 13, 4))
    val ENDERMITE = listOf(Segment(4f, 3f, 2f, 0, 0), Segment(6f, 4f, 5f, 0, 5), Segment(3f, 3f, 1f, 0, 14), Segment(1f, 2f, 1f, 0, 18))

    /** Segment Z pivots: −3.5, then each advances by half the sum of the two depths. */
    fun segmentZ(segments: List<Segment>): FloatArray {
        val z = FloatArray(segments.size)
        z[0] = -3.5f
        for (i in 1 until segments.size) z[i] = z[i - 1] + (segments[i - 1].depth + segments[i].depth) * 0.5f
        return z
    }

    private fun EntityMesh.PartBuilder.segments(segments: List<Segment>) {
        val z = segmentZ(segments)
        for ((i, s) in segments.withIndex()) part("segment$i", 0, 24 - s.height, z[i]) { box(s.u, s.v, -s.width / 2, 0, -s.depth / 2, s.width, s.height, s.depth) }
    }

    /** Behavior 144. */
    fun silverfish(): BlockEntityModel = EntityMesh.mesh(64, 32) {
        segments(SILVERFISH)
        val z = segmentZ(SILVERFISH)
        part("layer0", 0, 16, z[2]) { box(20, 0, -5, 0, -1.5f, 10, 8, 3) }
        part("layer1", 0, 20, z[4]) { box(20, 11, -3, 0, -1.5f, 6, 4, 3) }
        part("layer2", 0, 19, z[1]) { box(20, 18, -3, 0, -1.5f, 6, 5, 2) }
    }

    /** Behavior 145. */
    fun endermite(): BlockEntityModel = EntityMesh.mesh(64, 32) { segments(ENDERMITE) }

    /** Behavior 74: the slime's inner model. */
    fun slime(): BlockEntityModel = EntityMesh.mesh(64, 32) {
        part("cube") { box(0, 16, -3, 17, -3, 6, 6, 6) }
        part("right_eye") { box(32, 0, -3.25f, 18, -3.5f, 2, 2, 2) }
        part("left_eye") { box(32, 4, 1.25f, 18, -3.5f, 2, 2, 2) }
        part("mouth") { box(32, 8, 0, 21, -3.5f, 1, 1, 1) }
    }

    /** Behavior 74: the slime's outer layer. */
    fun slimeOuter(): BlockEntityModel = EntityMesh.mesh(64, 32) {
        part("cube") { box(0, 0, -4, 16, -4, 8, 8, 8) }
    }

    /** Behavior 74: the magma cube's eight slices and inside cube. */
    fun magmaCube(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        for (i in 0 until 8) {
            val u = if (i < 4) 0 else 32
            val v = if (i < 4) 9 * i else 9 * i - 36
            part("cube$i") { box(u, v, -4, 16 + i, -4, 8, 1, 8) }
        }
        part("inside_cube") { box(24, 40, -2, 18, -2, 4, 4, 4) }
    }

    /** Behavior 74: a sulfur cube's outer or inner cube, normal (adult) or small (baby). */
    fun sulfurCube(inner: Boolean, small: Boolean): BlockEntityModel {
        val size = if (small) 64 else 128
        val half = (if (small) 5 else 9) - if (inner) 1 else 0
        val v = if (!inner) 0 else if (small) 20 else 36
        return EntityMesh.mesh(size, size) { part("cube") { box(0, v, -half, -half, -half, 2 * half, 2 * half, 2 * half) } }
    }

    /** Section 84: the shulker. */
    fun shulker(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("lid", 0, 24, 0) { box(0, 0, -8, -16, -8, 16, 12, 16) }
        part("base", 0, 24, 0) { box(0, 28, -8, -8, -8, 16, 8, 16) }
        part("head", 0, 12, 0) { box(0, 52, -3, 0, -3, 6, 6, 6) }
    }

    /** Behavior 140: tentacle lengths drawn from the seeded generator, fixed at build time. */
    val GHAST_TENTACLES = intArrayOf(8, 13, 9, 11, 11, 10, 12, 9, 12)

    fun ghastTentacleX(i: Int) = ((i % 3 - (i / 3) % 2 * 0.5f + 0.25f) / 2.0f * 2.0f - 1.0f) * 5.0f
    fun ghastTentacleZ(i: Int) = ((i / 3) / 2.0f * 2.0f - 1.0f) * 5.0f

    /** Behavior 140: the ghast at mesh scale 4.5. */
    fun ghast(): BlockEntityModel = EntityMesh.mesh(64, 32, scale = 4.5f) {
        part("body", 0, 17.6f, 0) { box(0, 0, -8, -8, -8, 16, 16, 16) }
        for (i in 0 until 9) part("tentacle$i", ghastTentacleX(i), 24.6f, ghastTentacleZ(i)) { box(0, 0, -1, 0, -1, 2, GHAST_TENTACLES[i], 2) }
    }

    val HAPPY_GHAST_TENTACLES = intArrayOf(5, 7, 4, 5, 5, 7, 8, 8, 5)

    /** Behavior 141: mesh scale 4, a baby further 0.2375 with the inner body; [g] is the layer inflation. */
    fun happyGhast(baby: Boolean, g: Float = 0.0f): BlockEntityModel {
        val mesh = EntityMesh.mesh(64, 64, g, scale = 4.0f) {
            part("body", 0, 16, 0) {
                box(0, 0, -8, -8, -8, 16, 16, 16)
                if (baby) part("inner_body", 0, 8, 0) { box(0, 32, -8, -16, -8, 16, 16, 16, g - 0.5f) }
                for (i in 0 until 9) part("tentacle$i", ghastTentacleX(i), 7, ghastTentacleZ(i)) { box(0, 0, -1, 0, -1, 2, HAPPY_GHAST_TENTACLES[i], 2) }
            }
        }
        return if (baby) mesh.scaled(0.2375f) else mesh
    }

    /** Behavior 142. */
    fun warden(): BlockEntityModel = EntityMesh.mesh(128, 128) {
        part("bone", 0, 24, 0) {
            part("body", 0, -21, 0) {
                box(0, 0, -9, -13, -4, 18, 21, 11)
                part("right_ribcage", -7, -2, -4) { box(90, 11, -2, -11, -0.1f, 9, 21, 0) }
                part("left_ribcage", 7, -2, -4) { box(90, 11, -7, -11, -0.1f, 9, 21, 0, mirror = true) }
                part("head", 0, -13, 0) {
                    box(0, 32, -8, -16, -5, 16, 16, 10)
                    part("right_tendril", -8, -12, 0) { box(52, 32, -16, -13, 0, 16, 16, 0) }
                    part("left_tendril", 8, -12, 0) { box(58, 0, 0, -13, 0, 16, 16, 0) }
                }
                part("right_arm", -13, -13, 1) { box(44, 50, -4, 0, -4, 8, 28, 8) }
                part("left_arm", 13, -13, 1) { box(0, 58, -4, 0, -4, 8, 28, 8) }
            }
            part("right_leg", -5.9f, -13, 0) { box(76, 48, -3.1f, 0, -3, 6, 13, 6) }
            part("left_leg", 5.9f, -13, 0) { box(76, 76, -2.9f, 0, -3, 6, 13, 6) }
        }
    }

    /** Behavior 72: the warden layer submodels; a kept part's descendants draw nothing. */
    fun wardenLayer(vararg parts: String): BlockEntityModel = warden().retain(descendants = false) { it in parts }

    /** Behavior 106: the full breeze mesh at a texture size. */
    fun breeze(size: Int): BlockEntityModel = EntityMesh.mesh(size, size) {
        part("body") {
            part("rods", 0, 8, 0) {
                part("rod1", 2.5981f, -3, 1.5f, -2.7489f, -1.0472f, 3.1416f) { box(0, 17, -1, 0, -3, 2, 8, 2) }
                part("rod2", -2.5981f, -3, 1.5f, -2.7489f, 1.0472f, 3.1416f) { box(0, 17, -1, 0, -3, 2, 8, 2) }
                part("rod3", 0, -3, -3, 0.3927f, 0, 0) { box(0, 17, -1, 0, -3, 2, 8, 2) }
            }
            part("head", 0, 4, 0) {
                box(4, 24, -5, -5, -4.2f, 10, 3, 4)
                box(0, 0, -4, -8, -4, 8, 8, 8)
                part("eyes") {
                    box(4, 24, -5, -5, -4.2f, 10, 3, 4)
                    box(0, 0, -4, -8, -4, 8, 8, 8)
                }
            }
        }
        part("wind_body") {
            part("wind_bottom", 0, 24, 0) {
                box(1, 83, -2.5f, -7, -2.5f, 5, 7, 5)
                part("wind_middle", 0, -7, 0) {
                    box(74, 28, -6, -6, -6, 12, 6, 12)
                    box(78, 32, -4, -6, -4, 8, 6, 8)
                    box(49, 71, -2.5f, -6, -2.5f, 5, 6, 5)
                    part("wind_top", 0, -6, 0) {
                        box(0, 0, -9, -8, -9, 18, 8, 18)
                        box(6, 6, -6, -8, -6, 12, 8, 12)
                        box(105, 57, -2.5f, -8, -2.5f, 5, 8, 5)
                    }
                }
            }
        }
    }

    fun breezeBase() = breeze(32).retain { it == "head" || it == "rods" }
    fun breezeEyes() = breeze(32).retain { it == "eyes" }
    fun breezeWind() = breeze(128).retain { it == "wind_body" }

    /** Behavior 74: rod [i] position at [age], i being the global index across the three rings. */
    fun blazeRod(i: Int, age: Float): FloatArray {
        val ring = i / 4
        val start = when (ring) {
            0 -> age * -0.1f * PI_F
            1 -> PI_F / 4 + age * 0.03f * PI_F
            else -> 0.47123894f + age * -0.05f * PI_F
        }
        val angle = start + (i % 4) * PI_F / 2
        val radius = floatArrayOf(9.0f, 7.0f, 5.0f)[ring]
        val y = when (ring) {
            0 -> -2.0f + cos((2 * i + age) * 0.25f)
            1 -> 2.0f + cos((2 * i + age) * 0.25f)
            else -> 11.0f + cos((1.5f * i + age) * 0.5f)
        }
        return floatArrayOf(cos(angle) * radius, y, sin(angle) * radius)
    }

    /** Behavior 74. */
    fun blaze(): BlockEntityModel = EntityMesh.mesh(64, 32) {
        part("head") { box(0, 0, -4, -4, -4, 8, 8, 8) }
        for (i in 0 until 12) {
            val position = blazeRod(i, 0.0f)
            part("rod$i", position[0], position[1], position[2]) { box(0, 16, 0, 0, 0, 2, 8, 2) }
        }
    }

    /** Behavior 113. */
    fun phantom(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("body", 0, 0, 0, -0.1f) {
            box(0, 8, -3, -2, -8, 5, 3, 9)
            part("tail_base", 0, -2, 1) {
                box(3, 20, -2, 0, 0, 3, 2, 6)
                part("tail_tip", 0, 0.5f, 6) { box(4, 29, -1, 0, 0, 1, 1, 6) }
            }
            part("left_wing_base", 2, -2, -8, 0, 0, 0.1f) {
                box(23, 12, 0, 0, 0, 6, 2, 9)
                part("left_wing_tip", 6, 0, 0, 0, 0, 0.1f) { box(16, 24, 0, 0, 0, 13, 1, 9) }
            }
            part("right_wing_base", -3, -2, -8, 0, 0, -0.1f) {
                box(23, 12, -6, 0, 0, 6, 2, 9, mirror = true)
                part("right_wing_tip", -6, 0, 0, 0, 0, -0.1f) { box(16, 24, -13, 0, 0, 13, 1, 9, mirror = true) }
            }
            part("head", 0, 1, -7, 0.2f) { box(0, 0, -4, -2, -5, 7, 3, 5) }
        }
    }

    class Spike(val x: Float, val y: Float, val z: Float, val pitch: Float, val yaw: Float, val roll: Float)

    /** Behavior 105: the twelve spike base values; angles in radians. */
    val GUARDIAN_SPIKES: List<Spike> = run {
        val x = floatArrayOf(0f, 0f, 8f, -8f, -8f, 8f, 8f, -8f, 0f, 0f, 8f, -8f)
        val y = floatArrayOf(-8f, -8f, -8f, -8f, 0f, 0f, 0f, 0f, 8f, 8f, 8f, 8f)
        val z = floatArrayOf(8f, -8f, 0f, 0f, -8f, -8f, 8f, 8f, 8f, -8f, 0f, 0f)
        val pitch = floatArrayOf(1.75f, 0.25f, 0f, 0f, 0.5f, 0.5f, 0.5f, 0.5f, 1.25f, 0.75f, 0f, 0f)
        val yaw = floatArrayOf(0f, 0f, 0f, 0f, 0.25f, 1.75f, 1.25f, 0.75f, 0f, 0f, 0f, 0f)
        val roll = floatArrayOf(0f, 0f, 0.25f, 1.75f, 0f, 0f, 0f, 0f, 0f, 0f, 0.75f, 1.25f)
        List(12) { Spike(x[it], y[it], z[it], pitch[it] * PI_F, yaw[it] * PI_F, roll[it] * PI_F) }
    }

    /** Behavior 105: spike [i] pivot at [age] with withdrawal [w]. */
    fun guardianSpike(i: Int, age: Float, w: Float): FloatArray {
        val spike = GUARDIAN_SPIKES[i]
        val k = 1.0f + cos(age * 1.5f + i) * 0.01f - w
        return floatArrayOf(spike.x * k, 16.0f + spike.y * k, spike.z * k)
    }

    /** Behavior 105; the elder guardian uses mesh scale 2.35. */
    fun guardian(scale: Float = 1.0f): BlockEntityModel = EntityMesh.mesh(64, 64, scale = scale) {
        part("head") {
            box(0, 0, -6, 10, -8, 12, 12, 16)
            box(0, 28, -8, 10, -6, 2, 12, 12)
            box(0, 28, 6, 10, -6, 2, 12, 12, mirror = true)
            box(16, 40, -6, 8, -6, 12, 2, 12)
            box(16, 40, -6, 22, -6, 12, 2, 12)
            for ((i, spike) in GUARDIAN_SPIKES.withIndex()) {
                val pivot = guardianSpike(i, 0.0f, 0.0f)
                part("spike$i", pivot[0], pivot[1], pivot[2], spike.pitch, spike.yaw, spike.roll) { box(0, 0, -1, -4.5f, -1, 2, 9, 2) }
            }
            part("eye", 0, 0, -8.25f) { box(8, 0, -1, 15, 0, 2, 2, 1) }
            part("tail0") {
                box(40, 0, -2, 14, 7, 4, 4, 8)
                part("tail1", -1.5f, 0.5f, 14) {
                    box(0, 54, 0, 14, 0, 3, 3, 7)
                    part("tail2", 0.5f, 0.5f, 6) {
                        box(41, 32, 0, 14, 0, 2, 2, 6)
                        box(25, 19, 1, 10.5f, 3, 1, 9, 9)
                    }
                }
            }
        }
    }

    /** Behavior 107. */
    fun creaking(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("inner_root", 0, 24, 0) {
            part("upper_body", -1, -19, 0) {
                part("head", -3, -11, 0) {
                    box(0, 0, -3, -10, -3, 6, 10, 6)
                    box(28, 31, -3, -13, -3, 6, 3, 6)
                    box(12, 40, 3, -13, 0, 9, 14, 0)
                    box(34, 12, -12, -14, 0, 9, 14, 0)
                }
                part("body", 0, -7, 1) {
                    box(0, 16, 0, -3, -3, 6, 13, 5)
                    box(24, 0, -6, -4, -3, 6, 7, 5)
                }
                part("right_arm", -7, -9.5f, 1.5f) {
                    box(22, 13, -2, -1.5f, -1.5f, 3, 21, 3)
                    box(46, 0, -2, 19.5f, -1.5f, 3, 4, 3)
                }
                part("left_arm", 6, -9, 0.5f) {
                    box(30, 40, 0, -1, -1.5f, 3, 16, 3)
                    box(52, 12, 0, -5, -1.5f, 3, 4, 3)
                    box(52, 19, 0, 15, -1.5f, 3, 4, 3)
                }
            }
            part("left_leg", 1.5f, -16, 0.5f) {
                box(42, 40, -1.5f, 0, -1.5f, 3, 16, 3)
                box(45, 55, -1.5f, 15.7f, -4.5f, 5, 0, 9)
            }
            part("right_leg", -1, -17.5f, 0.5f) {
                box(0, 34, -3, -1.5f, -1.5f, 3, 19, 3)
                box(45, 46, -5, 17.2f, -4.5f, 5, 0, 9)
                box(12, 34, -3, -4.5f, -1.5f, 3, 3, 3)
            }
        }
    }

    fun creakingEyes() = creaking().retain(descendants = false) { it == "head" }

    /** Behavior 80. */
    fun ravager(): BlockEntityModel = EntityMesh.mesh(128, 128) {
        part("neck", 0, -7, 5.5f) {
            box(68, 73, -5, -1, -18, 10, 10, 18)
            part("head", 0, 16, -17) {
                box(0, 0, -8, -20, -14, 16, 20, 16)
                box(0, 0, -2, -6, -18, 4, 8, 4)
                part("right_horn", -10, -14, -8, 1.0995574f) { box(74, 55, 0, -14, -2, 2, 14, 4) }
                part("left_horn", 8, -14, -8, 1.0995574f) { box(74, 55, 0, -14, -2, 2, 14, 4, mirror = true) }
                part("mouth", 0, -2, 2) { box(0, 36, -8, 0, -16, 16, 3, 16) }
            }
        }
        part("body", 0, 1, 2, PI_F / 2) {
            box(0, 55, -7, -10, -7, 14, 16, 20)
            box(0, 91, -6, 6, -7, 12, 13, 18)
        }
        part("right_hind_leg", -8, -13, 18) { box(96, 0, -4, 0, -4, 8, 37, 8) }
        part("left_hind_leg", 8, -13, 18) { box(96, 0, -4, 0, -4, 8, 37, 8, mirror = true) }
        part("right_front_leg", -8, -13, -5) { box(64, 0, -4, 0, -4, 8, 37, 8) }
        part("left_front_leg", 8, -13, -5) { box(64, 0, -4, 0, -4, 8, 37, 8, mirror = true) }
    }

    /** Behavior 112. */
    fun vex(): BlockEntityModel = EntityMesh.mesh(32, 32) {
        part("inner_root", 0, -2.5f, 0) {
            part("head", 0, 20, 0) { box(0, 0, -2.5f, -5, -2.5f, 5, 5, 5) }
            part("body", 0, 20, 0) {
                box(0, 10, -1.5f, 0, -1, 3, 4, 2)
                box(0, 16, -1.5f, 1, -1, 3, 5, 2, -0.2f)
                part("right_arm", -1.75f, 0.25f, 0) { box(23, 0, -1.25f, -0.5f, -1, 2, 4, 2, -0.1f) }
                part("left_arm", 1.75f, 0.25f, 0) { box(23, 6, -0.75f, -0.5f, -1, 2, 4, 2, -0.1f) }
                part("left_wing", 0.5f, 1, 1) { box(16, 14, 0, 0, 0, 0, 5, 8, mirror = true) }
                part("right_wing", -0.5f, 1, 1) { box(16, 14, 0, 0, 0, 0, 5, 8) }
            }
        }
    }
}
