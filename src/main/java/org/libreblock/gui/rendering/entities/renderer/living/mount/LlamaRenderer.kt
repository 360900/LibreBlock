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
import org.libreblock.data.entities.entities.animal.horse.Llama
import org.libreblock.data.entities.entities.animal.horse.TraderLlama
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.AgedSkin
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.QuadrupedAnimation
import kotlin.math.PI

/** Code meshes of rendering/entity-models behavior 123; [g] is the layer inflation (0 body, 0.5 adult decor, 0.2 baby decor). */
object LlamaMeshes {
    private const val HALF_PI = (PI / 2.0).toFloat()

    fun adult(g: Float = 0.0f) = EntityMesh.mesh(128, 64, inflate = g) {
        part("head", 0, 7, -6) {
            box(0, 0, -2, -14, -10, 4, 4, 9)
            box(0, 14, -4, -16, -6, 8, 18, 6)
            box(17, 0, -4, -19, -4, 3, 3, 2)
            box(17, 0, 1, -19, -4, 3, 3, 2)
        }
        part("body", 0, 5, 2, pitch = HALF_PI) { box(29, 0, -6, -10, -7, 12, 18, 10) }
        part("right_chest", -8.5f, 3, 3, yaw = HALF_PI) { box(45, 28, -3, 0, 0, 8, 8, 3) }
        part("left_chest", 5.5f, 3, 3, yaw = HALF_PI) { box(45, 41, -3, 0, 0, 8, 8, 3) }
        part("right_hind_leg", -3.5f, 10, 6) { box(29, 29, -2, 0, -2, 4, 14, 4) }
        part("left_hind_leg", 3.5f, 10, 6) { box(29, 29, -2, 0, -2, 4, 14, 4) }
        part("right_front_leg", -3.5f, 10, -5) { box(29, 29, -2, 0, -2, 4, 14, 4) }
        part("left_front_leg", 3.5f, 10, -5) { box(29, 29, -2, 0, -2, 4, 14, 4) }
    }

    fun baby(g: Float = 0.0f) = EntityMesh.mesh(64, 64, inflate = g) {
        part("head", 0, 12, -4) {
            box(0, 0, -3, -9, -4, 6, 11, 4)
            box(0, 15, -1.5f, -7, -7, 3, 3, 3)
            box(20, 4, 0.5f, -11, -3, 2, 2, 2)
            box(20, 0, -2.5f, -11, -3, 2, 2, 2)
        }
        part("right_hind_leg", -2.5f, 16.5f, 4.5f) { box(0, 45, -1.4f, -0.5f, -1.5f, 3, 8, 3) }
        part("left_hind_leg", 2.5f, 16.5f, 4.5f) { box(12, 45, -1.6f, -0.5f, -1.5f, 3, 8, 3) }
        part("right_front_leg", -2.5f, 16.5f, -3.5f) { box(0, 34, -1.4f, -0.5f, -1.5f, 3, 8, 3) }
        part("left_front_leg", 2.5f, 16.5f, -3.5f) { box(12, 34, -1.6f, -0.5f, -1.5f, 3, 8, 3) }
        part("body", 0, 14, 2.5f) { box(0, 15, -4, -3, -8.5f, 8, 6, 13) }
        part("right_chest", -8.5f, 4, 3, yaw = HALF_PI) { box(45, 28, -3, 0, 0, 8, 8, 3) }
        part("left_chest", 5.5f, 4, 3, yaw = HALF_PI) { box(45, 41, -3, 0, 0, 8, 8, 3) }
    }
}

/** Behavior 123: which decor the llama decor layer draws. */
enum class LlamaDecor {
    NONE, EQUIPMENT, TRADER, TRADER_BABY;

    companion object {
        /** An adult with an equippable body item draws its asset; otherwise only a trader llama draws its own decor. */
        fun of(baby: Boolean, trader: Boolean, equipped: Boolean) = when {
            !baby && equipped -> EQUIPMENT
            trader -> if (baby) TRADER_BABY else TRADER
            else -> NONE
        }
    }
}

/** Behaviors 99 and 123: llama and trader llama with chests and the decor layer (start order 1). */
class LlamaRenderer<E : Llama>(renderer: EntitiesRenderer, entity: E) : LivingModelRenderer<E>(renderer, entity) {
    private val adult = ModelPose(ADULT)
    private val baby = ModelPose(BABY)
    private val adultDecor = ModelPose(ADULT_DECOR)
    private val babyDecor = ModelPose(BABY_DECOR)

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = SKINS.getValue(entity.variant)[state.baby]
        val pose = if (state.baby) baby else adult
        animate(pose, state)
        submitBase(model.name, model.mesh, pose, base)
        val stack = entity.equipment[EquipmentSlots.BODY]
        val trader = entity is TraderLlama
        val asset = if (trader) MountEquipment.equippableAsset(stack) else MountEquipment.asset(stack)
        val use = if (state.baby) DECOR_BABY else DECOR
        val kind = LlamaDecor.of(state.baby, trader, asset != null)
        val draws = when (kind) {
            LlamaDecor.NONE -> return
            LlamaDecor.EQUIPMENT -> MountEquipment.draws(stack, use, entity.session.registries, asset)
            LlamaDecor.TRADER -> MountEquipment.draws(TRADER, use.type, use.model)
            LlamaDecor.TRADER_BABY -> MountEquipment.draws(TRADER_BABY, use.type, use.model)
        }
        if (draws.isEmpty()) return
        val decor = if (state.baby) babyDecor else adultDecor
        animate(decor, state)
        for (draw in draws) submit(draw, use.mesh, decor, base, translucent = kind == LlamaDecor.EQUIPMENT && state.ghost)
    }

    private fun animate(pose: ModelPose, state: LivingRenderState) {
        pose.reset()
        LlamaAnimation.animate(pose, state.baby, entity.hasChest, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed)
    }

    companion object {
        const val SHADOW = 0.7f
        val ADULT = LlamaMeshes.adult()
        val BABY = LlamaMeshes.baby()
        val ADULT_DECOR: BlockEntityModel = LlamaMeshes.adult(0.5f)
        val BABY_DECOR: BlockEntityModel = LlamaMeshes.baby(0.2f)
        val SKINS = Llama.LlamaVariant.entries.associateWith {
            val name = "llama/llama_${it.name.lowercase()}"
            AgedSkin(Textured("llama", ADULT, name), Textured("baby_llama", BABY, "${name}_baby"))
        }
        val DECOR = MountEquipment.Use("llama_body", "llama_decor", ADULT_DECOR)
        private val DECOR_BABY = MountEquipment.Use("llama_body", "baby_llama_decor", BABY_DECOR)
        private val TRADER = minecraft("trader_llama")
        private val TRADER_BABY = minecraft("trader_llama_baby")

        private val MODELS = SKINS.values.flatMap { it.models }
        val LLAMA = MountFactory<Llama>(Llama.identifier, { MODELS }, { listOf(DECOR) }) { r, e -> LlamaRenderer(r, e) }
        val TRADER_LLAMA = MountFactory<TraderLlama>(TraderLlama.identifier, { MODELS }, { listOf(DECOR) }, {
            MountEquipment.register(it, listOf(DECOR), listOf(TRADER))
            MountEquipment.register(it, listOf(DECOR_BABY), listOf(TRADER_BABY))
        }) { r, e -> LlamaRenderer(r, e) }
    }
}

/** Behavior 123: head render angles, the standard 1.4 quadruped leg swing and the chests of an adult with a chest. */
object LlamaAnimation {

    fun animate(pose: ModelPose, baby: Boolean, chest: Boolean, headYaw: Float, headPitch: Float, position: Float, speed: Float) {
        QuadrupedAnimation.animate(pose, headYaw, headPitch, position, speed)
        val shown = !baby && chest
        pose["right_chest"].visible = shown
        pose["left_chest"].visible = shown
    }
}
