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

package org.libreblock.gui.rendering.entities.feature.flame

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.feature.EntityRenderFeature
import org.libreblock.gui.rendering.entities.model.code.EntityFlames
import org.libreblock.gui.rendering.entities.model.code.EntityLight
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.light.CardinalLights

/** rendering/entity-flames: the flame of a burning entity, submitted after the entity's own features and before its shadow. */
class FlameFeature(renderer: EntityRenderer<*>) : EntityRenderFeature(renderer) {

    /** When set, the fire flag extracted once instead of every frame, such as for an item-pickup animation (statement 4.2). */
    @Volatile
    var frozen: Boolean? = null

    override fun collect(drawer: EntityDrawer) {
        val entity = renderer.entity
        if (!(frozen ?: EntityLight.flame(entity))) return
        val register = renderer.renderer.features.flame
        val box = EntityFlames.box(entity)
        val height = EntityFlames.height(box.x, box.y)
        val count = register.batch.reserve(EntityFlames.count(height))
        if (count == 0) return
        val context = renderer.renderer.context
        val matrix = EntityFlames.matrix(pose(), EntityFlames.theta(context.camera.view.view.rotation.yaw), EntityFlames.scale(box.x), EntityFlames.depth(height))
        val light = context.light.map.buffer[EntityLight.flameLight(renderer.display?.light ?: renderer.light).index]
        val tint = light * EntityFlames.shade(matrix, CardinalLights.of(entity.session.world.dimension))
        register.submit(matrix, tint, count)
    }

    /** Statement 11: the render origin relative to the camera, under a block entity's display transform, plus the render offset. */
    private fun pose(): Mat4f {
        val offset = renderer.renderer.context.camera.offset.offset
        val position = renderer.positionOverride ?: renderer.entity.renderInfo.position
        return MMat4f().apply {
            translateAssign((position.x - offset.x).toFloat(), (position.y - offset.y).toFloat(), (position.z - offset.z).toFloat())
            renderer.display?.let { this *= it.transform }
            translateAssign(renderer.renderOffset)
        }.unsafe
    }

}
