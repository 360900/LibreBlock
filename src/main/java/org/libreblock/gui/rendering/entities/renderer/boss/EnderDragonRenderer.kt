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
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.entities.boss.enderdragon.EndCrystal
import org.libreblock.data.entities.entities.boss.enderdragon.EnderDragon
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.feature.beam.BeamFeature
import org.libreblock.gui.rendering.entities.feature.beam.BeamRegister
import org.libreblock.gui.rendering.entities.feature.beam.RaysFeature
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.ModelEntityRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Behaviors 69 and 103: ender dragon renderer (bypasses living-entity pipeline), its death dissolve and rays and its healing beam. */
class EnderDragonRenderer(renderer: EntitiesRenderer, entity: EnderDragon) : ModelEntityRenderer<EnderDragon>(renderer, entity) {
    override val cullingExempt get() = true
    override val hidesInvisible get() = false
    override fun isHidden() = false
    private val rays = RaysFeature(this).register()
    private val healing = BeamFeature(this, BeamRegister.CRYSTAL, false).register()
    private val pose = ModelPose(EnderDragonModel.MESH)
    private val flight = EntityFlight(entity)

    override fun submit(base: MMat4f) {
        val p = if (entity.isDeadOrDying) 0.0f else partial
        pose.reset()
        EnderDragonModel.animate(pose, flight.flap(partial), flight, p, entity.phase.ordinal, entity.podiumDistanceSquared())
        val matrix = MMat4f(base).apply {
            rotateYAssign(-rad(flight.yaw(7, p)))
            rotateXAssign(rad(((flight.y(5, p) - flight.y(10, p)) * 10.0).toFloat()))
            translateAssign(Vec3f(0.0f, 0.0f, 1.0f))
            scaleAssign(Vec3f(-1.0f, -1.0f, 1.0f))
            translateAssign(Vec3f(0.0f, -1.501f, 0.0f))
        }
        val death = if (entity.dragonDeathTime > 0) entity.dragonDeathTime + partial else 0.0f
        val mask = if (death > 0.0f) dissolveMask() else null
        if (mask != null) submit(DRAGON.name, DRAGON.mesh, pose, matrix, alpha = dissolveAlpha(death), dissolve = mask) else submit(DRAGON.name, DRAGON.mesh, pose, matrix, overlay = OverlayTexture.pack(0.0f, entity.redOverlay))
        submit(EYES.name, EYES.mesh, pose, matrix, ChatColors.WHITE.rgb(), translucent = true, eyes = true)
        rays.commit(if (death > 0.0f) rayVertices(MMat4f(matrix).apply { translateAssign(Vec3f(0.0f, -1.0f, -2.0f)) }.unsafe, death) else emptyList())
        healing.commit(entity.nearestCrystal?.let { healingBeam(base, it) } ?: emptyList(), packedLight)
    }

    /** The exploding texture as the dissolve mask of the dragon texture's coordinates, once both are uploaded. */
    private fun dissolveMask(): SkeletalInstance.TextureOverride? {
        val static = renderer.context.textures.static
        val mask = static[EXPLODING.resource.texture()]?.takeIf { it.uploaded } ?: return null
        val layer = static[DRAGON.resource.texture()]?.takeIf { it.uploaded } ?: return null
        val end = mask.transformUV(Vec2f(1.0f, 1.0f))
        val from = layer.transformUV(Vec2f(1.0f, 1.0f))
        return SkeletalInstance.TextureOverride(mask, Vec2f(end.x / from.x, end.y / from.y))
    }

    /** The end crystal beam tube from the dragon to [crystal]'s bobbing glass, scrolled by the dragon's age. */
    fun healingBeam(base: MMat4f, crystal: EndCrystal): List<BeamFeature.Vertex> {
        val from = entity.renderInfo.position
        val to = crystal.renderInfo.interpolatedPosition()
        val h = EndCrystalRenderer.height(crystal.time + partial)
        val matrix = MMat4f(base)
        val length = EndCrystalRenderer.tube(matrix, (to.x - from.x).toFloat(), (to.y + h - from.y).toFloat(), (to.z - from.z).toFloat())
        return EndCrystalRenderer.beamVertices(matrix.unsafe, length, age)
    }

    /** The dragon's own flap time and (Y, yaw) history as the model's flight input. */
    class EntityFlight(private val dragon: EnderDragon) : EnderDragonModel.Flight {
        override fun y(k: Int, partial: Float) = dragon.historyY(k, partial)
        override fun yaw(k: Int, partial: Float) = dragon.historyYaw(k, partial)
        override fun flap(partial: Float) = EntityAngles.lerp(partial, dragon.oldFlap, dragon.flap)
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

        /** The ray triangles through [pose] at death time [deathTicks]: the turns accumulate from ray to ray; white origin, magenta tips of alpha 0. */
        fun rayVertices(pose: Mat4f, deathTicks: Float): List<RaysFeature.Vertex> {
            val rays = deathRays(deathTicks)
            val random = deathRayGenerator()
            val matrix = MMat4f(pose)
            val origin = ((255.0f * rays.originAlpha).toInt() shl 24) or 0xFFFFFF
            val vertices = ArrayList<RaysFeature.Vertex>(rays.count * 9)
            val tau = (PI * 2.0).toFloat()
            repeat(rays.count) {
                matrix.rotateXAssign(random.nextFloat() * tau)
                matrix.rotateYAssign(random.nextFloat() * tau)
                matrix.rotateZAssign(random.nextFloat() * tau)
                matrix.rotateXAssign(random.nextFloat() * tau)
                matrix.rotateYAssign(random.nextFloat() * tau)
                matrix.rotateZAssign(random.nextFloat() * tau + rays.d * (PI / 2).toFloat())
                val length = rays.length(random.nextFloat())
                val width = rays.width(random.nextFloat())
                val m = matrix.unsafe
                val o = RaysFeature.Vertex(BeamFeature.point(m, 0.0f, 0.0f, 0.0f), origin)
                val l = RaysFeature.Vertex(BeamFeature.point(m, -width * SQRT3 / 2.0f, length, -width / 2.0f), TIP)
                val r = RaysFeature.Vertex(BeamFeature.point(m, width * SQRT3 / 2.0f, length, -width / 2.0f), TIP)
                val b = RaysFeature.Vertex(BeamFeature.point(m, 0.0f, length, width), TIP)
                vertices += listOf(o, l, r, o, r, b, o, b, l)
            }
            return vertices
        }

        private val SQRT3 = sqrt(3.0f)
        private const val TIP = 0x00FF00FF
    }
}
