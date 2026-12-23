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

package org.libreblock.gui.rendering.chunk.entities.renderer

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.MVec3f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.model.BlockStateForms
import org.libreblock.gui.rendering.chunk.entities.model.EndCubePass
import org.libreblock.gui.rendering.chunk.entities.renderer.end.EndCubeRenderer
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.entities.feature.block.BlockMeshBuilder
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.glint.GlintVertexConsumer.Companion.glint
import org.libreblock.gui.rendering.light.CardinalLights
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.models.item.DisplayContext
import org.libreblock.gui.rendering.models.item.ItemOwnerView
import org.libreblock.gui.rendering.models.item.ItemRenderState
import org.libreblock.gui.rendering.models.item.ItemRenderUtil.getModel
import org.libreblock.gui.rendering.models.item.ItemStackDrawer
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray

/** A block entity renderer that draws baked meshes: items, block models, beams and outlines. */
abstract class MeshBlockEntityRenderer<E : BlockEntity>(
    override val entity: E,
    protected val context: RenderContext,
) : BlockEntityRenderer {
    private val meshes = HashMap<Any, Pair<Any?, Mesh>>()
    protected var light = LightLevel.MAX
    protected val system get() = BlockEntityRenderSystem.of(context)

    override fun update(light: LightLevel) {
        this.light = light
    }

    override fun load() = Unit

    override fun unload() {
        for ((_, mesh) in meshes.values) mesh.dispose()
        meshes.clear()
        items.clear()
    }

    override fun drop() {
        context.queue += { unload() }
    }

    override fun draw() {
        system.load()
        draw(system)
    }

    protected abstract fun draw(system: BlockEntityRenderSystem)

    protected fun cameraMatrix(position: BlockPosition = entity.position) = MMat4f().apply { translateAssign(system.camera(position)) }

    /** Returns the loaded mesh stored in [slot], rebuilding it when [key] changes. */
    protected fun mesh(slot: Any, key: Any?, build: () -> Mesh?): Mesh? {
        val cached = meshes[slot]
        if (cached != null && cached.first == key) return cached.second
        cached?.second?.dispose()
        meshes -= slot
        val mesh = build() ?: return null
        mesh.load()
        meshes[slot] = Pair(key, mesh)
        return mesh
    }

    protected fun item(slot: Any, stack: ItemStack, display: DisplayPositions, owner: ItemOwnerView? = null, seed: Int = 0): ItemMesh? {
        val models = context.models.item.models
        if (models.loaded) return resolved(slot, stack, models.resolve(stack, DisplayContext.fromPosition(display), owner, seed))
        var item: ItemMesh? = null
        val key = ItemKey(stack.item, stack.count, stack.components, display)
        val cached = items[slot]
        if (cached != null && cached.first == key) return cached.second
        mesh(slot, key) {
            val model = stack.item.getModel(context.requireSession()) ?: return@mesh null
            val builder = BlockMeshBuilder(context)
            val bounds = BoundsConsumer(builder)
            model.render(Vec3f.EMPTY, bounds.glint(model.glint(stack, context.session?.tags)), stack, context.tints.getItemTint(stack))
            if (bounds.empty) return@mesh builder.drop().let { null }
            val placement = itemPlacement(model.getDisplay(display)?.let { Triple(it.translation, it.rotation, it.scale) })
            item = ItemMesh(builder.bake(), placement, bounds.transformed(placement))
            item.mesh
        } ?: run { items -= slot; return null }
        items[slot] = Pair(key, item!!)
        return item
    }

    private fun resolved(slot: Any, stack: ItemStack, state: ItemRenderState): ItemMesh? {
        var item: ItemMesh? = null
        val key = Pair(state.context, state.identity)
        val cached = items[slot]
        if (cached != null && cached.first == key) return cached.second
        mesh(slot, key) {
            if (state.empty) return@mesh null
            val builder = BlockMeshBuilder(context, emission = true)
            ItemStackDrawer.world(context, state, stack, Vec3f.EMPTY, builder, diffuse = true)
            val bounds = state.bounds()
            item = ItemMesh(builder.bake(), Mat4f(), Vec3f(bounds.minX, bounds.minY, bounds.minZ), Vec3f(bounds.maxX, bounds.maxY, bounds.maxZ), diffuse = true, translucent = ItemFeature.translucent(state), culled = ItemFeature.culled(state), zOffset = ItemFeature.zOffset(state), endCubes = builder.endCubes.toList())
            item.mesh
        } ?: run { items -= slot; return null }
        items[slot] = Pair(key, item!!)
        return item
    }

    private val items = HashMap<Any, Pair<Any, ItemMesh>>()

    protected fun drawBlock(mesh: Mesh, matrix: Mat4f, light: LightLevel, blending: Boolean = true) {
        context.system.reset(faceCulling = false, blending = blending)
        drawMesh(mesh, matrix, light)
    }

    protected fun drawBlock(mesh: Mesh, matrix: Mat4f, light: LightLevel, settings: RenderSettings, cutout: Float) {
        context.system.set(settings)
        drawMesh(mesh, matrix, light, cutout)
    }

    /** Draws [item] with the item shader: blended only with a translucent layer, its light raised by each quad's emission and, for resolved models, shaded by the level lights. */
    protected fun drawItem(item: ItemMesh, matrix: Mat4f, light: LightLevel) {
        context.system.reset(faceCulling = item.culled, blending = item.translucent)
        val shader = system.item
        shader.use()
        shader.matrix = if (item.zOffset) ItemFeature.layered(context, matrix) else matrix
        shader.light = light.index
        shader.diffuse = item.diffuse
        context.session?.world?.dimension?.let { shader.lights = CardinalLights.of(it) }
        ItemStackDrawer.drawMesh(item.mesh, context, matrix)
        EndCubeRenderer.drawItems(context, matrix, item.endCubes)
    }

    private fun drawMesh(mesh: Mesh, matrix: Mat4f, light: LightLevel, cutout: Float = 0.0f) {
        val shader = system.block
        shader.use()
        shader.cutout = cutout
        shader.matrix = matrix
        shader.tint = system.color(light)
        context.session?.world?.dimension?.let { shader.lights = CardinalLights.of(it) }
        mesh.draw()
        shader.cutout = 0.0f
    }

    /** Moving-block mesh for [state] at its [lookup] position; the biome is sampled at [biomePosition] (source for moving pistons). */
    protected fun blockMesh(slot: Any, state: BlockState, lookup: BlockPosition, biomePosition: BlockPosition = lookup): Mesh? {
        val key = BlockKey(state, lookup, biomePosition)
        return mesh(slot, key) {
            val model = state.block.model ?: state.model ?: return@mesh null
            val biome = context.session?.world?.biomes?.lookup(biomePosition)
            val builder = BlockMeshBuilder(context)
            builder.diffuse = true
            val bounds = BoundsConsumer(builder)
            model.render(bounds, state, context.tints.getMovingBlockTint(state, lookup, biome), null, null, BlockStateForms.modelRandom(state, lookup))
            if (bounds.empty) return@mesh builder.drop().let { null }
            builder.bake()
        }
    }

    private data class BlockKey(val state: BlockState, val lookup: BlockPosition, val biomePosition: BlockPosition)

    private data class ItemKey(val item: Any, val count: Int, val components: Any, val display: DisplayPositions)

    /** An item mesh; [diffuse] meshes leave their shade to the item shader, legacy meshes bake it and stay blended. */
    class ItemMesh(val mesh: Mesh, val placement: Mat4f, val min: Vec3f, val max: Vec3f, val diffuse: Boolean = false, val translucent: Boolean = true, val endCubes: List<EndCubePass> = emptyList(), val culled: Boolean = false, val zOffset: Boolean = false) {
        constructor(mesh: Mesh, placement: Mat4f, bounds: Pair<Vec3f, Vec3f>) : this(mesh, placement, bounds.first, bounds.second)
    }

    private class BoundsConsumer(val builder: BlockMeshBuilder) : BlockVertexConsumer {
        val min = MVec3f(Float.MAX_VALUE)
        val max = MVec3f(-Float.MAX_VALUE)
        val empty get() = min.x > max.x

        override fun ensureSize(primitives: Int) = builder.ensureSize(primitives)

        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
            for (index in positions.indices step 3) {
                val x = offset.x + positions[index]
                val y = offset.y + positions[index + 1]
                val z = offset.z + positions[index + 2]
                if (x < min.x) min.x = x
                if (y < min.y) min.y = y
                if (z < min.z) min.z = z
                if (x > max.x) max.x = x
                if (y > max.y) max.y = y
                if (z > max.z) max.z = z
            }
            builder.addQuad(offset, positions, uv, texture, light, tint, ao)
        }

        fun transformed(matrix: Mat4f): Pair<Vec3f, Vec3f> {
            val min = MVec3f(Float.MAX_VALUE)
            val max = MVec3f(-Float.MAX_VALUE)
            for (corner in 0 until 8) {
                val point = transform(matrix, if (corner and 1 == 0) this.min.x else this.max.x, if (corner and 2 == 0) this.min.y else this.max.y, if (corner and 4 == 0) this.min.z else this.max.z)
                min.x = minOf(min.x, point.x); min.y = minOf(min.y, point.y); min.z = minOf(min.z, point.z)
                max.x = maxOf(max.x, point.x); max.y = maxOf(max.y, point.y); max.z = maxOf(max.z, point.z)
            }
            return Pair(min.unsafe, max.unsafe)
        }
    }

    companion object {

        fun translation(offset: Vec3f): Mat4f = MMat4f().apply { translateAssign(offset) }.unsafe

        /** Item model placement: the display translation, rotation and scale, then the model centered on the origin. */
        fun itemPlacement(display: Triple<Vec3f, Vec3f, Vec3f>?): Mat4f = MMat4f().apply {
            if (display != null) {
                translateAssign(display.first)
                rotateRadAssign(display.second)
                scaleAssign(display.third)
            }
            translateAssign(Vec3f(-0.5f))
        }.unsafe

        fun transform(matrix: Mat4f, x: Float, y: Float, z: Float) = Vec3f(
            matrix[0, 0] * x + matrix[0, 1] * y + matrix[0, 2] * z + matrix[0, 3],
            matrix[1, 0] * x + matrix[1, 1] * y + matrix[1, 2] * z + matrix[1, 3],
            matrix[2, 0] * x + matrix[2, 1] * y + matrix[2, 2] * z + matrix[2, 3],
        )
    }
}
