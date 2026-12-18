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

package org.libreblock.gui.rendering.entities.renderer.boss

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.entities.boss.wither.WitherBoss
import org.libreblock.data.entities.entities.projectile.WitherSkull
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelEntityRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** Behaviors 70 and 104: wither and wither skull meshes, animations and helpers. */
object WitherModel {
    private const val PI_F = PI.toFloat()
    private const val RIBCAGE_PITCH = 0.20420352f
    private const val TAIL_PITCH = 0.83252203f

    fun wither(g: Float = 0.0f): BlockEntityModel = EntityMesh.mesh(64, 64, g) {
        part("shoulders") { box(0, 16, -10, 3.9f, -0.5f, 20, 3, 3) }
        part("ribcage", -2, 6.9f, -0.5f, pitch = RIBCAGE_PITCH) {
            box(0, 22, 0, 0, 0, 3, 10, 3)
            box(24, 22, -4, 1.5f, 0.5f, 11, 2, 2)
            box(24, 22, -4, 4.0f, 0.5f, 11, 2, 2)
            box(24, 22, -4, 6.5f, 0.5f, 11, 2, 2)
        }
        part("tail", -2, 6.9f + cos(RIBCAGE_PITCH) * 10.0f, -0.5f + sin(RIBCAGE_PITCH) * 10.0f, pitch = TAIL_PITCH) {
            box(12, 22, 0, 0, 0, 3, 6, 3)
        }
        part("center_head") { box(0, 0, -4, -4, -4, 8, 8, 8) }
        part("right_head", -8, 4, 0) { box(32, 0, -4, -4, -4, 6, 6, 6) }
        part("left_head", 10, 4, 0) { box(32, 0, -4, -4, -4, 6, 6, 6) }
    }

    fun skull(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("head") { box(0, 35, -4, -8, -4, 8, 8, 8) }
    }

    fun invulnerableTicks(counter: Int, partial: Float): Float = if (counter > 0) counter - partial else 0.0f

    fun extraScale(invuln: Float): Float = 2.0f - (invuln / 220.0f) * 0.5f

    fun isInvulnerableTexture(invuln: Float): Boolean {
        val f = floor(invuln).toInt()
        return f > 0 && (f > 80 || (f / 5) % 2 != 1)
    }

    fun armorUvOffset(age: Float): FloatArray = floatArrayOf((cos(0.02f * age) * 3.0f) % 1.0f, (0.01f * age) % 1.0f)

    fun animate(
        pose: ModelPose,
        age: Float,
        centerYaw: Float,
        centerPitch: Float,
        rightYaw: Float = 0.0f,
        rightPitch: Float = 0.0f,
        leftYaw: Float = 0.0f,
        leftPitch: Float = 0.0f,
    ) {
        val a = cos(age * 0.1f)
        val ribPitch = (0.065f + 0.05f * a) * PI_F
        pose["ribcage"].pitch = ribPitch
        pose["tail"].apply {
            pitch = (0.265f + 0.1f * a) * PI_F
            offset(-2.0f, 6.9f + cos(ribPitch) * 10.0f, -0.5f + sin(ribPitch) * 10.0f)
        }
        pose["center_head"].apply { yaw = rad(centerYaw); pitch = rad(centerPitch) }
        pose["right_head"].apply { yaw = rad(rightYaw); pitch = rad(rightPitch) }
        pose["left_head"].apply { yaw = rad(leftYaw); pitch = rad(leftPitch) }
    }
}

/** Behavior 104: wither boss renderer. */
class WitherRenderer(renderer: EntitiesRenderer, entity: WitherBoss) : LivingModelRenderer<WitherBoss>(renderer, entity) {
    private val pose = ModelPose(BASE.mesh)

    override fun scale(matrix: MMat4f) {
        val s = WitherModel.extraScale(WitherModel.invulnerableTicks(entity.invulnerableTime, state.partial))
        matrix.scaleAssign(Vec3f(s, s, s))
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        pose.reset()
        val partial = state.partial
        val rightYaw = EntityRenderLogic.rotLerpDegrees(partial, entity.oldSideYaw[0], entity.sideYaw[0]) - state.bodyRotation
        val rightPitch = EntityRenderLogic.lerp(partial, entity.oldSidePitch[0], entity.sidePitch[0])
        val leftYaw = EntityRenderLogic.rotLerpDegrees(partial, entity.oldSideYaw[1], entity.sideYaw[1]) - state.bodyRotation
        val leftPitch = EntityRenderLogic.lerp(partial, entity.oldSidePitch[1], entity.sidePitch[1])
        WitherModel.animate(pose, state.age, state.headYaw, state.headPitch, rightYaw, rightPitch, leftYaw, leftPitch)
        val invuln = WitherModel.invulnerableTicks(entity.invulnerableTime, state.partial)
        val model = if (WitherModel.isInvulnerableTexture(invuln)) INVULNERABLE else BASE
        submitBase(model.name, model.mesh, pose, base)
        val maxHp = entity.attributes[MinecraftAttributes.MAX_HEALTH]
        if (maxHp > 0.0 && entity.health <= maxHp * 0.5) {
            val offset = WitherModel.armorUvOffset(state.age)
            submit(ARMOR.name, ARMOR.mesh, pose, base, RGBColor(0x808080), translucent = true, light = LightLevel.MAX, swirl = swirl(ARMOR, offset[0], offset[1]), order = 1)
        }
    }

    companion object {
        val MESH = WitherModel.wither()
        val ARMOR_MESH = WitherModel.wither(0.5f)
        val BASE = Textured("wither", MESH, "wither/wither")
        val INVULNERABLE = Textured("wither", MESH, "wither/wither_invulnerable")
        val ARMOR = Textured("wither_armor", ARMOR_MESH, "wither/wither_armor")
        val FACTORY = Factory<WitherBoss>(WitherBoss.identifier, { listOf(BASE, INVULNERABLE, ARMOR) }) { r, e -> WitherRenderer(r, e) }
    }
}

/** Behavior 70: wither skull projectile renderer. */
class WitherSkullRenderer(renderer: EntitiesRenderer, entity: WitherSkull) : ModelEntityRenderer<WitherSkull>(renderer, entity) {
    private val pose = ModelPose(MESH)

    override fun submit(base: MMat4f) {
        pose.reset()
        pose["head"].yaw = rad(entity.renderInfo.rotation.yaw)
        pose["head"].pitch = rad(entity.renderInfo.rotation.pitch)
        val matrix = MMat4f(base).apply { scaleAssign(Vec3f(-1.0f, -1.0f, 1.0f)) }
        val model = if (entity.isDangerous) INVULNERABLE else NORMAL
        submit(model.name, model.mesh, pose, matrix, translucent = true)
    }

    companion object {
        val MESH = WitherModel.skull()
        val NORMAL = Textured("wither_skull", MESH, "wither/wither")
        val INVULNERABLE = Textured("wither_skull", MESH, "wither/wither_invulnerable")
        val FACTORY = Factory<WitherSkull>(WitherSkull.identifier, { listOf(NORMAL, INVULNERABLE) }) { r, e -> WitherSkullRenderer(r, e) }
    }
}
