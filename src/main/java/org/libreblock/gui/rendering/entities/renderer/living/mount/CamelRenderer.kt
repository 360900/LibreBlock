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

import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment.submit
import de.bixilon.kmath.mat.mat4.f.MMat4f
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.entities.animal.horse.Camel
import org.libreblock.data.entities.entities.animal.horse.CamelHusk
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.AnimationState
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.KeyframeAnimation
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.AgedSkin
import kotlin.math.abs

/** Code meshes of rendering/entity-models behavior 122: adult camel, baby camel and the camel saddle model. */
object CamelMeshes {

    /** The adult camel; [saddle] adds the saddle, bridle and reins parts of the saddle model. */
    fun adult(saddle: Boolean = false) = EntityMesh.mesh(128, 128) {
        part("body", 0, 4, 9.5f) {
            box(0, 25, -7.5f, -12, -23.5f, 15, 12, 27)
            part("hump", 0, -12, -10) { box(74, 0, -4.5f, -5, -5.5f, 9, 5, 11) }
            part("tail", 0, -9, 3.5f) { box(122, 0, -1.5f, 0, 0, 3, 14, 0) }
            part("head", 0, -3, -19.5f) {
                box(60, 24, -3.5f, -7, -15, 7, 8, 19)
                box(21, 0, -3.5f, -21, -15, 7, 14, 7)
                box(50, 0, -2.5f, -21, -21, 5, 5, 6)
                part("left_ear", 2.5f, -21, -9.5f) { box(45, 0, -0.5f, 0.5f, -1, 3, 1, 2) }
                part("right_ear", -2.5f, -21, -9.5f) { box(67, 0, -2.5f, 0.5f, -1, 3, 1, 2) }
                if (saddle) {
                    part("bridle") {
                        box(60, 87, -3.5f, -7, -15, 7, 8, 19, inflate = 0.05f)
                        box(21, 64, -3.5f, -21, -15, 7, 14, 7, inflate = 0.05f)
                        box(50, 64, -2.5f, -21, -21, 5, 5, 6, inflate = 0.05f)
                        box(74, 70, 2.5f, -19, -18, 1, 2, 2)
                        box(74, 70, -3.5f, -19, -18, 1, 2, 2, mirror = true)
                    }
                    part("reins") {
                        box(98, 42, 3.51f, -18, -17, 0, 7, 15)
                        box(84, 57, -3.5f, -18, -2, 7, 7, 0)
                        box(98, 42, -3.51f, -18, -17, 0, 7, 15)
                    }
                }
            }
            if (saddle) part("saddle") {
                box(74, 64, -4.5f, -17, -15.5f, 9, 5, 11, inflate = 0.05f)
                box(92, 114, -3.5f, -20, -15.5f, 7, 3, 11, inflate = 0.05f)
                box(0, 89, -7.5f, -12, -23.5f, 15, 12, 27, inflate = 0.05f)
            }
        }
        part("left_hind_leg", 4.9f, 1, 9.5f) { box(58, 16, -2.5f, 2, -2.5f, 5, 21, 5) }
        part("right_hind_leg", -4.9f, 1, 9.5f) { box(94, 16, -2.5f, 2, -2.5f, 5, 21, 5) }
        part("left_front_leg", 4.9f, 1, -10.5f) { box(0, 0, -2.5f, 2, -2.5f, 5, 21, 5) }
        part("right_front_leg", -4.9f, 1, -10.5f) { box(0, 26, -2.5f, 2, -2.5f, 5, 21, 5) }
    }

    fun baby() = EntityMesh.mesh(64, 64) {
        part("body", 0, 7, 0) {
            box(0, 14, -4.5f, -4, -8, 9, 8, 16)
            part("tail", 0, -1.5f, 8.05f) { box(50, 38, -1.5f, -0.5f, 0, 3, 9, 0) }
            part("head", 0, 1, -7.5f) {
                box(20, 0, -2.5f, -3, -7.5f, 5, 5, 7)
                box(0, 0, -2.5f, -12, -7.5f, 5, 9, 5)
                box(0, 14, -2.5f, -12, -10.5f, 5, 4, 3)
                part("right_ear", -2.5f, -11, -4) { box(37, 0, -3, -0.5f, -1, 3, 1, 2) }
                part("left_ear", 2.5f, -11, -4) { box(47, 0, 0, -0.5f, -1, 3, 1, 2) }
            }
        }
        part("right_front_leg", -3, 11.5f, -5.5f) { box(36, 14, -1.5f, -0.5f, -1.5f, 3, 13, 3) }
        part("left_front_leg", 3, 11.5f, -5.5f) { box(48, 14, -1.5f, -0.5f, -1.5f, 3, 13, 3) }
        part("left_hind_leg", 3, 11.5f, 5.5f) { box(12, 38, -1.5f, -0.5f, -1.5f, 3, 13, 3) }
        part("right_hind_leg", -3, 11.5f, 5.5f) { box(0, 38, -1.5f, -0.5f, -1.5f, 3, 13, 3) }
    }
}

/** Behavior 122 and 148: camel head rotation and keyframe animations. */
object CamelAnimation {

    /** The six animations of one camel form. */
    class Set(val walk: KeyframeAnimation, val sit: KeyframeAnimation, val sitPose: KeyframeAnimation, val standUp: KeyframeAnimation, val idle: KeyframeAnimation, val dash: KeyframeAnimation)

    val ADULT = Set(
        KeyframeAnimation.parse(1.5f, true, CamelKeyframes.WALK),
        KeyframeAnimation.parse(2.0f, false, CamelKeyframes.SIT),
        KeyframeAnimation.parse(1.0f, false, CamelKeyframes.SIT_POSE),
        KeyframeAnimation.parse(2.6f, false, CamelKeyframes.STAND_UP),
        KeyframeAnimation.parse(4.0f, false, CamelKeyframes.IDLE),
        KeyframeAnimation.parse(0.5f, true, CamelKeyframes.DASH),
    )
    val BABY = Set(
        KeyframeAnimation.parse(1.5f, true, CamelKeyframes.BABY_WALK),
        KeyframeAnimation.parse(2.0f, true, CamelKeyframes.BABY_SIT),
        KeyframeAnimation.parse(0.0f, true, CamelKeyframes.BABY_SIT_POSE),
        KeyframeAnimation.parse(2.6f, true, CamelKeyframes.BABY_STAND_UP),
        KeyframeAnimation.parse(4.0f, true, CamelKeyframes.BABY_IDLE),
        KeyframeAnimation.parse(0.5f, true, CamelKeyframes.BABY_DASH),
    )

    /** The animation states of one camel. */
    class States {
        val sit = AnimationState()
        val sitPose = AnimationState()
        val standUp = AnimationState()
        val idle = AnimationState()
        val dash = AnimationState()
    }

    /** Head yaw and pitch in degrees: yaw clamped to ±30, pitch to −25..45, then raised by 45 c / 55 up to 70 while the jump cooldown [cooldown] is above 0. */
    fun head(headYaw: Float, headPitch: Float, cooldown: Float): Pair<Float, Float> {
        val yaw = headYaw.coerceIn(-30.0f, 30.0f)
        var pitch = headPitch.coerceIn(-25.0f, 45.0f)
        if (cooldown > 0.0f) pitch = (pitch + 45.0f * cooldown / 55.0f).coerceIn(-25.0f, 70.0f)
        return Pair(yaw, pitch)
    }

    fun animate(pose: ModelPose, baby: Boolean, headYaw: Float, headPitch: Float, cooldown: Float, position: Float, speed: Float, age: Float, states: States) {
        val (yaw, pitch) = head(headYaw, headPitch, cooldown)
        val head = pose["head"]
        head.yaw = rad(yaw)
        head.pitch = rad(pitch)
        val set = if (baby) BABY else ADULT
        set.walk.walk(pose, position, speed, 2.0f, 2.5f)
        set.sit.apply(pose, states.sit, age)
        set.sitPose.apply(pose, states.sitPose, age)
        set.standUp.apply(pose, states.standUp, age)
        set.idle.apply(pose, states.idle, age)
        set.dash.apply(pose, states.dash, age)
    }

    /** Pose time in ticks from the last pose change metadata: game time minus its absolute value. */
    fun poseTime(gameTime: Long, lastPoseTick: Long) = gameTime - abs(lastPoseTick)

    fun inTransition(sitting: Boolean, poseTime: Long) = poseTime < if (sitting) 40 else 52
}

/**
 * Behaviors 99, 122 and 148: camel and camel husk. The sit, sit pose and stand up states follow the last pose change metadata, started
 * at the pose change; dash follows the dashing flag. The idle state has no trigger in the spec and the jump cooldown is not tracked, so both stay off.
 */
class CamelRenderer<E : Camel>(renderer: EntitiesRenderer, entity: E, private val type: Type) : LivingModelRenderer<E>(renderer, entity) {
    private val adult = ModelPose(type.skin.adult.mesh)
    private val baby = ModelPose(type.skin.baby.mesh)
    private val saddle = ModelPose(SADDLE_MESH)
    private val states = CamelAnimation.States()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        updateStates(state)
        val model = type.skin[state.baby]
        val pose = if (state.baby) baby else adult
        animate(pose, state)
        submitBase(model.name, model.mesh, pose, base)
        if (state.baby) return
        val draws = MountEquipment.draws(entity.equipment[EquipmentSlots.SADDLE], type.saddle, entity.session.registries)
        if (draws.isEmpty()) return
        animate(saddle, state)
        saddle["reins"].visible = entity.attachment.passengers.isNotEmpty()
        for (draw in draws) submit(draw, SADDLE_MESH, saddle, base)
    }

    private fun updateStates(state: LivingRenderState) {
        val last = entity.lastPoseTick
        val sitting = last < 0
        val time = CamelAnimation.poseTime(entity.session.world.time.age, last)
        val transition = CamelAnimation.inTransition(sitting, time)
        val start = state.age - (time + state.partial)
        start(states.sit, sitting && transition, start)
        start(states.sitPose, sitting && !transition, start)
        start(states.standUp, !sitting && transition, start)
        states.dash.animateWhen(entity.dashing, state.age)
    }

    private fun start(animation: AnimationState, running: Boolean, start: Float) {
        if (!running) animation.stop() else if (!animation.started) animation.start(start)
    }

    private fun animate(pose: ModelPose, state: LivingRenderState) {
        pose.reset()
        CamelAnimation.animate(pose, state.baby, state.headYaw, state.headPitch, 0.0f, state.walkPosition, state.walkSpeed, state.age, states)
    }

    /** One camel type: adult and baby textures and the saddle layer use. */
    class Type(val skin: AgedSkin, val saddle: MountEquipment.Use)

    companion object {
        const val SHADOW = 0.7f
        val ADULT_MESH = CamelMeshes.adult()
        val BABY_MESH = CamelMeshes.baby()
        val SADDLE_MESH: BlockEntityModel = CamelMeshes.adult(saddle = true)
        val CAMEL_TYPE = Type(AgedSkin(Textured("camel", ADULT_MESH, "camel/camel"), Textured("baby_camel", BABY_MESH, "camel/camel_baby")), MountEquipment.Use("camel_saddle", "camel_saddle", SADDLE_MESH))

        /** The camel husk has no baby form: its baby slot is the adult model too. */
        val HUSK_TYPE = Textured("camel", ADULT_MESH, "camel/camel_husk").let { Type(AgedSkin(it, it), MountEquipment.Use("camel_husk_saddle", "camel_saddle", SADDLE_MESH)) }

        val CAMEL = MountFactory<Camel>(Camel.identifier, { CAMEL_TYPE.skin.models }, { listOf(CAMEL_TYPE.saddle) }) { r, e -> CamelRenderer(r, e, CAMEL_TYPE) }
        val CAMEL_HUSK = MountFactory<CamelHusk>(CamelHusk.identifier, { listOf(HUSK_TYPE.skin.adult) }, { listOf(HUSK_TYPE.saddle) }) { r, e -> CamelRenderer(r, e, HUSK_TYPE) }
    }
}
