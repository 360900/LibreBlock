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

package org.libreblock.gui.rendering.entities.renderer.living.aquatic

import de.bixilon.kmath.mat.mat4.f.MMat4f
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.entities.animal.water.AbstractNautilus
import org.libreblock.data.entities.entities.animal.water.Nautilus
import org.libreblock.data.entities.entities.animal.water.ZombieNautilus
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.KeyframeAnimation
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HumanoidArmor
import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment
import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment.submit
import org.libreblock.gui.rendering.entities.renderer.living.mount.MountFactory
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.AgedSkin
import org.libreblock.gui.rendering.models.loader.ModelLoader
import java.util.IdentityHashMap

/** Nautilus meshes with a `nautilus_root` part. */
object NautilusMeshes {

    enum class Shell { NORMAL, ARMOR, SADDLE }

    /** The adult mesh; [shell] selects the base, armour (inflated 0.01, 0.01, 0) or saddle (first box inflated 0.2) shell, [corals] adds the warm coral groups. */
    fun adult(shell: Shell = Shell.NORMAL, corals: Boolean = false) = EntityMesh.mesh(128, 128) {
        part("nautilus_root", 0, 29, -6) {
            part("shell", 0, -13, 5) {
                when (shell) {
                    Shell.SADDLE -> box(0, 0, -7, -10, -7, 14, 10, 16, inflate = 0.2f)
                    else -> {
                        val g = if (shell == Shell.ARMOR) 0.01f else 0.0f
                        box(0, 0, -7, -10, -7, 14, 10, 16, inflate = g)
                        box(0, 26, -7, 0, -7, 14, 8, 20, inflate = g)
                        box(48, 26, -7, 0, 6, 14, 8, 0)
                    }
                }
                if (corals) part("corals", 8, 4.5f, -8) {
                    part("yellow_coral", 0, -11, 11) {
                        part("yellow_coral_1", 0, 0, 2, yaw = -0.7854f) { box(0, 85, -4.5f, -3.5f, 0, 6, 8, 0) }
                        part("yellow_coral_2", yaw = 0.7854f) { box(0, 85, -4.5f, -3.5f, 0, 6, 8, 0) }
                    }
                    part("pink_coral", -12.5f, -18, 11) {
                        box(-8, 94, -4.5f, 4.5f, 0, 6, 0, 8)
                        part("pink_coral_1", -1.5f, 4.5f, 4, roll = 1.5708f) { box(-8, 94, -3, 0, -4, 6, 0, 8) }
                    }
                    part("blue_coral", -14, 0, 5.5f) {
                        part("blue_coral_1", 0, 0, -2, yaw = 0.7854f) { box(0, 102, -3.5f, -5.5f, 0, 5, 10, 0) }
                        part("blue_coral_2", yaw = -0.7854f) { box(0, 102, -3.5f, -5.5f, 0, 5, 10, 0) }
                    }
                    part("red_coral") {
                        part("red_coral_1", -0.5f, -1, 1.5f, yaw = -0.829f) { box(0, 112, -2.5f, -5.5f, 0, 4, 10, 0) }
                        part("red_coral_2", yaw = 0.7854f) { box(0, 112, -4.5f, -5.5f, 0, 6, 10, 0) }
                    }
                }
            }
            part("body", 0, -8.5f, 12.3f) {
                box(0, 54, -5, -4.51f, -3, 10, 8, 14)
                box(0, 76, -5, -4.51f, 7, 10, 8, 0)
                part("upper_mouth", 0, -2.51f, 7) { box(54, 54, -5, -2, 0, 10, 4, 4, inflate = -0.001f) }
                part("inner_mouth", 0, -0.51f, 7.5f) { box(54, 70, -3, -2, -0.5f, 6, 4, 4) }
                part("lower_mouth", 0, 1.49f, 7) { box(54, 62, -5, -1.98f, 0, 10, 4, 4, inflate = -0.001f) }
            }
        }
    }

    fun baby() = EntityMesh.mesh(64, 64) {
        part("nautilus_root", -0.5f, 28, -0.5f) {
            part("shell", 3, -8, -2) {
                box(0, 0, -6, -4, -1, 7, 4, 7)
                box(0, 11, -6, 0, -1, 7, 4, 9)
                box(23, 11, -6, 0, 5, 7, 4, 0)
            }
            part("body", 0.5f, -5, 3) {
                box(0, 24, -2.5f, -3.01f, -1, 5, 4, 7)
                box(0, 35, -2.5f, -3.01f, 4.1f, 5, 4, 0)
                part("upper_mouth", 0, -2.01f, 3.9f) { box(24, 24, -2.5f, -1, 0, 5, 2, 2, inflate = -0.001f) }
                part("inner_mouth", 0, -1.01f, 4.9f) { box(24, 32, -1.5f, -1, -1, 3, 2, 2) }
                part("lower_mouth", 0, -0.01f, 3.9f) { box(24, 28, -2.5f, -1, 0, 5, 2, 2, inflate = -0.001f) }
            }
        }
    }
}

/** The clamped body turn and the walk-driven swimming animation. */
object NautilusAnimation {
    val SWIMMING = KeyframeAnimation.parse(1.0f, true, NautilusKeyframes.SWIMMING)

    fun animate(pose: ModelPose, headYaw: Float, headPitch: Float, position: Float, speed: Float, age: Float) {
        val body = pose["body"]
        body.yaw = rad(headYaw.coerceIn(-10.0f, 10.0f))
        body.pitch = rad(headPitch.coerceIn(-10.0f, 10.0f))
        SWIMMING.walk(pose, position + age / 5.0f, speed + 0.2f, 2.0f, 3.0f)
    }
}

/**
 * Nautilus and zombie nautilus with body armour and saddle layers (start order 0, adults only).
 * A zombie nautilus takes its mesh (normal or warm) and texture from its synced variant and draws nothing while the variant is unknown.
 */
class NautilusRenderer<E : AbstractNautilus>(renderer: EntitiesRenderer, entity: E, private val skin: (E) -> AgedSkin?) : LivingModelRenderer<E>(renderer, entity) {
    override val showsName get() = skin(entity) != null
    private val poses = IdentityHashMap<BlockEntityModel, ModelPose>()

    private fun pose(mesh: BlockEntityModel, state: LivingRenderState) = poses.getOrPut(mesh) { ModelPose(mesh) }.apply {
        reset()
        NautilusAnimation.animate(this, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, state.age)
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = skin(entity)?.get(state.baby) ?: return
        val armor = entity.equipment[EquipmentSlots.BODY]
        val pose = pose(model.mesh, state)
        pose.getOrNull("corals")?.visible = armor == null
        submitBase(model.name, model.mesh, pose, base)
        if (state.baby) return
        for ((stack, use) in listOf(armor to BODY, entity.equipment[EquipmentSlots.SADDLE] to SADDLE)) {
            val asset = MountEquipment.equippableAsset(stack) ?: continue
            val draws = MountEquipment.draws(stack, use, entity.session.registries, asset, start = 0)
            if (draws.isEmpty()) continue
            val layer = pose(use.mesh, state)
            for (draw in draws) submit(draw, use.mesh, layer, base, translucent = false)
        }
    }

    companion object {
        const val SHADOW = 0.7f
        val ADULT = NautilusMeshes.adult()
        val CORAL = NautilusMeshes.adult(corals = true)
        val BABY = NautilusMeshes.baby()
        val BODY = MountEquipment.Use("nautilus_body", "nautilus_body", NautilusMeshes.adult(NautilusMeshes.Shell.ARMOR))
        val SADDLE = MountEquipment.Use("nautilus_saddle", "nautilus_saddle", NautilusMeshes.adult(NautilusMeshes.Shell.SADDLE))
        val NAUTILUS_SKIN = AgedSkin(Textured("nautilus", ADULT, "nautilus/nautilus"), Textured("baby_nautilus", BABY, "nautilus/nautilus_baby"))

        /** The zombie nautilus skins by synced variant: the normal or the warm (coral) mesh; it has no baby form. */
        val ZOMBIE_SKINS = AgedSkin.variants({ it.zombieNautilusVariants }) { variant ->
            val asset = variant.asset ?: return@variants null
            Textured.asset(if (variant.model == "warm") "nautilus_coral" else "nautilus", if (variant.model == "warm") CORAL else ADULT, asset).let { AgedSkin(it, it) }
        }

        private fun registerEquipment(loader: ModelLoader) =
            MountEquipment.register(loader, listOf(BODY, SADDLE), HumanoidArmor.assets())

        val NAUTILUS = MountFactory<Nautilus>(Nautilus.identifier, { NAUTILUS_SKIN.models }, extra = ::registerEquipment) { r, e -> NautilusRenderer(r, e) { NAUTILUS_SKIN } }
        val ZOMBIE_NAUTILUS = MountFactory<ZombieNautilus>(ZombieNautilus.identifier, { emptyList() }, extra = {
            ZOMBIE_SKINS.register(it)
            registerEquipment(it)
        }) { r, e -> NautilusRenderer(r, e) { ZOMBIE_SKINS[it.variantEntry] } }
    }
}
