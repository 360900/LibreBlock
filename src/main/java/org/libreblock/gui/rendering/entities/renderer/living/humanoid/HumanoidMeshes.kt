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


package org.libreblock.gui.rendering.entities.renderer.living.humanoid

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.chunk.entities.model.ModelPart
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.replace
import kotlin.math.PI

/** Humanoid meshes of rendering/entity-models behaviors 42, 43 and 127. */
object HumanoidMeshes {
    private val PI_F = PI.toFloat()

    /** Behavior 42; [customLeft] gives the unmirrored left arm at 32,48 and left leg at 16,48 (drowned and frostbite, behavior 43). */
    fun humanoid(width: Int = 64, height: Int = 64, g: Float = 0.0f, scale: Float = 1.0f, customLeft: Boolean = false): BlockEntityModel = EntityMesh.mesh(width, height, g, scale) {
        part("head") {
            box(0, 0, -4, -8, -4, 8, 8, 8)
            part("hat") { box(32, 0, -4, -8, -4, 8, 8, 8, g + 0.5f) }
        }
        part("body") { box(16, 16, -4, 0, -2, 8, 12, 4) }
        part("right_arm", -5, 2, 0) { box(40, 16, -3, -2, -2, 4, 12, 4) }
        part("left_arm", 5, 2, 0) { if (customLeft) box(32, 48, -1, -2, -2, 4, 12, 4) else box(40, 16, -1, -2, -2, 4, 12, 4, mirror = true) }
        part("right_leg", -1.9f, 12, 0) { box(0, 16, -2, 0, -2, 4, 12, 4) }
        part("left_leg", 1.9f, 12, 0) { if (customLeft) box(16, 48, -2, 0, -2, 4, 12, 4) else box(0, 16, -2, 0, -2, 4, 12, 4, mirror = true) }
    }

    /** Behavior 127: the baby zombie, drowned, husk and frostbite mesh; the head boxes keep their own inflation. */
    fun babyZombie(g: Float = 0.0f): BlockEntityModel = EntityMesh.mesh(64, 64, g) {
        part("body", 0, 17.5f, 0) { box(16, 16, -2, -2.5f, -1, 4, 5, 2) }
        part("head", 0, 15.25f, 0) {
            box(3, 3, -3, -6.25f, -3, 6, 6, 6, 0.0f)
            box(35, 3, -3, -6.15f, -3, 6, 6, 6, 0.25f)
            part("hat")
        }
        part("right_arm", -3, 15.5f, 0) { box(36, 16, -1, -0.5f, -1, 2, 5, 2) }
        part("left_arm", 3, 15.5f, 0) { box(28, 16, -1, -0.5f, -1, 2, 5, 2) }
        part("right_leg", -1, 20, 0) { box(8, 16, -1, 0, -1, 2, 4, 2) }
        part("left_leg", 1, 20, 0) { box(0, 16, -1, 0, -1, 2, 4, 2) }
    }

    /** Behavior 46: the skeleton mesh at texture size 64 by 32; [mushrooms] adds the bogged mushrooms. */
    fun skeleton(scale: Float = 1.0f, mushrooms: Boolean = false): BlockEntityModel = EntityMesh.mesh(64, 32, scale = scale) {
        part("head") {
            box(0, 0, -4, -8, -4, 8, 8, 8)
            part("hat") { box(32, 0, -4, -8, -4, 8, 8, 8, 0.5f) }
            if (mushrooms) part("mushrooms") {
                part("red_mushroom_1", 3, -8, 3, yaw = PI_F / 4.0f) { box(50, 16, -3, -3, 0, 6, 4, 0) }
                part("red_mushroom_2", 3, -8, 3, yaw = 3.0f * PI_F / 4.0f) { box(50, 16, -3, -3, 0, 6, 4, 0) }
                part("brown_mushroom_1", -3, -8, -3, yaw = PI_F / 4.0f) { box(50, 22, -3, -3, 0, 6, 4, 0) }
                part("brown_mushroom_2", -3, -8, -3, yaw = 3.0f * PI_F / 4.0f) { box(50, 22, -3, -3, 0, 6, 4, 0) }
                part("brown_mushroom_3", -2, -1, 4, pitch = -PI_F / 2.0f, roll = PI_F / 4.0f) { box(50, 28, -3, -4, 0, 6, 4, 0) }
                part("brown_mushroom_4", -2, -1, 4, pitch = -PI_F / 2.0f, roll = 3.0f * PI_F / 4.0f) { box(50, 28, -3, -4, 0, 6, 4, 0) }
            }
        }
        part("body") { box(16, 16, -4, 0, -2, 8, 12, 4) }
        part("right_arm", -5, 2, 0) { box(40, 16, -1, -2, -1, 2, 12, 2) }
        part("left_arm", 5, 2, 0) { box(40, 16, -1, -2, -1, 2, 12, 2, mirror = true) }
        part("right_leg", -2, 12, 0) { box(0, 16, -1, 0, -1, 2, 12, 2) }
        part("left_leg", 2, 12, 0) { box(0, 16, -1, 0, -1, 2, 12, 2, mirror = true) }
    }

    /** Behavior 46: the parched dual-body mesh. */
    fun parched(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("head") {
            box(0, 0, -4, -8, -4, 8, 8, 8)
            box(0, 32, -4, -8, -4, 8, 8, 8, 0.2f)
            part("hat")
        }
        part("body") {
            box(16, 16, -4, 0, -2, 8, 12, 4)
            box(28, 0, -4, 10, -2, 8, 1, 4)
            box(16, 48, -4, 0, -2, 8, 12, 4, 0.025f)
        }
        part("right_arm", -5.5f, 2, 0) {
            box(40, 16, -1, -2, -1, 2, 12, 2)
            box(42, 33, -1.55f, -2.025f, -1.5f, 3, 12, 3)
        }
        part("left_arm", 5.5f, 2, 0) {
            box(56, 16, -1, -2, -1, 2, 12, 2)
            box(40, 48, -1.45f, -2.025f, -1.5f, 3, 12, 3)
        }
        part("right_leg", -2, 12, 0) {
            box(0, 16, -1, 0, -1, 2, 12, 2)
            box(0, 49, -1.5f, 0, -1.5f, 3, 12, 3)
        }
        part("left_leg", 2, 12, 0) {
            box(0, 16, -1, 0, -1, 2, 12, 2)
            box(4, 49, -1.5f, 0, -1.5f, 3, 12, 3)
        }
    }

    /** Behavior 48. */
    fun enderman(): BlockEntityModel = EntityMesh.mesh(64, 32) {
        part("head", 0, -13, 0) {
            box(0, 0, -4, -8, -4, 8, 8, 8)
            part("hat") { box(0, 16, -4, -8, -4, 8, 8, 8, -0.5f) }
        }
        part("body", 0, -14, 0) { box(32, 16, -4, 0, -2, 8, 12, 4) }
        part("right_arm", -5, -12, 0) { box(56, 0, -1, -2, -1, 2, 30, 2) }
        part("left_arm", 5, -12, 0) { box(56, 0, -1, -2, -1, 2, 30, 2, mirror = true) }
        part("right_leg", -2, -5, 0) { box(56, 0, -1, 0, -1, 2, 30, 2) }
        part("left_leg", 2, -5, 0) { box(56, 0, -1, 0, -1, 2, 30, 2, mirror = true) }
    }

    private fun EntityMesh.PartBuilder.villagerBody() {
        part("body") {
            box(16, 20, -4, 0, -3, 8, 12, 6)
            part("jacket") { box(0, 38, -4, 0, -3, 8, 20, 6, 0.5f) }
        }
        part("arms", 0, 3, -1, pitch = -0.75f) {
            box(44, 22, -8, -2, -2, 4, 8, 4)
            box(44, 22, 4, -2, -2, 4, 8, 4, mirror = true)
            box(40, 38, -4, 2, -2, 8, 4, 4)
        }
        part("right_leg", -2, 12, 0) { box(0, 22, -2, 0, -2, 4, 12, 4) }
        part("left_leg", 2, 12, 0) { box(0, 22, -2, 0, -2, 4, 12, 4, mirror = true) }
    }

    /** Behavior 49: the adult villager and wandering trader mesh at mesh scale 0.9375. */
    fun villager(): BlockEntityModel = EntityMesh.mesh(64, 64, scale = 0.9375f) {
        part("head") {
            box(0, 0, -4, -10, -4, 8, 10, 8)
            part("hat") {
                box(32, 0, -4, -10, -4, 8, 10, 8, 0.51f)
                part("brim", pitch = -PI_F / 2.0f) { box(30, 47, -8, -8, -6, 16, 16, 1) }
            }
            part("nose", 0, -2, 0) { box(24, 0, -1, -1, -6, 2, 4, 2) }
        }
        villagerBody()
    }

    /** Behavior 49: the baby villager mesh. */
    fun babyVillager(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("head", 0, 16, 0) {
            box(0, 0, -4, -8, -3.5f, 8, 8, 7)
            part("hat", 0, -4, 0) { box(0, 30, -4, -4, -3.5f, 8, 8, 7, 0.3f) }
            part("hat_rim", 0, -4.5f, 0) { box(0, 45, -7, -0.5f, -6, 14, 1, 12) }
            part("nose", 0, -2, -4) { box(23, 0, -1, 0, -0.5f, 2, 2, 1) }
        }
        part("body", 0, 18.75f, 0) { box(0, 15, -2, -2.75f, -1.5f, 4, 5, 3) }
        part("robe", 0.5f, 24, 0) { box(16, 21, -2.5f, -8, -1.5f, 4, 6, 3, 0.2f) }
        part("arms", 0, 17.5f, 0) {
            part("hands", -3, 1.4025f, -0.9599f, pitch = -1.0472f) {
                box(36, 15, -1, -2.4925f, -1.8401f, 2, 4, 2)
                box(16, 15, 5, -2.4925f, -1.8401f, 2, 4, 2)
            }
            part("middle_arm", 0, 0.9024f, -1.8175f, pitch = -1.0472f) { box(24, 17, -2, -0.9924f, -0.9825f, 4, 2, 2) }
        }
        part("right_leg", -1, 21.5f, 0) { box(8, 23, -1, -0.5f, -1, 2, 3, 2) }
        part("left_leg", 1, 21.5f, 0) { box(0, 23, -1, -0.5f, -1, 2, 3, 2) }
    }

    /** Behaviors 49 and 58: the no-hat model, every cube of the head and its descendants removed (the parts remain). */
    fun noHat(mesh: BlockEntityModel): BlockEntityModel = mesh.replace("head") { it.stripped() }

    private fun ModelPart.stripped(): ModelPart = copy(cubes = emptyList(), children = children.mapValues { it.value.stripped() })

    /** Behavior 102: the witch mesh at texture size 64 by 128 and mesh scale 0.9375. */
    fun witch(): BlockEntityModel = EntityMesh.mesh(64, 128, scale = 0.9375f) {
        part("head") {
            box(0, 0, -4, -10, -4, 8, 10, 8)
            part("hat", -5, -10.03125f, -5) {
                box(0, 64, 0, 0, 0, 10, 2, 10)
                part("brim", pitch = -PI_F / 2.0f) { box(30, 47, -8, -8, -6, 16, 16, 1) }
                part("hat2", 1.75f, -4, 2, pitch = -0.05235988f, roll = 0.02617994f) {
                    box(0, 76, 0, 0, 0, 7, 4, 7)
                    part("hat3", 1.75f, -4, 2, pitch = -0.10471976f, roll = 0.05235988f) {
                        box(0, 87, 0, 0, 0, 4, 4, 4)
                        part("hat4", 1.75f, -2, 2, pitch = -PI_F / 15.0f, roll = 0.10471976f) { box(0, 95, 0, 0, 0, 1, 2, 1, 0.25f) }
                    }
                }
            }
            part("nose", 0, -2, 0) {
                box(24, 0, -1, -1, -6, 2, 4, 2)
                part("mole", 0, -2, 0) { box(0, 0, 0, 3, -6.75f, 1, 1, 1, -0.25f) }
            }
        }
        villagerBody()
    }

    /** Behavior 52: the illager mesh at mesh scale 0.9375. */
    fun illager(): BlockEntityModel = EntityMesh.mesh(64, 64, scale = 0.9375f) {
        part("head") {
            box(0, 0, -4, -10, -4, 8, 10, 8)
            part("hat") { box(32, 0, -4, -10, -4, 8, 12, 8, 0.45f) }
            part("nose", 0, -2, 0) { box(24, 0, -1, -1, -6, 2, 4, 2) }
        }
        part("body") {
            box(16, 20, -4, 0, -3, 8, 12, 6)
            box(0, 38, -4, 0, -3, 8, 20, 6, 0.5f)
        }
        part("arms", 0, 3, -1, pitch = -0.75f) {
            box(44, 22, -8, -2, -2, 4, 8, 4)
            box(40, 38, -4, 2, -2, 8, 4, 4)
            part("left_shoulder") { box(44, 22, 4, -2, -2, 4, 8, 4, mirror = true) }
        }
        part("right_leg", -2, 12, 0) { box(0, 22, -2, 0, -2, 4, 12, 4) }
        part("left_leg", 2, 12, 0) { box(0, 22, -2, 0, -2, 4, 12, 4, mirror = true) }
        part("right_arm", -5, 2, 0) { box(40, 46, -3, -2, -2, 4, 12, 4) }
        part("left_arm", 5, 2, 0) { box(40, 46, -1, -2, -2, 4, 12, 4, mirror = true) }
    }

    /** Behavior 55: the adult piglin, piglin brute and adult zombified piglin mesh (wide player limbs with overlays). */
    fun piglin(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("head") {
            box(0, 0, -5, -8, -4, 10, 8, 8)
            box(31, 1, -2, -4, -5, 4, 4, 1)
            box(2, 4, 2, -2, -5, 1, 2, 1)
            box(2, 0, -3, -2, -5, 1, 2, 1)
            part("left_ear", 4.5f, -6, 0, roll = -PI_F / 6.0f) { box(51, 6, 0, 0, -2, 1, 5, 4) }
            part("right_ear", -4.5f, -6, 0, roll = PI_F / 6.0f) { box(39, 6, -1, 0, -2, 1, 5, 4) }
            part("hat")
        }
        part("body") {
            box(16, 16, -4, 0, -2, 8, 12, 4)
            part("jacket") { box(16, 32, -4, 0, -2, 8, 12, 4, 0.25f) }
        }
        part("right_arm", -5, 2, 0) {
            box(40, 16, -3, -2, -2, 4, 12, 4)
            part("right_sleeve") { box(40, 32, -3, -2, -2, 4, 12, 4, 0.25f) }
        }
        part("left_arm", 5, 2, 0) {
            box(32, 48, -1, -2, -2, 4, 12, 4)
            part("left_sleeve") { box(48, 48, -1, -2, -2, 4, 12, 4, 0.25f) }
        }
        part("right_leg", -1.9f, 12, 0) {
            box(0, 16, -2, 0, -2, 4, 12, 4)
            part("right_pants") { box(0, 32, -2, 0, -2, 4, 12, 4, 0.25f) }
        }
        part("left_leg", 1.9f, 12, 0) {
            box(16, 48, -2, 0, -2, 4, 12, 4)
            part("left_pants") { box(0, 48, -2, 0, -2, 4, 12, 4, 0.25f) }
        }
    }

    /** Behavior 129: the baby piglin and baby zombified piglin mesh. */
    fun babyPiglin(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("body", 0, 18, -0.5f) { box(0, 13, -3, -3, -1, 6, 5, 3) }
        part("head", 0, 15, 0) {
            box(21, 30, -1.5f, -3, -4.5f, 3, 3, 1)
            box(0, 0, -4.5f, -6, -3.5f, 9, 6, 7)
            part("left_ear", 4.2f, -4, 0) {
                part("left_ear_flap", 1, 1.75f, 0, roll = -0.6109f) { box(0, 21, -0.5f, -3, -2, 1, 6, 4) }
            }
            part("right_ear", -4.2f, -4, 0) {
                part("right_ear_flap", -1, 1.75f, 0, roll = 0.6109f) { box(18, 13, -0.5f, -3, -2, 1, 6, 4) }
            }
            part("hat")
        }
        part("left_arm", 4, 15, 0) { box(28, 13, -1, 0, -1.5f, 2, 5, 3) }
        part("right_arm", -4, 15, 0) { box(10, 30, -1, 0, -1.5f, 2, 5, 3) }
        part("right_leg", -1.5f, 20, 0) { box(22, 23, -1.5f, 0, -1.5f, 3, 4, 3) }
        part("left_leg", 1.5f, 20, 0) { box(10, 23, -1.5f, 0, -1.5f, 3, 4, 3) }
    }

    /** Behavior 57: the armor stand mesh. */
    fun armorStand(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("head", 0, 1, 0) {
            box(0, 0, -1, -7, -1, 2, 7, 2)
            part("hat")
        }
        part("body") { box(0, 26, -6, 0, -1.5f, 12, 3, 3) }
        part("right_arm", -5, 2, 0) { box(24, 0, -2, -2, -1, 2, 12, 2) }
        part("left_arm", 5, 2, 0) { box(32, 16, 0, -2, -1, 2, 12, 2, mirror = true) }
        part("right_leg", -1.9f, 12, 0) { box(8, 0, -1, 0, -1, 2, 11, 2) }
        part("left_leg", 1.9f, 12, 0) { box(40, 16, -1, 0, -1, 2, 11, 2, mirror = true) }
        part("right_body_stick") { box(16, 0, -3, 3, -1, 2, 7, 2) }
        part("left_body_stick") { box(48, 16, 1, 3, -1, 2, 7, 2) }
        part("shoulder_stick") { box(0, 48, -4, 10, -1, 8, 2, 2) }
        part("base_plate", 0, 12, 0) { box(0, 32, -6, 11, -6, 12, 1, 12) }
    }

    /** Behavior 57: the small armor stand transform; [headCubes] narrows the head part's own cubes (body model only). */
    fun small(mesh: BlockEntityModel, headCubes: Boolean = true): BlockEntityModel {
        val root = mesh.parts[EntityMesh.ROOT]!!
        val children = root.children.mapValues { (name, part) ->
            val head = name == "head"
            val factor = if (head) 0.75f else 0.5f
            val pivot = Vec3f(part.pivot.x, part.pivot.y + if (head) 16.0f else 24.0f, part.pivot.z) * factor
            val cubes = if (head && headCubes) part.cubes.map { it.copy(inflateAxes = Vec3f(-1.0f / 3.0f, 0.0f, -1.0f / 3.0f)) } else part.cubes
            part.copy(pivot = pivot, scale = part.scale * factor, cubes = cubes)
        }
        return BlockEntityModel(mapOf(EntityMesh.ROOT to root.copy(children = children)))
    }

    /** Behavior 58: the adult zombie villager mesh. */
    fun zombieVillager(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("head") {
            box(0, 0, -4, -10, -4, 8, 10, 8)
            box(24, 0, -1, -3, -6, 2, 4, 2)
            part("hat") {
                box(32, 0, -4, -10, -4, 8, 10, 8, 0.5f)
                part("hat_rim", pitch = -PI_F / 2.0f) { box(30, 47, -8, -8, -6, 16, 16, 1) }
            }
        }
        part("body") {
            box(16, 20, -4, 0, -3, 8, 12, 6)
            box(0, 38, -4, 0, -3, 8, 20, 6, 0.05f)
        }
        part("right_arm", -5, 2, 0) { box(44, 22, -3, -2, -2, 4, 12, 4) }
        part("left_arm", 5, 2, 0) { box(44, 22, -1, -2, -2, 4, 12, 4, mirror = true) }
        part("right_leg", -2, 12, 0) { box(0, 22, -2, 0, -2, 4, 12, 4) }
        part("left_leg", 2, 12, 0) { box(0, 22, -2, 0, -2, 4, 12, 4, mirror = true) }
    }

    /** Behavior 128: the baby zombie villager mesh. */
    fun babyZombieVillager(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("body", 0, 18.75f, 0) {
            box(0, 15, -2, -2.75f, -1.5f, 4, 5, 3)
            box(16, 22, -2, -2.75f, -1.5f, 4, 6, 3, 0.1f)
        }
        part("head", 0, 16, 0) {
            box(0, 0, -4, -8, -3.5f, 8, 8, 7)
            part("hat", 0, -4, 0) { box(0, 31, -4, -4, -3.5f, 8, 8, 7, 0.3f) }
            part("hat_rim", 0, -4.5f, 0) { box(0, 46, -7, -0.5f, -6, 14, 1, 12) }
            part("nose", 0, -1, -4) { box(23, 0, -1, -1, -0.5f, 2, 2, 1) }
        }
        part("right_arm", -3, 15.5f, 0) { box(24, 15, -1, -0.5f, -1, 2, 5, 2) }
        part("left_arm", 3, 15.5f, 0) { box(16, 15, -1, -0.5f, -1, 2, 5, 2) }
        part("right_leg", -1, 21.5f, 0) { box(8, 23, -1, -0.5f, -1, 2, 3, 2) }
        part("left_leg", 1, 21.5f, 0) { box(0, 23, -1, -0.5f, -1, 2, 3, 2) }
    }

}
