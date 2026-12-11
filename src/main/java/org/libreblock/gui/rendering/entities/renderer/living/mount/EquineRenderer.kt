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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.entities.animal.horse.AbstractChestedHorse
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.animal.horse.Donkey
import org.libreblock.data.entities.entities.animal.horse.Horse
import org.libreblock.data.entities.entities.animal.horse.Mule
import org.libreblock.data.entities.entities.animal.horse.SkeletonHorse
import org.libreblock.data.entities.entities.animal.horse.ZombieHorse
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.living.mount.EquineAnimation.Form

/** Horse, donkey, mule, skeleton horse and zombie horse (rendering/entity-models behaviors 79, 124 and 157). */
class EquineRenderer<E : AbstractHorse>(renderer: EntitiesRenderer, entity: E, private val type: Type<E>) : LivingModelRenderer<E>(renderer, entity) {
    private val adult = ModelPose(type.adult)
    private val baby = ModelPose(type.baby)
    private val saddle = ModelPose(type.saddle.mesh)
    private val input = EquineAnimation.Input()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val pose = if (state.baby) baby else adult
        animate(pose, state, if (state.baby) type.babyForm else Form.ADULT)
        val chest = (entity as? AbstractChestedHorse)?.hasChest == true
        if (!state.baby && type.chests) {
            pose["left_chest"].visible = chest
            pose["right_chest"].visible = chest
        }
        val texture = type.texture(entity, state.baby)
        submit(texture.name, texture.mesh, pose, base)
        val markings = type.markings(entity, state.baby)
        if (markings != null && !state.invisible) submit(markings.name, markings.mesh, pose, base, translucent = true)
        if (state.baby) return
        val stack = entity.equipment[EquipmentSlots.SADDLE] ?: return
        val draws = MountEquipment.draws(stack, type.saddle)
        if (draws.isEmpty()) return
        animate(saddle, state, Form.ADULT)
        val ridden = entity.attachment.passengers.isNotEmpty()
        saddle["left_saddle_line"].visible = ridden
        saddle["right_saddle_line"].visible = ridden
        for (draw in draws) submit(draw.name, type.saddle.mesh, saddle, base, tint = draw.tint)
    }

    private fun animate(pose: ModelPose, state: LivingRenderState, form: Form) {
        pose.reset()
        input.walkPosition = state.walkPosition
        input.walkSpeed = state.walkSpeed
        input.age = state.age
        input.headYaw = state.headYaw
        input.headPitch = state.headPitch
        input.eating = if (entity.isEating) 1.0f else 0.0f
        input.standing = if (entity.isRearing) 1.0f else 0.0f
        input.feeding = if (entity.isMouthOpen) 1.0f else 0.0f
        input.inWater = entity.physics.inWater
        input.ageScale = state.ageScale
        EquineAnimation.animate(pose, form, input)
    }

    /** One equine type: meshes, textures and the saddle layer. */
    class Type<E : AbstractHorse>(
        val adult: BlockEntityModel,
        val baby: BlockEntityModel,
        val babyForm: Form,
        val chests: Boolean,
        val saddle: MountEquipment.Use,
        val models: List<Textured>,
        val texture: (E, Boolean) -> Textured,
        val markings: (E, Boolean) -> Textured? = { _, _ -> null },
    )

    companion object {
        const val SHADOW = 0.75f
        private const val ROOT = "horse/"

        private val BABY_HORSE = EquineMeshes.babyHorse()
        private val BABY_DONKEY = EquineMeshes.babyDonkey()

        private val COLORS = mapOf(
            Horse.HorseColors.WHITE to "white", Horse.HorseColors.CREAMY to "creamy", Horse.HorseColors.CHESTNUT to "chestnut", Horse.HorseColors.BROWN to "brown",
            Horse.HorseColors.BLACK to "black", Horse.HorseColors.GRAY to "gray", Horse.HorseColors.DARK_BROWN to "darkbrown",
        )
        private val MARKINGS = mapOf(
            Horse.HorseMarkings.WHITE to "white", Horse.HorseMarkings.WHITE_FIELD to "whitefield", Horse.HorseMarkings.WHITE_DOTS to "whitedots", Horse.HorseMarkings.BLACK_DOTS to "blackdots",
        )

        private fun pair(key: String, mesh: BlockEntityModel, babyKey: String, babyMesh: BlockEntityModel, path: String) =
            Pair(Textured(key, mesh, ROOT + path), Textured(babyKey, babyMesh, ROOT + path + "_baby"))

        private fun <E : AbstractHorse> simple(adult: BlockEntityModel, key: String, babyForm: Form, chests: Boolean, saddle: MountEquipment.Use, path: String): Type<E> {
            val babyMesh = if (babyForm == Form.BABY_DONKEY) BABY_DONKEY else BABY_HORSE
            val (grown, young) = pair(key, adult, babyForm.name.lowercase(), babyMesh, path)
            return Type(adult, babyMesh, babyForm, chests, saddle, listOf(grown, young), { _, baby -> if (baby) young else grown })
        }

        val HORSE_TYPE: Type<Horse> = run {
            val mesh = EquineMeshes.adult(scale = EquineMeshes.HORSE_SCALE)
            val colors = COLORS.mapValues { pair("horse", mesh, "baby_horse", BABY_HORSE, "horse_${it.value}") }
            val markings = MARKINGS.mapValues { pair("horse", mesh, "baby_horse", BABY_HORSE, "horse_markings_${it.value}") }
            val saddle = MountEquipment.Use("horse_saddle", "horse_saddle", EquineMeshes.adult(scale = EquineMeshes.HORSE_SCALE, saddle = true))
            Type(
                mesh, BABY_HORSE, Form.BABY_HORSE, false, saddle,
                colors.values.flatMap { it.toList() } + markings.values.flatMap { it.toList() },
                { entity, baby -> colors[entity.color]!!.let { if (baby) it.second else it.first } },
                { entity, baby -> markings[entity.markings]?.let { if (baby) it.second else it.first } },
            )
        }

        private val UNDEAD = EquineMeshes.adult()
        val SKELETON_HORSE_TYPE = simple<SkeletonHorse>(UNDEAD, "undead_horse", Form.BABY_HORSE, false, MountEquipment.Use("skeleton_horse_saddle", "undead_horse_saddle", EquineMeshes.adult(saddle = true)), "horse_skeleton")
        val ZOMBIE_HORSE_TYPE = simple<ZombieHorse>(UNDEAD, "undead_horse", Form.BABY_HORSE, false, MountEquipment.Use("zombie_horse_saddle", "undead_horse_saddle", EquineMeshes.adult(saddle = true)), "horse_zombie")
        val DONKEY_TYPE = simple<Donkey>(
            EquineMeshes.adult(scale = EquineMeshes.DONKEY_SCALE, donkey = true), "donkey", Form.BABY_DONKEY, true,
            MountEquipment.Use("donkey_saddle", "donkey_saddle", EquineMeshes.adult(scale = EquineMeshes.DONKEY_SCALE, donkey = true, saddle = true)), "donkey",
        )
        val MULE_TYPE = simple<Mule>(
            EquineMeshes.adult(scale = EquineMeshes.MULE_SCALE, donkey = true), "mule", Form.BABY_DONKEY, true,
            MountEquipment.Use("mule_saddle", "mule_saddle", EquineMeshes.adult(scale = EquineMeshes.MULE_SCALE, donkey = true, saddle = true)), "mule",
        )

        private fun <E : AbstractHorse> factory(identifier: org.libreblock.data.registries.identified.ResourceLocation, type: Type<E>) =
            MountFactory<E>(identifier, { type.models }, { listOf(type.saddle) }) { renderer, entity -> EquineRenderer(renderer, entity, type) }

        val HORSE = factory(Horse.identifier, HORSE_TYPE)
        val DONKEY = factory(Donkey.identifier, DONKEY_TYPE)
        val MULE = factory(Mule.identifier, MULE_TYPE)
        val SKELETON_HORSE = factory(SkeletonHorse.identifier, SKELETON_HORSE_TYPE)
        val ZOMBIE_HORSE = factory(ZombieHorse.identifier, ZOMBIE_HORSE_TYPE)
    }
}
