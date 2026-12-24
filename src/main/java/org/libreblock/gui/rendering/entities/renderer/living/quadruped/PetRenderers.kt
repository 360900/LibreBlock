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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import java.util.IdentityHashMap
import kotlin.math.PI
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.animal.Armadillo
import org.libreblock.data.entities.entities.animal.Cat
import org.libreblock.data.entities.entities.animal.Fox
import org.libreblock.data.entities.entities.animal.Goat
import org.libreblock.data.entities.entities.animal.IronGolem
import org.libreblock.data.entities.entities.animal.Ocelot
import org.libreblock.data.entities.entities.animal.Panda
import org.libreblock.data.entities.entities.animal.PolarBear
import org.libreblock.data.entities.entities.animal.Rabbit
import org.libreblock.data.entities.entities.animal.SnowGolem
import org.libreblock.data.entities.entities.animal.Strider
import org.libreblock.data.entities.entities.animal.Wolf
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.feature.block.BlockFeature
import org.libreblock.gui.rendering.entities.feature.block.flashing.FlashingBlockFeature
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.model.code.cos
import org.libreblock.gui.rendering.entities.model.code.sin
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HeldItems
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HumanoidArmor
import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment
import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment.submit
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions

/** Behavior 64 and 134: rabbit renderer. */
class RabbitRenderer(renderer: EntitiesRenderer, entity: Rabbit) : QuadrupedRenderer<Rabbit>(renderer, entity) {
    private val poses = PoseCache()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val skin = if (entity.customName?.message == "Toast") TOAST else VARIANTS[entity.variant] ?: DEFAULT
        val model = skin[state.baby]
        val pose = poses[model]
        PetAnimations.rabbit(pose, state.baby, state.headYaw, state.headPitch, state.age, entity.hop, entity.idleHeadTilt)
        submitBase(model.name, model.mesh, pose, base)
    }

    companion object {
        private val ADULT = PetMeshes.rabbit()
        private val BABY = PetMeshes.babyRabbit()
        private fun skin(base: String) = AgedSkin(Textured("rabbit", ADULT, "rabbit/$base"), Textured("baby_rabbit", BABY, "rabbit/${base}_baby"))
        val TOAST = skin("rabbit_toast")
        val DEFAULT = skin("rabbit_brown")
        val VARIANTS = mapOf(
            Rabbit.RabbitVariants.BROWN to DEFAULT,
            Rabbit.RabbitVariants.WHITE to skin("rabbit_white"),
            Rabbit.RabbitVariants.BLACK to skin("rabbit_black"),
            Rabbit.RabbitVariants.WHITE_SPOTTED to skin("rabbit_white_splotched"),
            Rabbit.RabbitVariants.GOLD to skin("rabbit_gold"),
            Rabbit.RabbitVariants.SALT to skin("rabbit_salt"),
            Rabbit.RabbitVariants.CAERBANNOG to skin("rabbit_caerbannog"),
        )
        val FACTORY = Factory<Rabbit>(Rabbit.identifier, { (VARIANTS.values + TOAST).flatMap { it.models } }) { r, e -> RabbitRenderer(r, e) }
    }
}

/** Behaviors 65, 93 and 135: wolf renderer with wet shade, armor, cracks and collar. */
class WolfRenderer(renderer: EntitiesRenderer, entity: Wolf) : QuadrupedRenderer<Wolf>(renderer, entity) {
    private val poses = PoseCache()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val angry = entity.isAngry
        val model = SKINS[entity.variant]?.let { it[skinIndex(entity.isTamed, angry)][state.baby] } ?: return
        val pose = poses[model]
        val shake = EntityAngles.lerp(state.partial, entity.oldShake, entity.shake)
        PetAnimations.Wolf.animate(pose, state.baby, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, state.ageScale, angry, entity.isSitting, entity.tailAngle, entity.headRoll(state.partial), shake)
        submitBase(model.name, model.mesh, pose, base, PetAnimations.Wolf.wetTint(entity.wetShade(state.partial)))
        if (!state.baby) armor(pose, base)
        if (entity.isTamed && !state.invisible) {
            val collar = COLLAR[state.baby]
            submit(collar.name, collar.mesh, pose, base, entity.collarColor, order = 1)
        }
    }

    /** The equipment asset's wolf body layers, then the crack overlay of the armor's crackiness. */
    private fun armor(pose: ModelPose, base: MMat4f) {
        val stack = entity.equipment[EquipmentSlots.BODY] ?: return
        val asset = HumanoidArmor.equippable(stack)?.asset ?: return
        val draws = MountEquipment.draws(stack, ARMOR, entity.session.registries, asset)
        for (draw in draws) submit(draw, ARMOR.mesh, pose, base)
        val crack = crack(stack) ?: return
        submit(crack.name, crack.mesh, pose, layer(base, EntityRenderLogic.Z_OFFSET), ChatColors.WHITE.rgb(), order = draws.lastOrNull()?.order?.plus(1) ?: 1)
    }

    companion object {
        private val ADULT = PetMeshes.wolf()
        private val BABY = PetMeshes.babyWolf()

        /** Wild, tame and angry skins of a synced wolf variant (data/synced-registries 5.7). */
        val SKINS = VariantSkins({ it.wolfVariants }, WolfSkins::models) { variant ->
            val adult = variant.assets
            val baby = variant.babyAssets
            listOf(adult.wild to baby.wild, adult.tame to baby.tame, adult.angry to baby.angry).map { (a, b) ->
                AgedSkin(Textured.asset("wolf", ADULT, a ?: return@VariantSkins null), Textured.asset("baby_wolf", BABY, b ?: a))
            }.let { WolfSkins(it) }
        }

        /** The asset set index: tame when tamed, else angry when angry, else wild. */
        fun skinIndex(tame: Boolean, angry: Boolean) = when {
            tame -> 1
            angry -> 2
            else -> 0
        }
        val COLLAR = AgedSkin(Textured("wolf", ADULT, "wolf/wolf_collar"), Textured("baby_wolf", BABY, "wolf/wolf_collar_baby"))
        val ARMOR = MountEquipment.Use("wolf_body", "wolf_armor", PetMeshes.wolf(0.2f))
        val CRACK_LOW = Textured("wolf_armor", ARMOR.mesh, "wolf/wolf_armor_crackiness_low")
        val CRACK_MEDIUM = Textured("wolf_armor", ARMOR.mesh, "wolf/wolf_armor_crackiness_medium")
        val CRACK_HIGH = Textured("wolf_armor", ARMOR.mesh, "wolf/wolf_armor_crackiness_high")

        fun crack(stack: ItemStack) = when (PetAnimations.Wolf.armorCrackiness(ItemData.damage(stack) ?: 0, ItemData.maxDamage(stack) ?: 0)) {
            PetAnimations.Wolf.Crackiness.LOW -> CRACK_LOW
            PetAnimations.Wolf.Crackiness.MEDIUM -> CRACK_MEDIUM
            PetAnimations.Wolf.Crackiness.HIGH -> CRACK_HIGH
            PetAnimations.Wolf.Crackiness.NONE -> null
        }

        val FACTORY = Factory<Wolf>(Wolf.identifier, { COLLAR.models + listOf(CRACK_LOW, CRACK_MEDIUM, CRACK_HIGH) }, {
            SKINS.register(it)
            MountEquipment.register(it, listOf(ARMOR), HumanoidArmor.assets())
        }) { r, e -> WolfRenderer(r, e) }
    }
}

/** Behaviors 91 and 137: cat renderer with lie-down/relax animation and collar. */
class CatRenderer(renderer: EntitiesRenderer, entity: Cat) : QuadrupedRenderer<Cat>(renderer, entity) {
    private val poses = PoseCache()

    private fun lieDown(partial: Float) = EntityAngles.lerp(partial, entity.oldLieDown, entity.lieDown)
    private fun tailLieDown(partial: Float) = EntityAngles.lerp(partial, entity.oldLieDownTail, entity.lieDownTail)
    private fun relax(partial: Float) = EntityAngles.lerp(partial, entity.oldRelaxStateOne, entity.relaxStateOne)

    override fun rotations(matrix: MMat4f, placement: EntityRenderLogic.Placement) {
        super.rotations(matrix, placement)
        val l = lieDown(state.partial)
        if (l > 0.0f) {
            val t = PetAnimations.Feline.catLieTransform(l, entity.lyingOnSleepingPlayer)
            matrix.translateAssign(Vec3f(t[0], t[1], t[2]))
            matrix.rotateZAssign(t[3] * DEG)
            if (t[4] != 0.0f) matrix.translateAssign(Vec3f(t[4], 0.0f, 0.0f))
        }
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = SKINS[entity.variant]?.get(state.baby) ?: return
        val pose = poses[model]
        PetAnimations.Feline.animate(
            pose, state.baby, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, state.ageScale,
            entity.isSneaking, entity.isSprinting, entity.isSitting, lieDown(state.partial), tailLieDown(state.partial), relax(state.partial),
        )
        submitBase(model.name, model.mesh, pose, base)
        if (entity.isTamed && !state.invisible) {
            val collar = COLLAR[state.baby]
            submit(collar.name, collar.mesh, pose, base, entity.collarColor, overlay = layerOverlay, order = 1)
        }
    }

    companion object {
        private const val DEG = (PI / 180.0).toFloat()
        private val ADULT = PetMeshes.feline(scale = 0.8f)
        private val BABY = PetMeshes.babyFeline()
        private val COLLAR_ADULT = PetMeshes.feline(g = 0.01f, scale = 0.8f)
        private val COLLAR_BABY = PetMeshes.babyFeline(scale = 1.01f)
        val SKINS = AgedSkin.variants({ it.catVariants }) { AgedSkin.of("cat", ADULT, BABY, it) }
        val COLLAR = AgedSkin(Textured("cat_collar", COLLAR_ADULT, "cat/cat_collar"), Textured("baby_cat_collar", COLLAR_BABY, "cat/cat_collar_baby"))


        val FACTORY = Factory<Cat>(Cat.identifier, { COLLAR.models }, SKINS::register) { r, e -> CatRenderer(r, e) }
    }
}

/** Behaviors 91 and 137: ocelot renderer. */
class OcelotRenderer(renderer: EntitiesRenderer, entity: Ocelot) : QuadrupedRenderer<Ocelot>(renderer, entity) {
    private val poses = PoseCache()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = SKIN[state.baby]
        val pose = poses[model]
        PetAnimations.Feline.animate(pose, state.baby, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, state.ageScale, entity.isSneaking, entity.isSprinting, sitting = false)
        submitBase(model.name, model.mesh, pose, base)
    }

    companion object {
        val SKIN = AgedSkin(Textured("ocelot", PetMeshes.feline(), "cat/ocelot"), Textured("baby_ocelot", PetMeshes.babyFeline(), "cat/ocelot_baby"))
        val FACTORY = Factory<Ocelot>(Ocelot.identifier, { SKIN.models }) { r, e -> OcelotRenderer(r, e) }
    }
}

/** Behaviors 92 and 136: fox renderer. */
class FoxRenderer(renderer: EntitiesRenderer, entity: Fox) : QuadrupedRenderer<Fox>(renderer, entity) {
    private val poses = PoseCache()
    private val item = ItemFeature(this, null, DisplayPositions.GROUND, many = false).register()

    override fun rotations(matrix: MMat4f, placement: EntityRenderLogic.Placement) {
        super.rotations(matrix, placement)
        if (entity.isPouncing || entity.isFaceplanted) matrix.rotateXAssign(-state.headPitch * DEG)
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val skin = when {
            entity.variant == Fox.FoxVariants.SNOW && entity.isSleeping -> SNOW_SLEEP
            entity.variant == Fox.FoxVariants.SNOW -> SNOW
            entity.isSleeping -> RED_SLEEP
            else -> RED
        }
        val model = skin[state.baby]
        val pose = poses[model]
        val roll = entity.headRoll(state.partial)
        PetAnimations.Fox.animate(
            pose, state.baby, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, state.age, state.ageScale,
            roll, EntityAngles.lerp(state.partial, entity.oldCrouch, entity.crouch), entity.isCrouching, entity.isSleeping, entity.isSitting, entity.isPouncing,
            faceplanted = entity.isFaceplanted, faceplant = faceplant(model.mesh),
        )
        submitBase(model.name, model.mesh, pose, base)
        val stack = entity.equipment[EquipmentSlots.MAIN_HAND]
        item.stack = stack
        if (stack != null) item.transform = itemTransform(MMat4f(base), pose["head"], state.baby, entity.isSleeping, roll, state.headYaw, state.headPitch)
    }

    companion object {
        private const val DEG = (PI / 180.0).toFloat()
        private val ADULT = PetMeshes.fox()
        private val BABY = PetMeshes.babyFox()
        private val FACEPLANTS = IdentityHashMap<BlockEntityModel, PetAnimations.Fox.FaceplantCounter>()

        /** One faceplant counter per fox model, shared by every fox drawn with that model. */
        private fun faceplant(model: BlockEntityModel) = FACEPLANTS.getOrPut(model) { PetAnimations.Fox.FaceplantCounter() }

        /** The held item at the head pivot: baby scale, head roll, yaw and pitch, the awake or sleeping offset, then X 90 and, sleeping, Z 90 degrees. */
        fun itemTransform(matrix: MMat4f, head: ModelPose.Part, baby: Boolean, sleeping: Boolean, roll: Float, headYaw: Float, headPitch: Float) = matrix.apply {
            translateAssign(Vec3f(head.x / 16.0f, head.y / 16.0f, head.z / 16.0f))
            if (baby) scaleAssign(Vec3f(0.75f))
            rotateZAssign(roll)
            rotateYAssign(headYaw * DEG)
            rotateXAssign(headPitch * DEG)
            translateAssign(
                when {
                    sleeping && baby -> Vec3f(0.4f, 0.26f, 0.15f)
                    sleeping -> Vec3f(0.46f, 0.26f, 0.22f)
                    baby -> Vec3f(0.06f, 0.26f, -0.5f)
                    else -> Vec3f(0.06f, 0.27f, -0.5f)
                }
            )
            rotateXAssign(90.0f * DEG)
            if (sleeping) rotateZAssign(90.0f * DEG)
        }

        private fun skin(name: String) = AgedSkin(Textured("fox", ADULT, "fox/$name"), Textured("baby_fox", BABY, "fox/${name}_baby"))
        val RED = skin("fox")
        val RED_SLEEP = skin("fox_sleep")
        val SNOW = skin("fox_snow")
        val SNOW_SLEEP = skin("fox_snow_sleep")
        val FACTORY = Factory<Fox>(Fox.identifier, { RED.models + RED_SLEEP.models + SNOW.models + SNOW_SLEEP.models }) { r, e -> FoxRenderer(r, e) }
    }
}

/** Behavior 94: iron golem renderer with body sway and crackiness layers. */
class IronGolemRenderer(renderer: EntitiesRenderer, entity: IronGolem) : LivingModelRenderer<IronGolem>(renderer, entity) {
    private val pose = ModelPose(MESH)
    private val flower = BlockFeature(this, null).register()

    override fun rotations(matrix: MMat4f, placement: EntityRenderLogic.Placement) {
        super.rotations(matrix, placement)
        val roll = PetAnimations.IronGolem.swayRollDegrees(state.walkPosition, state.walkSpeed)
        if (roll != 0.0f) matrix.rotateZAssign(roll * DEG)
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        pose.reset()
        val flowerTicks = entity.offerFlower
        PetAnimations.IronGolem.animate(pose, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, PetAnimations.IronGolem.attackTicks(entity.attackTicks, state.partial), flowerTicks)
        submitBase(BASE.name, BASE.mesh, pose, base)
        val crack = if (state.invisible) null else when (PetAnimations.IronGolem.crackiness(entity.health.toFloat(), entity.attributes[MinecraftAttributes.MAX_HEALTH].toFloat())) {
            PetAnimations.IronGolem.Crackiness.LOW -> CRACK_LOW
            PetAnimations.IronGolem.Crackiness.MEDIUM -> CRACK_MEDIUM
            PetAnimations.IronGolem.Crackiness.HIGH -> CRACK_HIGH
            PetAnimations.IronGolem.Crackiness.NONE -> null
        }
        if (crack != null) submit(crack.name, crack.mesh, pose, base, order = 1)
        flower.state = if (flowerTicks > 0) entity.session.registries.block[POPPY]?.states?.default else null
        if (flowerTicks > 0) flower.transform = MMat4f(base).apply { HeldItems.part(this, pose["right_arm"]); PetAnimations.IronGolem.flowerTransform(this) }
    }

    companion object {
        private const val DEG = (PI / 180.0).toFloat()
        val MESH = PetMeshes.ironGolem()
        val BASE = Textured("iron_golem", MESH, "iron_golem/iron_golem")
        val CRACK_LOW = Textured("iron_golem", MESH, "iron_golem/iron_golem_crackiness_low")
        val CRACK_MEDIUM = Textured("iron_golem", MESH, "iron_golem/iron_golem_crackiness_medium")
        val CRACK_HIGH = Textured("iron_golem", MESH, "iron_golem/iron_golem_crackiness_high")
        val FACTORY = Factory<IronGolem>(IronGolem.identifier, { listOf(BASE, CRACK_LOW, CRACK_MEDIUM, CRACK_HIGH) }) { r, e -> IronGolemRenderer(r, e) }
        private val POPPY = minecraft("poppy")
    }
}

/** Behavior 95: snow golem renderer. */
class SnowGolemRenderer(renderer: EntitiesRenderer, entity: SnowGolem) : LivingModelRenderer<SnowGolem>(renderer, entity) {
    private val pose = ModelPose(MESH)
    private val pumpkin = FlashingBlockFeature(this, null).register()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        pose.reset()
        PetAnimations.snowGolem(pose, state.headYaw, state.headPitch)
        submitBase(BASE.name, BASE.mesh, pose, base)
        val shown = entity.hasPumpkinHat && (!state.invisible || state.glowing)
        pumpkin.state = if (shown) entity.session.registries.block[CARVED_PUMPKIN]?.states?.default else null
        pumpkin.outlineOnly = state.invisible
        if (shown) {
            pumpkin.overlay(layerOverlay)
            pumpkin.transform = MMat4f(base).apply { HeldItems.chain(this, pose, "head"); pumpkinTransform(this) }
        }
    }

    companion object {
        val MESH = PetMeshes.snowGolem()
        val BASE = Textured("snow_golem", MESH, "snow_golem/snow_golem")
        val FACTORY = Factory<SnowGolem>(SnowGolem.identifier, { listOf(BASE) }) { r, e -> SnowGolemRenderer(r, e) }
        private val CARVED_PUMPKIN = minecraft("carved_pumpkin")

        /** Behavior 95: pumpkin head transform relative to the head pivot. */
        fun pumpkinTransform(matrix: MMat4f = MMat4f()): MMat4f = matrix.apply {
            translateAssign(Vec3f(0.0f, -0.34375f, 0.0f))
            rotateYAssign(PI.toFloat())
            scaleAssign(Vec3f(0.625f, -0.625f, -0.625f))
            translateAssign(Vec3f(-0.5f, -0.5f, -0.5f))
        }
    }
}

/** Behaviors 96 and 138: strider renderer with suffocating shake and saddle layer. */
class StriderRenderer(renderer: EntitiesRenderer, entity: Strider) : QuadrupedRenderer<Strider>(renderer, entity) {
    private val poses = PoseCache()

    override fun isShaking() = super.isShaking() || entity.isSuffocating

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val skin = if (entity.isSuffocating) COLD else WARM
        val model = skin[state.baby]
        val pose = poses[model]
        PetAnimations.strider(pose, state.baby, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, state.age, entity.attachment.passengers.isNotEmpty())
        submitBase(model.name, model.mesh, pose, base)
        if (!state.baby) for (draw in MountEquipment.draws(entity.equipment[EquipmentSlots.SADDLE], SADDLE, entity.session.registries, start = 0)) submit(draw, SADDLE.mesh, pose, base)
    }

    companion object {
        private val ADULT = PetMeshes.strider()
        private val BABY = PetMeshes.babyStrider()
        val WARM = AgedSkin(Textured("strider", ADULT, "strider/strider"), Textured("baby_strider", BABY, "strider/strider_baby"))
        val COLD = AgedSkin(Textured("strider", ADULT, "strider/strider_cold"), Textured("baby_strider", BABY, "strider/strider_cold_baby"))
        val SADDLE = MountEquipment.Use("strider_saddle", "strider_saddle", PetMeshes.strider())
        val FACTORY = Factory<Strider>(Strider.identifier, { WARM.models + COLD.models }, { MountEquipment.register(it, listOf(SADDLE)) }) { r, e -> StriderRenderer(r, e) }
    }
}

/** Behaviors 97, 146 and 147: armadillo renderer. */
class ArmadilloRenderer(renderer: EntitiesRenderer, entity: Armadillo) : QuadrupedRenderer<Armadillo>(renderer, entity) {
    private val poses = PoseCache()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = SKIN[state.baby]
        val pose = poses[model]
        PetAnimations.ArmadilloAnim.animate(pose, state.baby, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, state.age, entity.isInShell, entity.rollOut, entity.rollUp, entity.peek)
        submitBase(model.name, model.mesh, pose, base)
    }

    companion object {
        val SKIN = AgedSkin(Textured("armadillo", PetMeshes.armadillo(), "armadillo/armadillo"), Textured("baby_armadillo", PetMeshes.babyArmadillo(), "armadillo/armadillo_baby"))
        val FACTORY = Factory<Armadillo>(Armadillo.identifier, { SKIN.models }) { r, e -> ArmadilloRenderer(r, e) }
    }
}

/** Behavior 97: goat renderer. */
class GoatRenderer(renderer: EntitiesRenderer, entity: Goat) : QuadrupedRenderer<Goat>(renderer, entity) {
    private val poses = PoseCache()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = SKIN[state.baby]
        val pose = poses[model]
        PetAnimations.Goat.animate(pose, state.baby, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, entity.hasLeftHorn, entity.hasRightHorn, entity.rammingHeadPitch)
        submitBase(model.name, model.mesh, pose, base)
    }

    companion object {
        val SKIN = AgedSkin(Textured("goat", PetMeshes.goat(), "goat/goat"), Textured("baby_goat", PetMeshes.babyGoat(), "goat/goat_baby"))
        val FACTORY = Factory<Goat>(Goat.identifier, { SKIN.models }) { r, e -> GoatRenderer(r, e) }
    }
}

/** Behavior 97: panda renderer with roll, sit and lie-on-back transforms. */
class PandaRenderer(renderer: EntitiesRenderer, entity: Panda) : QuadrupedRenderer<Panda>(renderer, entity) {
    private val poses = PoseCache()
    private val item = ItemFeature(this, null, DisplayPositions.GROUND, many = false).register()

    private fun sit(partial: Float) = EntityAngles.lerp(partial, entity.oldSitAmount, entity.sitAmount)
    private fun onBack(partial: Float) = EntityAngles.lerp(partial, entity.oldOnBackAmount, entity.onBackAmount)
    private fun roll(partial: Float, baby: Boolean) = if (baby) 0.0f else EntityAngles.lerp(partial, entity.oldRollAmount, entity.rollAmount)

    override fun rotations(matrix: MMat4f, placement: EntityRenderLogic.Placement) {
        super.rotations(matrix, placement)
        val rollTime = if (entity.rollCounter > 0) entity.rollCounter + state.partial else 0.0f
        val roll = PetAnimations.Panda.rollTransform(rollTime, state.baby)
        if (roll != null) {
            matrix.translateAssign(Vec3f(0.0f, roll[0], 0.0f))
            matrix.rotateXAssign(-roll[1] * DEG)
        }
        val sit = sit(state.partial)
        if (sit > 0.0f) {
            matrix.translateAssign(Vec3f(0.0f, 0.8f * sit, 0.0f))
            val pitch = PetAnimations.Panda.lerp(sit, state.headPitch, state.headPitch + 90.0f)
            matrix.rotateXAssign(pitch * DEG)
            matrix.translateAssign(Vec3f(0.0f, -sit, 0.0f))
            if (entity.isScared) {
                matrix.rotateYAssign(cos(1.25f * state.age) * PI.toFloat() * 0.05f * DEG)
                if (state.baby) matrix.translateAssign(Vec3f(0.0f, 0.8f, 0.55f))
            }
        }
        val back = onBack(state.partial)
        if (back > 0.0f) {
            matrix.translateAssign(Vec3f(0.0f, (if (state.baby) 0.5f else 1.3f) * back, 0.0f))
            val pitch = PetAnimations.Panda.lerp(back, state.headPitch, state.headPitch + 180.0f)
            matrix.rotateXAssign(pitch * DEG)
        }
    }

    private fun variant(): Panda.Genes = when (entity.mainGene) {
        Panda.Genes.BROWN, Panda.Genes.WEAK -> if (entity.mainGene == entity.hiddenGene) entity.mainGene else Panda.Genes.NORMAL
        else -> entity.mainGene
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = (SKINS[variant()] ?: NORMAL)[state.baby]
        val pose = poses[model]
        val eating = entity.isEating
        val scared = entity.isScared
        PetAnimations.Panda.animate(
            pose, state.baby, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, state.age,
            entity.askForBambooTimer > 0, entity.isSneezing, entity.sneezeTimer, sit(state.partial),
            eating, scared, onBack(state.partial), roll(state.partial, state.baby),
        )
        submitBase(model.name, model.mesh, pose, base)
        val stack = state.mainHand.takeIf { entity.isSitting && !scared }
        item.stack = stack
        if (stack == null) return
        val wobble = if (eating) sin(0.6f * state.age) else 0.0f
        val z = if (eating) -0.6f - (0.2f * wobble + 0.2f) else -0.6f
        item.transform = MMat4f(base).apply { translateAssign(Vec3f(0.1f, 1.4f - 0.09f * wobble, z)) }
    }

    companion object {
        private const val DEG = (PI / 180.0).toFloat()
        private val ADULT = PetMeshes.panda()
        private val BABY = PetMeshes.babyPanda()
        val NORMAL = AgedSkin(Textured("panda", ADULT, "panda/panda"), Textured("baby_panda", BABY, "panda/panda_baby"))
        val SKINS = mapOf(
            Panda.Genes.NORMAL to NORMAL,
            Panda.Genes.LAZY to AgedSkin(Textured("panda", ADULT, "panda/panda_lazy"), Textured("baby_panda", BABY, "panda/lazy_panda_baby")),
            Panda.Genes.WORRIED to AgedSkin(Textured("panda", ADULT, "panda/panda_worried"), Textured("baby_panda", BABY, "panda/worried_panda_baby")),
            Panda.Genes.PLAYFUL to AgedSkin(Textured("panda", ADULT, "panda/panda_playful"), Textured("baby_panda", BABY, "panda/playful_panda_baby")),
            Panda.Genes.BROWN to AgedSkin(Textured("panda", ADULT, "panda/panda_brown"), Textured("baby_panda", BABY, "panda/brown_panda_baby")),
            Panda.Genes.WEAK to AgedSkin(Textured("panda", ADULT, "panda/panda_weak"), Textured("baby_panda", BABY, "panda/weak_panda_baby")),
            Panda.Genes.AGGRESSIVE to AgedSkin(Textured("panda", ADULT, "panda/panda_aggressive"), Textured("baby_panda", BABY, "panda/aggressive_panda_baby")),
        )
        val FACTORY = Factory<Panda>(Panda.identifier, { SKINS.values.flatMap { it.models } }) { r, e -> PandaRenderer(r, e) }
    }
}

/** Behavior 97: polar bear renderer. */
class PolarBearRenderer(renderer: EntitiesRenderer, entity: PolarBear) : QuadrupedRenderer<PolarBear>(renderer, entity) {
    private val poses = PoseCache()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = SKIN[state.baby]
        val pose = poses[model]
        PetAnimations.PolarBear.animate(pose, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, state.ageScale, entity.stand(state.partial))
        submitBase(model.name, model.mesh, pose, base)
    }

    companion object {
        val SKIN = AgedSkin(Textured("polar_bear", PetMeshes.polarBear(), "bear/polarbear"), Textured("baby_polar_bear", PetMeshes.babyPolarBear(), "bear/polarbear_baby"))
        val FACTORY = Factory<PolarBear>(PolarBear.identifier, { SKIN.models }) { r, e -> PolarBearRenderer(r, e) }
    }
}
