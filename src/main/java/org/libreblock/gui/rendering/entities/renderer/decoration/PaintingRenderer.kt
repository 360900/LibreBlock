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
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.decoration.Painting
import org.libreblock.data.registries.Motif
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.ModelEntityRenderer
import org.libreblock.gui.rendering.models.loader.ModelLoader

/**
 * Behavior 85: a painting, its variant sprite on the front at Z −0.03125 and the back sprite at Z +0.03125 after the facing turn.
 * The front and back are drawn as one quad each with the entity light; the per-cell light and the one-pixel edge strips are not drawn.
 */
class PaintingRenderer(renderer: EntitiesRenderer, entity: Painting) : ModelEntityRenderer<Painting>(renderer, entity) {

    override fun submit(base: MMat4f) {
        val motif = entity.motif ?: return
        val matrix = transform(base, entity.direction)
        for (model in models(motif)) submit(model.name, model.mesh, null, matrix)
    }

    companion object {
        private val BACK = ResourceLocation("minecraft", "painting/back")
        private val MODELS = HashMap<Motif, List<Textured>>()

        /** The front quad of a [width] by [height] block painting, mapping the whole sprite, facing −Z after [transform]. */
        fun front(width: Int, height: Int): BlockEntityModel = EntityMesh.mesh(width * 16, height * 16) {
            box(0, 0, -width * 8, -height * 8, -0.5f, width * 16, height * 16, 0, faces = setOf(Directions.NORTH))
        }

        /** The back quad, mapping the whole back sprite, facing +Z after [transform]. */
        fun back(width: Int, height: Int): BlockEntityModel = EntityMesh.mesh(width * 16, height * 16) {
            box(-width * 16, 0, -width * 8, -height * 8, 0.5f, width * 16, height * 16, 0, faces = setOf(Directions.SOUTH))
        }

        /** Turns around Y by 180 minus 90 times the horizontal direction index, then flips X and Y into model space. */
        fun transform(base: MMat4f, direction: Directions) = MMat4f(base).apply {
            rotateYAssign(rad(SpriteEntityLogic.Painting.yaw(direction)))
            scaleAssign(Vec3f(-1.0f, -1.0f, 1.0f))
        }

        fun models(motif: Motif): List<Textured> = synchronized(MODELS) {
            MODELS.getOrPut(motif) {
                val size = "${motif.width}x${motif.height}"
                listOf(
                    Textured.asset("painting_$size", front(motif.width, motif.height), ResourceLocation(motif.asset.namespace, "painting/${motif.asset.path}")),
                    Textured.asset("painting_back_$size", back(motif.width, motif.height), BACK),
                )
            }
        }

        private fun register(loader: ModelLoader) {
            for (motif in loader.context.requireSession().registries.motif) models(motif).forEach { it.register(loader) }
        }

        val FACTORY = Factory<Painting>(Painting.identifier, extra = ::register) { r, e -> PaintingRenderer(r, e) }
    }
}
