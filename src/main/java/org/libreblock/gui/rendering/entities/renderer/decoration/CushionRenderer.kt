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
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.entities.entities.Cushion
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.ModelEntityRenderer
import kotlin.math.PI
import kotlin.math.floor

/** Behaviors 101 and 126: the cushion, turned to its snapped horizontal direction; no shadow and no animation. */
class CushionRenderer(renderer: EntitiesRenderer, entity: Cushion) : ModelEntityRenderer<Cushion>(renderer, entity) {

    override fun submit(base: MMat4f) {
        val model = MODELS.getValue(entity.dye)
        submit(model.name, model.mesh, null, MMat4f(base).apply { transform(this, entity.physics.rotation.yaw) })
    }

    companion object {
        const val SHADOW = 0.0f
        val MESH = EntityMesh.mesh(64, 64) {
            part("cushion", 23, 4, -7) { box(0, 0, -31, -4, -1, 16, 4, 16, inflate = -0.005f) }
        }
        val MODELS = DyeColors.entries.associateWith { Textured("cushion", MESH, "cushion/${it.name.lowercase()}_cushion") }
        val FACTORY = Factory<Cushion>(Cushion.identifier, { MODELS.values }) { r, e -> CushionRenderer(r, e) }

        /** The yaw snapped to south 0, west 90, north 180 or east 270: index floor(yaw / 90 + 0.5) AND 3. */
        fun directionYaw(yaw: Float) = (floor(yaw / 90.0f + 0.5f).toInt() and 3) * 90.0f

        /** Turn around Y by 180 minus the direction yaw, around X by 180 degrees, then drop 0.25 blocks in the turned frame. */
        fun transform(matrix: MMat4f, yaw: Float) {
            matrix.rotateYAssign(rad(180.0f - directionYaw(yaw)))
            matrix.rotateXAssign(PI.toFloat())
            matrix.translateAssign(Vec3f(0.0f, -0.25f, 0.0f))
        }
    }
}
