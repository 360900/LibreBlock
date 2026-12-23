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

import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment.submit
import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.armor.extra.ElytraItem
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerMeshes
import org.libreblock.gui.rendering.models.loader.ModelLoader

/**
 * Behaviors 33 and 155: the wings layer. The chest item's equipment asset draws its `wings` layers on the elytra model (half scale for a baby),
 * 0.125 blocks behind the body, start order 0; layers using the player texture are handed to the avatar model when it has an override.
 */
object Wings {
    const val TYPE = "wings"
    const val BACK = 0.125f
    private val EQUIPPABLE = minecraft("equippable")
    private val ELYTRA = minecraft("elytra")
    val ADULT = MountEquipment.Use(TYPE, "elytra", PlayerMeshes.ELYTRA)
    val BABY = MountEquipment.Use(TYPE, "elytra_baby", PlayerMeshes.BABY_ELYTRA)

    fun register(loader: ModelLoader) = MountEquipment.register(loader, listOf(ADULT, BABY), (listOf(ELYTRA) + HumanoidArmor.assets()).distinct())

    /** The equippable asset id of a chest item; an elytra without an equippable patch uses its default asset (data/item-defaults statement 16). */
    fun asset(stack: ItemStack?) = HumanoidArmor.equippable(stack)?.asset ?: stack?.takeIf { it.item is ElytraItem && EQUIPPABLE !in it.components.removed && it.components[EQUIPPABLE] == null }?.let { ELYTRA }

    /** The drawn left wing pitch, yaw and roll of [entity]. */
    fun angles(entity: LivingEntity, partial: Float) = entity.elytra.let { Vec3f(it.x(partial), it.y(partial), it.z(partial)) }

    /** The left wing takes the angles directly, the right wing the negated yaw and roll; both sit 3 pixels lower while crouching. */
    fun pose(pose: ModelPose, angles: Vec3f, crouching: Boolean) {
        val y = if (crouching) 3.0f else 0.0f
        pose["left_wing"].apply { rotation(angles.x, angles.y, angles.z); this.y = y }
        pose["right_wing"].apply { rotation(angles.x, -angles.y, -angles.z); this.y = y }
    }

    /** The inline glint of the layers handed to the avatar model: the glint variant of the first drawn layer, if one of them took it (behavior 155 steps 3 to 5). */
    fun glint(kept: List<MountEquipment.Draw>) = kept.firstOrNull { it.glint != 0 }?.glint ?: 0

    /** The wings layer of one renderer. */
    class Layer {
        private val poses = HashMap<String, ModelPose>()

        /** Draws the wings layers of the chest item; with a player texture [override] the layers using it are returned for the avatar model instead. */
        fun submit(renderer: LivingModelRenderer<*>, base: MMat4f, baby: Boolean, partial: Float, crouching: Boolean, override: Boolean = false): List<MountEquipment.Draw> {
            val stack = renderer.entity.equipment[EquipmentSlots.CHEST]
            val asset = asset(stack) ?: return emptyList()
            val use = if (baby) BABY else ADULT
            val draws = MountEquipment.draws(stack, use, renderer.entity.session.registries, asset, start = 0)
            if (draws.isEmpty()) return emptyList()
            val pose = poses.getOrPut(use.model) { ModelPose(use.mesh) }
            pose.reset()
            pose(pose, angles(renderer.entity, partial), crouching)
            val matrix = MMat4f(base).apply { translateAssign(Vec3f(0.0f, 0.0f, BACK)) }
            val kept = ArrayList<MountEquipment.Draw>()
            for (draw in draws) {
                if (override && draw.player) kept += draw else renderer.submit(draw, use.mesh, pose, matrix, translucent = false)
            }
            return kept
        }
    }
}
