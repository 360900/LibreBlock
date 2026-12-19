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
    override val showsName get() = entity.motif != null
    private var poses: List<ModelPose>? = null

    override fun submit(base: MMat4f) {
        val motif = entity.motif ?: return
        val model = model(motif)
        val poses = this.poses?.takeIf { it.first().model === model.meshes.first() } ?: model.meshes.map(::ModelPose).also { this.poses = it }
        val matrix = transform(layer(base, FORWARD), entity.direction)
        val world = entity.session.world
        for ((page, pose) in poses.withIndex()) for (index in cells(page, motif.width, motif.height)) {
            val i = index % motif.width
            val j = index / motif.width
            for (name in pose.names) pose[name].visible = name == EntityMesh.ROOT || name == cell(i, j)
            val light = world.getLight(SpriteEntityLogic.Painting.light(entity.physics.position, entity.direction, i, j, motif.width, motif.height))
            submit(model.names[page], model.meshes[page], pose, matrix, light = light)
        }
    }

    class Model(val names: List<ResourceLocation>, val meshes: List<BlockEntityModel>)

    companion object {
        /** The forward Z offset of the painting's solid draw (rendering/shaders-core 5). */
        const val FORWARD = -1.0f
        private val BACK = ResourceLocation("minecraft", "painting/back")
        private val MODELS = HashMap<Motif, Model>()

        fun cell(i: Int, j: Int) = "cell_${i}_$j"

        /** The cells of one mesh: the skeletal transforms hold the root and at most this many cells. */
        const val PAGE = SkeletalManager.MAX_TRANSFORMS - 1

        fun pages(width: Int, height: Int) = (width * height + PAGE - 1) / PAGE

        /** The row-major indices of the cells of mesh [page]. */
        fun cells(page: Int, width: Int, height: Int) = page * PAGE until minOf((page + 1) * PAGE, width * height)

        private fun cube(texture: ResourceLocation, size: Vec2i, u: Int, v: Int, x: Number, y: Number, z: Number, w: Number, h: Number, d: Number, face: Directions) =
            ModelCube(texture, size, Vec2i(u, v), Vec3f(x.toFloat(), y.toFloat(), z.toFloat()), Vec3f(w.toFloat(), h.toFloat(), d.toFloat()), faces = setOf(face))

        /**
         * The cells of a [width] by [height] painting in model pixels (X and Y flipped by [transform]): cell (i, j) holds its part of the [front]
         * sprite facing −Z, the whole back sprite facing +Z, and on the outer cells the top, bottom and side strips spanning the painting's depth.
         * A painting of more cells than [PAGE] is split into several meshes, [page] selecting one.
         */
        fun mesh(width: Int, height: Int, front: ResourceLocation = EntityMesh.PLACEHOLDER, page: Int = 0): BlockEntityModel {
            val frontSize = Vec2i(width * 16, height * 16)
            val backSize = Vec2i(16, 16)
            val cells = LinkedHashMap<String, ModelPart>()
            for (index in cells(page, width, height)) {
                val i = index % width
                val j = index / width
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
                val pages = 0 until pages(motif.width, motif.height)
                val names = pages.map { EntityModels.name("painting_${motif.width}x${motif.height}" + if (it == 0) "" else "_$it", "${front.namespace}/${front.path}") }
                Model(names, pages.map { mesh(motif.width, motif.height, front, it) })
            }
        }

        private fun register(loader: ModelLoader) {
            for (motif in loader.context.requireSession().registries.motif) model(motif).let { for ((name, mesh) in it.names.zip(it.meshes)) EntityModels.register(loader, name, mesh) }
        }

        val FACTORY = Factory<Painting>(Painting.identifier, extra = ::register) { r, e -> PaintingRenderer(r, e) }
    }
}
