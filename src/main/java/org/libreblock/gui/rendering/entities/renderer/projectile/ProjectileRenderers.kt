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


package org.libreblock.gui.rendering.entities.renderer.projectile

import org.libreblock.gui.rendering.glint.ItemGlint
import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.entities.WindCharge
import org.libreblock.data.entities.entities.projectile.AbstractArrow
import org.libreblock.data.entities.entities.projectile.Arrow
import org.libreblock.data.entities.entities.projectile.LlamaSpit
import org.libreblock.data.entities.entities.projectile.ShulkerBullet
import org.libreblock.data.entities.entities.projectile.SpectralArrow
import org.libreblock.data.entities.entities.projectile.ThrownTrident
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.rootScaled
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelDrawFeature
import org.libreblock.gui.rendering.entities.model.code.ModelEntityRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Behavior 83: arrow and spectral arrow with the shake roll. */
class ArrowRenderer(renderer: EntitiesRenderer, entity: AbstractArrow) : ModelEntityRenderer<AbstractArrow>(renderer, entity) {
    private val pose = ModelPose(MESH)

    override fun submit(base: MMat4f) {
        pose.reset()
        pose[EntityMesh.ROOT].roll += shakeRoll(entity.shake - partial)
        val model = model(entity)
        submit(model.name, model.mesh, pose, MMat4f(base).apply { turn(this, entity.renderInfo.rotation.yaw, entity.renderInfo.rotation.pitch) }, culled = true)
    }

    companion object {
        val MESH = EntityMesh.mesh(32, 32) {
            part("back", -11, 0, 0, pitch = PI / 4, scale = 0.8f) { box(0, 0, 0, -2.5f, -2.5f, 0, 5, 5) }
            part("cross_1", pitch = PI / 4) { box(0, 0, -12, -2, 0, 16, 4, 0, vScale = 0.8f) }
            part("cross_2", pitch = 3 * PI / 4) { box(0, 0, -12, -2, 0, 16, 4, 0, vScale = 0.8f) }
        }.rootScaled(0.9f)
        val NORMAL = Textured("arrow", MESH, "projectiles/arrow")
        val TIPPED = Textured("arrow", MESH, "projectiles/arrow_tipped")
        val SPECTRAL = Textured("arrow", MESH, "projectiles/arrow_spectral")
        val ARROW = Factory<AbstractArrow>(Arrow.identifier, { listOf(NORMAL, TIPPED) }) { r, e -> ArrowRenderer(r, e) }
        val SPECTRAL_ARROW = Factory<AbstractArrow>(SpectralArrow.identifier, { listOf(SPECTRAL) }) { r, e -> ArrowRenderer(r, e) }

        fun model(entity: AbstractArrow) = when {
            entity is SpectralArrow -> SPECTRAL
            entity is Arrow && entity.effectColor > 0 -> TIPPED
            else -> NORMAL
        }

        /** The root roll gained while shaking: −sin(shake × 3) × shake degrees, only for a shake above 0. */
        fun shakeRoll(shake: Float) = if (shake > 0.0f) rad(-sin(shake * 3.0f) * shake) else 0.0f

        /** Y by the yaw minus 90 degrees, then Z by the pitch. */
        fun turn(matrix: MMat4f, yaw: Float, pitch: Float) {
            matrix.rotateYAssign(rad(yaw - 90.0f))
            matrix.rotateZAssign(rad(pitch))
        }
    }
}

/** Behavior 83: the thrown trident, with the entity glint when its synced foil flag is set (rendering/item-glint-dye rules 1 and 6). */
class TridentRenderer(renderer: EntitiesRenderer, entity: ThrownTrident) : ModelEntityRenderer<ThrownTrident>(renderer, entity) {
    override fun cullingBox(partial: Float) = super.cullingBox(partial)?.grow(1.5)

    override val usesCullingBox get() = true

    override fun submit(base: MMat4f) {
        submit(MODEL.name, MODEL.mesh, null, MMat4f(base).apply { turn(this, entity.renderInfo.rotation.yaw, entity.renderInfo.rotation.pitch) }, glint = ItemGlint.thrownTridentMode(entity.isEnchanted))
    }

    companion object {
        val MESH = EntityMesh.mesh(32, 32) {
            part("pole") {
                box(0, 6, -0.5f, 2, -0.5f, 1, 25, 1)
                part("base") { box(4, 0, -1.5f, 0, -0.5f, 3, 2, 1) }
                part("left_spike") { box(4, 3, -2.5f, -3, -0.5f, 1, 4, 1) }
                part("middle_spike") { box(0, 0, -0.5f, -4, -0.5f, 1, 4, 1) }
                part("right_spike") { box(4, 3, 1.5f, -3, -0.5f, 1, 4, 1, mirror = true) }
            }
        }
        val MODEL = Textured("trident", MESH, "trident/trident")
        val FACTORY = Factory<ThrownTrident>(ThrownTrident.identifier, { listOf(MODEL) }) { r, e -> TridentRenderer(r, e) }

        /** Y by the yaw minus 90 degrees, then Z by the pitch plus 90 degrees. */
        fun turn(matrix: MMat4f, yaw: Float, pitch: Float) {
            matrix.rotateYAssign(rad(yaw - 90.0f))
            matrix.rotateZAssign(rad(pitch + 90.0f))
        }
    }
}

/** Behavior 83: the shulker bullet at block light 15, then its translucent 1.5 times outer copy at colour 0x26FFFFFF. */
class ShulkerBulletRenderer(renderer: EntitiesRenderer, entity: ShulkerBullet) : ModelEntityRenderer<ShulkerBullet>(renderer, entity) {
    private val pose = ModelPose(MESH)

    override fun submit(base: MMat4f) {
        pose.reset()
        pose["main"].yaw = rad(entity.renderInfo.rotation.yaw)
        pose["main"].pitch = rad(entity.renderInfo.rotation.pitch)
        val matrix = MMat4f(base).apply { transform(this, age) }
        submit(MODEL.name, MODEL.mesh, pose, matrix)
        submit(MODEL.name, MODEL.mesh, pose, matrix.apply { scaleAssign(Vec3f(1.5f)) }, translucent = true, alpha = LivingModelRenderer.GHOST_ALPHA, order = 1)
    }

    companion object {
        const val LIFT = 0.15f
        val MESH = EntityMesh.mesh(64, 32) {
            part("main") {
                box(0, 0, -4, -4, -1, 8, 8, 2)
                box(0, 10, -1, -4, -4, 2, 8, 8)
                box(20, 0, -4, -1, -4, 8, 2, 8)
            }
        }
        val MODEL = Textured("shulker_bullet", MESH, "shulker/spark")
        val FACTORY = Factory<ShulkerBullet>(ShulkerBullet.identifier, { listOf(MODEL) }) { r, e -> ShulkerBulletRenderer(r, e) }

        /** Lift 0.15, Y by sin(0.1 age) × 180, X by cos(0.1 age) × 180, Z by sin(0.15 age) × 360 degrees, scale −0.5, −0.5, 0.5. */
        fun transform(matrix: MMat4f, age: Float) {
            matrix.translateAssign(Vec3f(0.0f, LIFT, 0.0f))
            matrix.rotateYAssign(rad(sin(0.1f * age) * 180.0f))
            matrix.rotateXAssign(rad(cos(0.1f * age) * 180.0f))
            matrix.rotateZAssign(rad(sin(0.15f * age) * 360.0f))
            matrix.scaleAssign(Vec3f(-0.5f, -0.5f, 0.5f))
        }
    }
}

/** Wind charge and breeze wind charge, drawn translucent like the breeze wind with a U texture scroll. */
class WindChargeRenderer(renderer: EntitiesRenderer, entity: WindCharge) : ModelEntityRenderer<WindCharge>(renderer, entity) {
    private val pose = ModelPose(MESH)

    override fun submit(base: MMat4f) {
        pose.reset()
        animate(pose, age)
        submit(MODEL.name, MODEL.mesh, pose, MMat4f(base), translucent = true, scroll = ModelDrawFeature.offset(renderer.context, MODEL, scroll(age), 0.0f))
    }

    companion object {
        val MESH = EntityMesh.mesh(64, 32) {
            part("bone") {
                part("wind", yaw = -0.7854f) {
                    box(15, 20, -4, -1, -4, 8, 2, 8)
                    box(0, 9, -3, -2, -3, 6, 4, 6)
                }
                part("core") { box(0, 0, -2, -2, -2, 4, 4, 4) }
            }
        }
        val MODEL = Textured("wind_charge", MESH, "projectiles/wind_charge")
        val WIND_CHARGE = Factory<WindCharge>(WindCharge.identifier, { listOf(MODEL) }) { r, e -> WindChargeRenderer(r, e) }
        val BREEZE_WIND_CHARGE = Factory<WindCharge>(minecraft("breeze_wind_charge"), { listOf(MODEL) }) { r, e -> WindChargeRenderer(r, e) }

        /** Core yaw −age × 16 degrees and ring yaw +age × 16 degrees, replacing the defaults. */
        fun animate(pose: ModelPose, age: Float) {
            pose["core"].yaw = rad(-age * 16.0f)
            pose["wind"].yaw = rad(age * 16.0f)
        }

        fun scroll(age: Float) = (age * 0.03f) % 1.0f
    }
}

/** Behavior 83: llama spit. */
class LlamaSpitRenderer(renderer: EntitiesRenderer, entity: LlamaSpit) : ModelEntityRenderer<LlamaSpit>(renderer, entity) {

    override fun submit(base: MMat4f) {
        submit(MODEL.name, MODEL.mesh, null, MMat4f(base).apply { transform(this, entity.renderInfo.rotation.yaw, entity.renderInfo.rotation.pitch) })
    }

    companion object {
        const val LIFT = 0.15f
        val MESH = EntityMesh.mesh(64, 32) {
            part("main") {
                for ((x, y, z) in listOf(Triple(-4, 0, 0), Triple(0, -4, 0), Triple(0, 0, -4), Triple(0, 0, 0), Triple(2, 0, 0), Triple(0, 2, 0), Triple(0, 0, 2))) box(0, 0, x, y, z, 2, 2, 2)
            }
        }
        val MODEL = Textured("llama_spit", MESH, "llama/llama_spit")
        val FACTORY = Factory<LlamaSpit>(LlamaSpit.identifier, { listOf(MODEL) }) { r, e -> LlamaSpitRenderer(r, e) }

        /** Lift 0.15, Y by the yaw minus 90 degrees, Z by the pitch. */
        fun transform(matrix: MMat4f, yaw: Float, pitch: Float) {
            matrix.translateAssign(Vec3f(0.0f, LIFT, 0.0f))
            ArrowRenderer.turn(matrix, yaw, pitch)
        }
    }
}
