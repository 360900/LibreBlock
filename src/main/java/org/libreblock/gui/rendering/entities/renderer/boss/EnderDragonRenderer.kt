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
import org.libreblock.data.entities.entities.boss.enderdragon.EnderDragon
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.ModelEntityRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Behaviors 69 and 103: ender dragon renderer (bypasses living-entity pipeline) and death ray math. */
class EnderDragonRenderer(renderer: EntitiesRenderer, entity: EnderDragon) : ModelEntityRenderer<EnderDragon>(renderer, entity) {
    private val pose = ModelPose(EnderDragonModel.MESH)
    private val flight = EnderDragonModel.Flight()
    private var lastAge = -1

    override fun submit(base: MMat4f) {
        val dying = entity.health <= 0.0 || entity.phase == EnderDragon.DragonPhases.DEATH
        if (entity.age != lastAge) {
            lastAge = entity.age
            val vel = entity.physics.velocity
            flight.tickFlap(dying, EnderDragonModel.sitting(entity.phase.ordinal), entity.hasAi, hypot(vel.x, vel.z), vel.y)
            if (!dying && entity.hasAi) flight.record(entity.renderInfo.position.y, entity.renderInfo.rotation.yaw)
        }
        val p = if (dying) 0.0f else partial
        pose.reset()
        EnderDragonModel.animate(pose, flight.flap(p), flight, p, entity.phase.ordinal, 0.0)
        val matrix = MMat4f(base).apply {
            rotateYAssign(-rad(flight.yaw(7, p)))
            rotateXAssign(rad(((flight.y(5, p) - flight.y(10, p)) * 10.0).toFloat()))
            translateAssign(Vec3f(0.0f, 0.0f, 1.0f))
            scaleAssign(Vec3f(-1.0f, -1.0f, 1.0f))
            translateAssign(Vec3f(0.0f, -1.501f, 0.0f))
        }
        submit(DRAGON.name, DRAGON.mesh, pose, matrix, tint = OverlayTexture.mix(ChatColors.WHITE.rgb(), OverlayTexture.sample(OverlayTexture.pack(0.0f, entity.redOverlay))))
        submit(EYES.name, EYES.mesh, pose, matrix, light = LightLevel.MAX)
    }

    companion object {
        val DRAGON = Textured("ender_dragon", EnderDragonModel.MESH, "enderdragon/dragon")
        val EYES = Textured("ender_dragon", EnderDragonModel.MESH, "enderdragon/dragon_eyes")
        val EXPLODING = Textured("ender_dragon", EnderDragonModel.MESH, "enderdragon/dragon_exploding")
        val FACTORY = Factory<EnderDragon>(EnderDragon.identifier, { listOf(DRAGON, EYES, EXPLODING) }) { r, e -> EnderDragonRenderer(r, e) }

        /** Behavior 103: death dissolve alpha 1 - D / 200. */
        fun dissolveAlpha(deathTicks: Float): Float = 1.0f - deathTicks / 200.0f

        /** Behavior 103: death ray count, overdrive o, origin alpha and ray dimensions formula parameters. */
        data class DeathRays(val d: Float, val overdrive: Float, val count: Int, val originAlpha: Float) {
            fun length(u7: Float): Float = 20.0f * u7 + 5.0f + 10.0f * overdrive
            fun width(u8: Float): Float = 2.0f * u8 + 1.0f + 2.0f * overdrive
        }

        fun deathRays(deathTicks: Float): DeathRays {
            val d = deathTicks / 200.0f
            val o = min(max(d - 0.8f, 0.0f) / 0.2f, 1.0f)
            val count = floor((d + d * d) / 2.0f * 60.0f).toInt()
            return DeathRays(d, o, count, 1.0f - o)
        }

        fun deathRayGenerator() = EntityRenderLogic.Lcg48(432L)
    }
}
