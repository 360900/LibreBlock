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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.ambient.Bat
import org.libreblock.data.entities.entities.animal.Axolotl
import org.libreblock.data.entities.entities.animal.Bee
import org.libreblock.data.entities.entities.animal.Frog
import org.libreblock.data.entities.entities.animal.Parrot
import org.libreblock.data.entities.entities.animal.Turtle
import org.libreblock.data.entities.entities.animal.water.Dolphin
import org.libreblock.data.entities.entities.animal.water.GlowSquid
import org.libreblock.data.entities.entities.animal.water.Squid
import org.libreblock.data.entities.entities.animal.water.Tadpole
import org.libreblock.data.entities.entities.monster.Allay
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.AnimationState
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.living.creature.CreatureAnimation.AxolotlMode
import org.libreblock.gui.rendering.entities.renderer.living.creature.CreatureAnimation.ParrotPose
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HeldItems
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.AgedSkin
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.PoseCache

private const val MOVING = 1.0E-5f

/** Behaviors 75, 98 and 109: bat renderer with the state-driven flying and resting tables. */
class BatRenderer(renderer: EntitiesRenderer, entity: Bat) : LivingModelRenderer<Bat>(renderer, entity) {
    private val pose = ModelPose(MODEL.mesh)
    private val flying = AnimationState()
    private val resting = AnimationState()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val hanging = entity.isHanging
        resting.animateWhen(hanging, state.age)
        flying.animateWhen(!hanging, state.age)
        pose.reset()
        CreatureAnimation.bat(pose, state.headYaw, state.age, flying, resting)
        submitBase(MODEL.name, MODEL.mesh, pose, base)
    }

    companion object {
        const val SHADOW = 0.25f
        val MODEL = Textured("bat", CreatureMeshes.bat(), "bat/bat")
        val FACTORY = Factory<Bat>(Bat.identifier, { listOf(MODEL) }) { r, e -> BatRenderer(r, e) }
    }
}

/** Behaviors 75 and 110: bee renderer (angry, then nectar texture; stinger part; roll amount is not tracked and stays 0). */
class BeeRenderer(renderer: EntitiesRenderer, entity: Bee) : LivingModelRenderer<Bee>(renderer, entity) {
    private val poses = PoseCache()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val angry = entity.isAngry(entity.session.world.time.age)
        val skin = when {
            angry && entity.hasNectar -> ANGRY_NECTAR
            angry -> ANGRY
            entity.hasNectar -> NECTAR
            else -> NORMAL
        }
        val model = skin[state.baby]
        val pose = poses[model]
        CreatureAnimation.bee(pose, state.baby, state.age, entity.physics.onGround, angry, entity.hasStung, 0.0f)
        submitBase(model.name, model.mesh, pose, base)
    }

    companion object {
        const val SHADOW = 0.4f
        private val ADULT = CreatureMeshes.bee()
        private val BABY = CreatureMeshes.babyBee()
        private fun skin(name: String) = AgedSkin(Textured("bee", ADULT, "bee/$name"), Textured("baby_bee", BABY, "bee/${name}_baby"))
        val NORMAL = skin("bee")
        val NECTAR = skin("bee_nectar")
        val ANGRY = skin("bee_angry")
        val ANGRY_NECTAR = skin("bee_angry_nectar")
        val FACTORY = Factory<Bee>(Bee.identifier, { NORMAL.models + NECTAR.models + ANGRY.models + ANGRY_NECTAR.models }) { r, e -> BeeRenderer(r, e) }
    }
}

/** Behaviors 75 and 111: allay renderer (block light 15, translucent); holding progress is 1 while the main hand holds an item, spinning is not tracked. */
class AllayRenderer(renderer: EntitiesRenderer, entity: Allay) : LivingModelRenderer<Allay>(renderer, entity) {
    private val pose = ModelPose(MODEL.mesh)
    private val held = HeldItems.Layer(this)

    override fun submit(state: LivingRenderState, base: MMat4f) {
        pose.reset()
        val holding = if (entity.equipment[EquipmentSlots.MAIN_HAND] != null) 1.0f else 0.0f
        CreatureAnimation.allay(pose, state.headYaw, state.headPitch, state.walkSpeed, state.walkPosition, state.age, entity.isDancing, false, 0.0f, holding)
        submitBase(MODEL.name, MODEL.mesh, pose, base, translucent = true, light = LightLevel(15, state.light.sky))
        held.submit(entity, state.mainArm, base, state.baby) { matrix, _ -> HeldItems.allay(matrix, pose) }
    }

    companion object {
        const val SHADOW = 0.4f
        val MODEL = Textured("allay", CreatureMeshes.allay(), "allay/allay")
        val FACTORY = Factory<Allay>(Allay.identifier, { listOf(MODEL) }) { r, e -> AllayRenderer(r, e) }
    }
}

/** Behaviors 98 and 114: parrot renderer; the flap angle is not tracked and stays 0. */
class ParrotRenderer(renderer: EntitiesRenderer, entity: Parrot) : LivingModelRenderer<Parrot>(renderer, entity) {
    private val pose = ModelPose(MESH)

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val parrotPose = when {
            entity.jukeboxPlaying -> ParrotPose.PARTY
            entity.isSitting -> ParrotPose.SITTING
            !entity.physics.onGround -> ParrotPose.FLYING
            else -> ParrotPose.STANDING
        }
        pose.reset()
        CreatureAnimation.parrot(pose, parrotPose, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, state.age, 0.0f)
        val model = VARIANTS[entity.variant] ?: VARIANTS.getValue(Parrot.ParrotVariants.RED_BLUE)
        submitBase(model.name, model.mesh, pose, base)
    }

    companion object {
        const val SHADOW = 0.3f
        val MESH = CreatureMeshes.parrot()
        val VARIANTS = Parrot.ParrotVariants.entries.associateWith { Textured("parrot", MESH, "parrot/parrot_${it.name.lowercase()}") }
        val FACTORY = Factory<Parrot>(Parrot.identifier, { VARIANTS.values }) { r, e -> ParrotRenderer(r, e) }
    }
}

/**
 * Behaviors 76, 115 and 139: squid and glow squid renderer. The client simulation of the tentacle angle and body
 * pitch and roll is not specified, so they stay 0.
 */
class SquidRenderer<E : Squid>(renderer: EntitiesRenderer, entity: E, private val skin: AgedSkin) : LivingModelRenderer<E>(renderer, entity) {
    private val poses = PoseCache()
    var tentacleAngle = 0.0f
    var bodyPitch = 0.0f
    var bodyRoll = 0.0f

    override fun rotations(matrix: MMat4f, placement: EntityRenderLogic.Placement) {
        matrix.translateAssign(Vec3f(0.0f, if (state.baby) 0.25f else 0.5f, 0.0f))
        matrix.rotateYAssign(rad(180.0f - placement.bodyRotation))
        matrix.rotateXAssign(rad(bodyPitch))
        matrix.rotateYAssign(rad(bodyRoll))
        matrix.translateAssign(Vec3f(0.0f, if (state.baby) -0.6f else -1.2f, 0.0f))
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = skin[state.baby]
        val pose = poses[model]
        CreatureAnimation.squid(pose, tentacleAngle)
        val entity = entity
        val light = if (entity is GlowSquid) LightLevel(CreatureAnimation.glowBlockLight(entity.darkTicksRemaining, state.light.block), state.light.sky) else state.light
        submitBase(model.name, model.mesh, pose, base, light = light)
    }

    companion object {
        const val SHADOW = 0.7f
        private val ADULT = CreatureMeshes.squid(false)
        private val BABY = CreatureMeshes.squid(true)
        val SQUID_SKIN = AgedSkin(Textured("squid", ADULT, "squid/squid"), Textured("baby_squid", BABY, "squid/squid_baby"))
        val GLOW_SKIN = AgedSkin(Textured("squid", ADULT, "squid/glow_squid"), Textured("baby_squid", BABY, "squid/glow_squid_baby"))
        val SQUID = Factory<Squid>(Squid.identifier, { SQUID_SKIN.models }) { r, e -> SquidRenderer(r, e, SQUID_SKIN) }
        val GLOW_SQUID = Factory<GlowSquid>(GlowSquid.identifier, { GLOW_SKIN.models }) { r, e -> SquidRenderer(r, e, GLOW_SKIN) }
    }
}

/** Behaviors 76 and 116: dolphin renderer; the carrying-item layer is not drawn. */
class DolphinRenderer(renderer: EntitiesRenderer, entity: Dolphin) : LivingModelRenderer<Dolphin>(renderer, entity) {
    private val poses = PoseCache()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = SKIN[state.baby]
        val pose = poses[model]
        val velocity = entity.physics.velocity
        CreatureAnimation.dolphin(pose, state.headYaw, state.headPitch, state.age, isMoving(velocity.x, velocity.z))
        submitBase(model.name, model.mesh, pose, base)
    }

    companion object {
        const val SHADOW = 0.7f
        val SKIN = AgedSkin(Textured("dolphin", CreatureMeshes.dolphin(), "dolphin/dolphin"), Textured("baby_dolphin", CreatureMeshes.babyDolphin(), "dolphin/dolphin_baby"))
        val FACTORY = Factory<Dolphin>(Dolphin.identifier, { SKIN.models }) { r, e -> DolphinRenderer(r, e) }

        /** A dolphin moves when its horizontal velocity squared exceeds 0.0000001. */
        fun isMoving(x: Double, z: Double) = x * x + z * z > 1.0E-7
    }
}

/** Behaviors 4, 76 and 117: turtle renderer with the egg belly and land/water leg animation. */
class TurtleRenderer(renderer: EntitiesRenderer, entity: Turtle) : LivingModelRenderer<Turtle>(renderer, entity) {
    private val poses = PoseCache()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = SKIN[state.baby]
        val pose = poses[model]
        val onLand = !entity.physics.inWater && entity.physics.onGround
        CreatureAnimation.turtle(pose, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, onLand, entity.isLayingEgg, if (state.baby) null else entity.hasEgg)
        submitBase(model.name, model.mesh, pose, base)
    }

    companion object {
        const val SHADOW = 0.7f
        const val BABY_SHADOW = 0.83f
        val SKIN = AgedSkin(Textured("turtle", CreatureMeshes.turtle(), "turtle/turtle"), Textured("baby_turtle", CreatureMeshes.babyTurtle(), "turtle/turtle_baby"))
        val FACTORY = Factory<Turtle>(Turtle.identifier, { SKIN.models }) { r, e -> TurtleRenderer(r, e) }

        fun shadowRadius(livingScale: Float, ageScale: Float, baby: Boolean) = EntityRenderLogic.shadowRadius(SHADOW, livingScale, ageScale, if (baby) BABY_SHADOW else 1.0f)
    }
}

/** Behaviors 78 and 143: tadpole renderer. */
class TadpoleRenderer(renderer: EntitiesRenderer, entity: Tadpole) : LivingModelRenderer<Tadpole>(renderer, entity) {
    private val pose = ModelPose(MODEL.mesh)

    override fun submit(state: LivingRenderState, base: MMat4f) {
        pose.reset()
        CreatureAnimation.tadpole(pose, state.age, entity.physics.inWater)
        submitBase(MODEL.name, MODEL.mesh, pose, base)
    }

    companion object {
        const val SHADOW = 0.14f
        val MODEL = Textured("tadpole", CreatureMeshes.tadpole(), "tadpole/tadpole")
        val FACTORY = Factory<Tadpole>(Tadpole.identifier, { listOf(MODEL) }) { r, e -> TadpoleRenderer(r, e) }
    }
}

/** Behaviors 78 and 121: frog renderer; jump, croak and tongue follow the pose, idle water runs while in water and not moving. */
class FrogRenderer(renderer: EntitiesRenderer, entity: Frog) : LivingModelRenderer<Frog>(renderer, entity) {
    private val pose = ModelPose(MESH)
    private val states = CreatureAnimation.FrogStates()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val current = entity.pose
        val inWater = entity.physics.inWater
        states.jump.animateWhen(current == Poses.LONG_JUMPING, state.age)
        states.croak.animateWhen(current == Poses.CROAKING, state.age)
        states.tongue.animateWhen(current == Poses.USING_TONGUE, state.age)
        states.idleWater.animateWhen(inWater && state.walkSpeed <= MOVING, state.age)
        pose.reset()
        CreatureAnimation.frog(pose, states, state.age, state.walkPosition, state.walkSpeed, inWater)
        val model = VARIANTS[entity.variant?.identifier?.path] ?: VARIANTS.getValue("temperate")
        submitBase(model.name, model.mesh, pose, base)
    }

    companion object {
        const val SHADOW = 0.3f
        val MESH = CreatureMeshes.frog()
        val VARIANTS = listOf("temperate", "warm", "cold").associateWith { Textured("frog", MESH, "frog/frog_$it") }
        val FACTORY = Factory<Frog>(Frog.identifier, { VARIANTS.values }) { r, e -> FrogRenderer(r, e) }
    }
}

/** Behaviors 78, 120 and 152: axolotl renderer with the baby keyframe animations. */
class AxolotlRenderer(renderer: EntitiesRenderer, entity: Axolotl) : LivingModelRenderer<Axolotl>(renderer, entity) {
    private val poses = PoseCache()
    private val states = CreatureAnimation.AxolotlStates()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = SKINS.getValue(entity.variant)[state.baby]
        val pose = poses[model]
        val inWater = entity.physics.inWater
        val onGround = entity.physics.onGround
        val moving = state.walkSpeed > MOVING
        val dead = entity.isPlayingDead
        if (state.baby) {
            val age = state.age
            states.playDead.animateWhen(dead, age)
            states.walk.animateWhen(!dead && moving && onGround, age)
            states.swim.animateWhen(!dead && moving && inWater && !onGround, age)
            states.idleFloor.animateWhen(!dead && !moving && onGround && !inWater, age)
            states.idleWater.animateWhen(!dead && !moving && inWater && !onGround, age)
            states.idleFloorWater.animateWhen(!dead && !moving && inWater && onGround, age)
            CreatureAnimation.babyAxolotl(pose, states, age, state.walkPosition, state.walkSpeed, inWater)
        } else {
            val mode = when {
                dead -> AxolotlMode.PLAY_DEAD
                inWater && moving -> AxolotlMode.SWIM
                inWater -> AxolotlMode.HOVER
                onGround && moving -> AxolotlMode.CRAWL
                else -> AxolotlMode.LAY_STILL
            }
            CreatureAnimation.axolotl(pose, mode, state.headPitch, state.age)
        }
        submitBase(model.name, model.mesh, pose, base)
    }

    companion object {
        const val SHADOW = 0.5f
        private val ADULT = CreatureMeshes.axolotl()
        private val BABY = CreatureMeshes.babyAxolotl()
        val SKINS = Axolotl.AxolotlVariants.entries.associateWith {
            val name = it.name.lowercase()
            AgedSkin(Textured("axolotl", ADULT, "axolotl/axolotl_$name"), Textured("baby_axolotl", BABY, "axolotl/axolotl_${name}_baby"))
        }
        val FACTORY = Factory<Axolotl>(Axolotl.identifier, { SKINS.values.flatMap { it.models } }) { r, e -> AxolotlRenderer(r, e) }
    }
}
