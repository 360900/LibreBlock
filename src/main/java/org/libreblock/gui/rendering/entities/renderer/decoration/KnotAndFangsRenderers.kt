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


package org.libreblock.gui.rendering.entities.renderer.decoration

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.entities.decoration.LeashFenceKnotEntity
import org.libreblock.data.entities.entities.monster.EvokerFangs
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.ModelEntityRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

/** Behavior 84: the leash knot, drawn after scaling X and Y by −1. */
class LeashKnotRenderer(renderer: EntitiesRenderer, entity: LeashFenceKnotEntity) : ModelEntityRenderer<LeashFenceKnotEntity>(renderer, entity) {

    override fun submit(base: MMat4f) {
        submit(MODEL.name, MODEL.mesh, null, MMat4f(base).apply { scaleAssign(Vec3f(-1.0f, -1.0f, 1.0f)) })
    }

    companion object {
        val MESH = EntityMesh.mesh(32, 32) { part("knot") { box(0, 0, -3, -8, -3, 6, 8, 6) } }
        val MODEL = Textured("leash_knot", MESH, "lead_knot/lead_knot")
        val FACTORY = Factory<LeashFenceKnotEntity>(LeashFenceKnotEntity.identifier, { listOf(MODEL) }) { r, e -> LeashKnotRenderer(r, e) }
    }
}

/** Behavior 84: evoker fangs, drawn with the name tag only for a nonzero bite progress of other/gaps-13 2, also when invisible (4). */
class EvokerFangsRenderer(renderer: EntitiesRenderer, entity: EvokerFangs) : ModelEntityRenderer<EvokerFangs>(renderer, entity) {
    private val pose = ModelPose(MESH)
    var bite = 0.0f
        private set

    override val hidesInvisible get() = false
    override val showsName get() = bite != 0.0f
    override fun isHidden() = false

    override fun updateRenderInfo(time: ValueTimeMark) {
        super.updateRenderInfo(time)
        bite = entity.bite(entity.renderInfo.partial)
    }

    override fun submit(base: MMat4f) {
        if (bite == 0.0f) return
        pose.reset()
        animate(pose, bite)
        submit(MODEL.name, MODEL.mesh, pose, MMat4f(base).apply { transform(this, entity.physics.rotation.yaw) })
    }

    companion object {
        val MESH = EntityMesh.mesh(64, 32) {
            part("base", -5, 24, -5) {
                box(0, 0, 0, 0, 0, 10, 12, 10)
                part("upper_jaw", 6.5f, 0, 1) { box(40, 0, 0, 0, 0, 4, 14, 8) }
                part("lower_jaw", 3.5f, 0, 9, yaw = PI) { box(40, 0, 0, 0, 0, 4, 14, 8) }
            }
        }
        val MODEL = Textured("evoker_fangs", MESH, "illager/evoker_fangs")
        val FACTORY = Factory<EvokerFangs>(EvokerFangs.identifier, { listOf(MODEL) }) { r, e -> EvokerFangsRenderer(r, e) }

        /** Jaw rolls, base drop and the closing pre-scale for bite progress [bite]. */
        fun animate(pose: ModelPose, bite: Float) {
            val closed = min(bite * 2.0f, 1.0f)
            val m = 1.0f - closed * closed * closed
            pose["upper_jaw"].roll = (PI - m * 0.35f * PI).toFloat()
            pose["lower_jaw"].roll = (PI + m * 0.35f * PI).toFloat()
            pose["base"].y -= (bite + sin(bite * 2.7f)) * 7.2f
            val scale = if (bite > 0.9f) (1.0f - bite) / 0.1f else 1.0f
            val root = pose[EntityMesh.ROOT]
            root.y = 24.0f - 20.0f * scale
            root.sx = scale; root.sy = scale; root.sz = scale
        }

        /** Y by 90 minus the current yaw, scale −1 on X and Y, drop 1.501 blocks. */
        fun transform(matrix: MMat4f, yaw: Float) {
            matrix.rotateYAssign(rad(90.0f - yaw))
            matrix.scaleAssign(Vec3f(-1.0f, -1.0f, 1.0f))
            matrix.translateAssign(Vec3f(0.0f, -EntityRenderLogic.DROP, 0.0f))
        }
    }
}
