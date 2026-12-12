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
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.decoration.Painting
import org.libreblock.data.registries.Motif
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.chunk.entities.model.ModelCube
import org.libreblock.gui.rendering.chunk.entities.model.ModelPart
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityModels
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.ModelEntityRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.skeletal.SkeletalManager

/**
 * Behavior 85: a painting, one block cell at a time, each with the light at its own block position: the variant sprite on the front at
 * Z −0.03125, the whole back sprite on the back at Z +0.03125 and the one-pixel edge strips of the outer cells, textured from the back sprite.
 */
class PaintingRenderer(renderer: EntitiesRenderer, entity: Painting) : ModelEntityRenderer<Painting>(renderer, entity) {
    private var pose: ModelPose? = null

    override fun submit(base: MMat4f) {
        val motif = entity.motif ?: return
        val model = model(motif)
        val pose = this.pose?.takeIf { it.model === model.mesh } ?: ModelPose(model.mesh).also { this.pose = it }
        val matrix = transform(layer(base), entity.direction)
        if (!cells(motif.width, motif.height)) return submit(model.name, model.mesh, pose, matrix)
        val world = entity.session.world
        for (j in 0 until motif.height) for (i in 0 until motif.width) {
            for (name in pose.names) pose[name].visible = name == EntityMesh.ROOT || name == cell(i, j)
            val light = world.getLight(SpriteEntityLogic.Painting.light(entity.physics.position, entity.direction, i, j, motif.width, motif.height))
            submit(model.name, model.mesh, pose, matrix, light = light)
        }
    }

    /** The forward Z offset of the painting's solid draw (rendering/shaders-core 5): the model-view layering with bias −1, in world space. */
    private fun layer(base: MMat4f): MMat4f {
        if (portrait != null) return base
        val camera = renderer.context.camera
        return MMat4f(CameraUtil.layering(FORWARD, Vec3f(camera.view.view.eyePosition - camera.offset.offset))).apply { this *= base.unsafe }
    }

    class Model(val name: ResourceLocation, val mesh: BlockEntityModel)

    companion object {
        const val FORWARD = -1.0f
        private val BACK = ResourceLocation("minecraft", "painting/back")
        private val MODELS = HashMap<Motif, Model>()

        fun cell(i: Int, j: Int) = "cell_${i}_$j"

        /** Whether each cell gets a part of its own: the skeletal transforms hold the root and at most 63 cells, every vanilla variant included. */
        fun cells(width: Int, height: Int) = width * height < SkeletalManager.MAX_TRANSFORMS

        private fun cube(texture: ResourceLocation, size: Vec2i, u: Int, v: Int, x: Number, y: Number, z: Number, w: Number, h: Number, d: Number, face: Directions) =
            ModelCube(texture, size, Vec2i(u, v), Vec3f(x.toFloat(), y.toFloat(), z.toFloat()), Vec3f(w.toFloat(), h.toFloat(), d.toFloat()), faces = setOf(face))

        /**
         * The cells of a [width] by [height] painting in model pixels (X and Y flipped by [transform]): cell (i, j) holds its part of the [front]
         * sprite facing −Z, the whole back sprite facing +Z, and on the outer cells the top, bottom and side strips spanning the painting's depth.
         * A larger painting is one front and one back quad on the root, drawn with the entity light.
         */
        fun mesh(width: Int, height: Int, front: ResourceLocation = EntityMesh.PLACEHOLDER): BlockEntityModel {
            val frontSize = Vec2i(width * 16, height * 16)
            if (!cells(width, height)) return BlockEntityModel(mapOf(EntityMesh.ROOT to ModelPart(cubes = listOf(
                cube(front, frontSize, 0, 0, -width * 8, -height * 8, -0.5f, width * 16, height * 16, 0, Directions.NORTH),
                cube(BACK, frontSize, -width * 16, 0, -width * 8, -height * 8, 0.5f, width * 16, height * 16, 0, Directions.SOUTH),
            ))))
            val backSize = Vec2i(16, 16)
            val cells = LinkedHashMap<String, ModelPart>()
            for (j in 0 until height) for (i in 0 until width) {
                val x = width * 8 - 16 * (i + 1)
                val y = height * 8 - 16 * (j + 1)
                val cubes = ArrayList<ModelCube>(6)
                cubes += cube(front, frontSize, 16 * (width - i - 1), 16 * (height - j - 1), x, y, -0.5f, 16, 16, 0, Directions.NORTH)
                cubes += cube(BACK, backSize, -16, 0, x, y, 0.5f, 16, 16, 0, Directions.SOUTH)
                if (j == height - 1) cubes += cube(BACK, backSize, -1, 0, x, y, -0.5f, 16, 0, 1, Directions.DOWN)
                if (j == 0) cubes += cube(BACK, backSize, -17, 0, x, y + 16, -0.5f, 16, 0, 1, Directions.UP)
                if (i == width - 1) cubes += cube(BACK, backSize, -1, -1, x, y, -0.5f, 0, 16, 1, Directions.EAST)
                if (i == 0) cubes += cube(BACK, backSize, 0, -1, x + 16, y, -0.5f, 0, 16, 1, Directions.WEST)
                cells[cell(i, j)] = ModelPart(cubes = cubes)
            }
            return BlockEntityModel(mapOf(EntityMesh.ROOT to ModelPart(children = cells)))
        }

        /** Turns around Y by 180 minus 90 times the horizontal direction index, then flips X and Y into model space. */
        fun transform(base: MMat4f, direction: Directions) = MMat4f(base).apply {
            rotateYAssign(rad(SpriteEntityLogic.Painting.yaw(direction)))
            scaleAssign(Vec3f(-1.0f, -1.0f, 1.0f))
        }

        fun model(motif: Motif): Model = synchronized(MODELS) {
            MODELS.getOrPut(motif) {
                val front = ResourceLocation(motif.asset.namespace, "painting/${motif.asset.path}")
                Model(EntityModels.name("painting_${motif.width}x${motif.height}", "${front.namespace}/${front.path}"), mesh(motif.width, motif.height, front))
            }
        }

        private fun register(loader: ModelLoader) {
            for (motif in loader.context.requireSession().registries.motif) model(motif).let { EntityModels.register(loader, it.name, it.mesh) }
        }

        val FACTORY = Factory<Painting>(Painting.identifier, extra = ::register) { r, e -> PaintingRenderer(r, e) }
    }
}
