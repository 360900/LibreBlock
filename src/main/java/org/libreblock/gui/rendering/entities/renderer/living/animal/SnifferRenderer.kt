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

package org.libreblock.gui.rendering.entities.renderer.living.animal

import de.bixilon.kmath.mat.mat4.f.MMat4f
import org.libreblock.data.entities.entities.animal.Sniffer
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.AnimationState
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.KeyframeAnimation
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.AgedSkin
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.PoseCache
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.QuadrupedAnimation

/** Code meshes of rendering/entity-models behavior 108: sniffer and snifflet. */
object SnifferMeshes {
    private val LEGS = listOf("front" to -1, "mid" to 0, "hind" to 1)

    fun adult() = EntityMesh.mesh(192, 192) {
        part("bone", 0, 5, 0) {
            part("body") {
                box(62, 68, -12.5f, -14, -20, 25, 29, 40)
                box(62, 0, -12.5f, -14, -20, 25, 24, 40, inflate = 0.5f)
                box(87, 68, -12.5f, 12, -20, 25, 0, 40)
                part("head", 0, 6.5f, -19.48f) {
                    box(8, 15, -6.5f, -7.5f, -11.5f, 13, 18, 11)
                    box(8, 4, -6.5f, 7.5f, -11.5f, 13, 0, 11)
                    part("left_ear", 6.51f, -7.5f, -4.51f) { box(2, 0, 0, 0, -3, 1, 19, 7) }
                    part("right_ear", -6.51f, -7.5f, -4.51f) { box(48, 0, -1, 0, -3, 1, 19, 7) }
                    part("nose", 0, -4.5f, -11.5f) { box(10, 45, -6.5f, -2, -9, 13, 2, 9) }
                    part("lower_beak", 0, 2.5f, -12.5f) { box(10, 57, -6.5f, -7, -8, 13, 12, 9) }
                }
            }
            for ((index, leg) in LEGS.withIndex()) {
                val (name, z) = leg
                part("right_${name}_leg", -7.5f, 10, z * 15) { box(32, 87 + index * 18, -3.5f, -1, -4, 7, 10, 8) }
                part("left_${name}_leg", 7.5f, 10, z * 15) { box(0, 87 + index * 18, -3.5f, -1, -4, 7, 10, 8) }
            }
        }
    }

    fun baby() = EntityMesh.mesh(128, 128) {
        part("bone", 0, 24, 0) {
            part("body", 6, -3, -9.5f) {
                box(0, 35, -13, -14, -0.5f, 14, 14, 20, inflate = 0.25f)
                box(0, 0, -13, -14, -0.5f, 14, 15, 20)
                box(68, 0, -13, 0, -0.5f, 14, 0, 20)
                part("head", -6, -4.75f, 0) {
                    box(68, 20, -5, -4.25f, -7.5f, 10, 9, 9)
                    box(88, 20, -5, 3.75f, -7.5f, 10, 0, 9)
                    part("left_ear", 5, -4.25f, -1.5f) { box(104, 38, 0, 0, -2, 1, 11, 3) }
                    part("right_ear", -5, -4.25f, -1.5f) { box(96, 38, -1, 0, -2, 1, 11, 3) }
                    part("nose", 0, -1.25f, -9.5f) { box(68, 47, -5, -3, -2, 10, 3, 4) }
                    part("lower_beak", 0, 1.25f, -9.5f) { box(68, 38, -5, -2.5f, -2, 10, 5, 4) }
                }
            }
            for ((index, leg) in LEGS.withIndex()) {
                val (name, z) = leg
                part("right_${name}_leg", -4, -4, z * 7) { box(0, 69 + index * 9, -2, -1, -2, 4, 5, 4) }
                part("left_${name}_leg", 4, -4, z * 7) { box(16, 69 + index * 9, -2, -1, -2, 4, 5, 4) }
            }
        }
    }
}

/** Behaviors 108 and 150: sniffer and snifflet animations. */
object SnifferAnimation {
    private val LEG_PARTS = setOf("right_front_leg", "right_mid_leg", "right_hind_leg", "left_front_leg", "left_mid_leg", "left_hind_leg")

    val BABY_TRANSFORM = KeyframeAnimation.parse(0.0f, false, SnifferKeyframes.BABY_TRANSFORM)
    val SNIFF_SNIFF = KeyframeAnimation.parse(8.0f, true, SnifferKeyframes.SNIFF_SNIFF)
    val LONG_SNIFF = KeyframeAnimation.parse(1.0f, false, SnifferKeyframes.LONG_SNIFF)
    val WALK = KeyframeAnimation.parse(2.0f, true, SnifferKeyframes.WALK)
    val SNIFF_SEARCH = KeyframeAnimation(2.0f, true, WALK.channels.filter { it.part in LEG_PARTS } + KeyframeAnimation.parse(2.0f, true, SnifferKeyframes.SNIFF_SEARCH).channels)
    val DIG = KeyframeAnimation.parse(8.0f, false, SnifferKeyframes.DIG)
    val STAND_UP = KeyframeAnimation.parse(3.0f, false, SnifferKeyframes.STAND_UP)
    val BABY_FALL = KeyframeAnimation.parse(4.0f, false, SnifferKeyframes.BABY_FALL)
    val HAPPY = KeyframeAnimation.parse(2.0f, true, SnifferKeyframes.HAPPY)

    /** The state-driven animations of one sniffer. */
    class States {
        val dig = AnimationState()
        val longSniff = AnimationState()
        val standUp = AnimationState()
        val happy = AnimationState()
        val sniffSniff = AnimationState()

        /** Each state animation runs while the sniffer state metadata selects it. */
        fun update(state: Sniffer.States, age: Float) {
            dig.animateWhen(state == Sniffer.States.DIGGING, age)
            longSniff.animateWhen(state == Sniffer.States.SNIFFING, age)
            standUp.animateWhen(state == Sniffer.States.RISING, age)
            happy.animateWhen(state == Sniffer.States.HAPPY, age)
            sniffSniff.animateWhen(state == Sniffer.States.SCENTING, age)
        }
    }

    /** Head render angles, the baby transform, the walk or sniff search (maximum speed 9, scale factor 100), then the state animations. */
    fun animate(pose: ModelPose, baby: Boolean, searching: Boolean, headYaw: Float, headPitch: Float, position: Float, speed: Float, age: Float, states: States) {
        QuadrupedAnimation.head(pose, headYaw, headPitch)
        if (baby) BABY_TRANSFORM.apply(pose, 0.0f)
        (if (searching) SNIFF_SEARCH else WALK).walk(pose, position, speed, 9.0f, 100.0f)
        DIG.apply(pose, states.dig, age)
        LONG_SNIFF.apply(pose, states.longSniff, age)
        STAND_UP.apply(pose, states.standUp, age)
        HAPPY.apply(pose, states.happy, age)
        SNIFF_SNIFF.apply(pose, states.sniffSniff, age)
    }
}

/** Behavior 108: sniffer and snifflet. The baby fall table has no trigger in the spec and is not played. */
class SnifferRenderer(renderer: EntitiesRenderer, entity: Sniffer) : LivingModelRenderer<Sniffer>(renderer, entity) {
    private val poses = PoseCache()
    private val states = SnifferAnimation.States()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = SKIN[state.baby]
        val pose = poses[model]
        val current = entity.state
        states.update(current, state.age)
        SnifferAnimation.animate(pose, state.baby, current == Sniffer.States.SEARCHING, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, state.age, states)
        submitBase(model.name, model.mesh, pose, base)
    }

    companion object {
        const val SHADOW = 1.1f
        val SKIN = AgedSkin(Textured("sniffer", SnifferMeshes.adult(), "sniffer/sniffer"), Textured("snifflet", SnifferMeshes.baby(), "sniffer/snifflet"))
        val FACTORY = Factory<Sniffer>(Sniffer.identifier, { SKIN.models }) { r, e -> SnifferRenderer(r, e) }
    }
}
