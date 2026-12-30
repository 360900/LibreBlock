/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.entities.feature.item

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.chunk.entities.model.EndCubeEffect
import org.libreblock.gui.rendering.chunk.entities.model.EndCubePass
import org.libreblock.gui.rendering.chunk.entities.renderer.MeshBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.end.EndCubeRenderer
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.feature.OutlinedMeshFeature
import org.libreblock.gui.rendering.entities.feature.block.BlockMeshBuilder
import org.libreblock.gui.rendering.entities.feature.block.OutlineBlockShader
import org.libreblock.gui.rendering.entities.feature.mesh.MeshedFeature
import org.libreblock.gui.rendering.entities.feature.mesh.SharedMeshes
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.renderer.item.ItemCluster
import org.libreblock.gui.rendering.entities.visibility.ContentCulling
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.glint.GlintVertexConsumer.Companion.glint
import org.libreblock.gui.rendering.light.CardinalLights
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.models.item.DisplayContext
import org.libreblock.gui.rendering.models.item.EntityItemOwner
import org.libreblock.gui.rendering.models.item.ItemLayerRenderType
import org.libreblock.gui.rendering.models.item.ItemOwnerView
import org.libreblock.gui.rendering.models.item.ItemRenderState
import org.libreblock.gui.rendering.models.item.ItemRenderUtil.getModel
import org.libreblock.gui.rendering.models.item.ItemStackDrawer
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.gui.rendering.system.base.RenderingCapabilities
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.MeshStates
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import kotlin.time.Duration

/**
 * An item model resolved at [display] (no display transform when null). With [many] the item cluster of
 * rendering/entity-models behavior 90 is drawn; with [lift] the model is raised by minus its bounding box minimum Y plus 0.0625.
 */
open class ItemFeature(
    renderer: EntityRenderer<*>,
    stack: ItemStack?,
    display: DisplayPositions?,
    val many: Boolean = true,
    val lift: Boolean = false,
) : MeshedFeature<Mesh>(renderer), OutlinedMeshFeature {
    private var matrix = MMat4f()

    /** When set, the light of the item instead of the entity light, such as a content light. */
    var light: LightLevel? = null
    private var zOffset = false
    private var identity: List<Any?>? = null
    var hasLayers = false
        private set
    /** An equal stack replaces the old object too: item conditions compare stacks by identity. */
    var stack: ItemStack? = stack
        set(value) {
            val changed = field != value
            field = value
            if (changed) unload = true
        }
    var display: DisplayPositions? = display
        set(value) {
            if (field == value) return
            field = value
            unload = true
        }

    /** The model's bounding box minimum Y after the display transform, set when the mesh is built. */
    var minY = 0.0f
        private set

    /** When set, the camera-relative entity matrix used instead of the renderer matrix. */
    var transform: MMat4f? = null

    /** The model has layers but nothing to draw, so it gets no mesh. */
    private var blank = false
    private var resolved = false
    private var radius = Float.MAX_VALUE
    private var hidden = false
    private var translucent = true
    private var blended = true
    private var endCubes: List<EndCubePass> = emptyList()
    private var outlineMesh: Mesh? = null
    private var outlineKey: List<Any?>? = null
    private var culled = false

    override val layer get() = if (translucent) EntityLayer.TranslucentBlocks else EntityLayer.Opaque
    override val run get() = if (translucent) 1 else 0

    override fun update(delta: Duration) {
        super.update(delta)

        val state = updateState()
        if (unload) blank = false
        enqueueUnload()
        if (this.mesh == null) {
            val stack = this.stack ?: return unload()
            if (!blank) createMesh(stack, state)
        }
        updateMatrix()
    }

    protected open fun owner(): ItemOwnerView = EntityItemOwner(renderer.entity)

    private fun updateState(): ItemRenderState? {
        val models = renderer.renderer.context.models.item.models
        val context = display?.let(DisplayContext::fromPosition) ?: DisplayContext.NONE
        val state = stack?.let { models.resolve(it, context, owner(), seed(renderer.entity.id, renderer.entity is LivingEntity, context)) }
        hasLayers = state != null && !state.empty
        zOffset = ItemFeature.zOffset(state)
        if (!models.loaded) return null // legacy model drawing
        if (state != null && state.identity != identity) {
            identity = state.identity
            unload = true
        }
        return state
    }

    private fun createMesh(stack: ItemStack, resolved: ItemRenderState?) {
        if (resolved != null) return createResolvedMesh(stack, resolved)
        val session = renderer.renderer.session
        val model = stack.item.getModel(session) ?: return
        val display = this.display?.let { model.getDisplay(it) }
        val base = MMat4f(MeshBlockEntityRenderer.itemPlacement(display?.let { Triple(it.translation, it.rotation, it.scale) }))
        val mesh = BlockMeshBuilder(renderer.renderer.context)
        this.resolved = false
        radius = Float.MAX_VALUE
        translucent = true
        blended = true
        endCubes = emptyList()
        clearOutline()
        culled = false
        val consumer = mesh.glint(model.glint(stack, session.tags))
        val tint = renderer.renderer.context.tints.getItemTint(stack, renderer.entity as? LivingEntity)

        val bounds = Bounds(null, base.unsafe)
        model.render(Vec3f.EMPTY, bounds, stack, tint)
        this.minY = if (bounds.empty) 0.0f else bounds.minY

        val amount = if (many) ItemCluster.amount(stack.count) else 1
        val seed = if (amount > 1) ItemCluster.seed(session.registries.item.getId(stack.item), ItemCluster.damage(stack)) else 0L
        for (offset in ItemCluster.offsets(amount, bounds.depth, seed)) {
            val matrix = MMat4f().apply { translateAssign(offset) } * base
            model.render(Vec3f.EMPTY, Bounds(consumer, matrix.unsafe), stack, tint)
        }
        endCubes = mesh.endCubes.toList()

        this.mesh = mesh.bakeOrNull()
        blank = this.mesh == null
    }

    private fun createResolvedMesh(stack: ItemStack, state: ItemRenderState) {
        if (state.empty) return // an empty model draws nothing
        resolved = true
        translucent = translucent(state)
        blended = blended(state)
        culled = culled(state)
        val model = shared(renderer.renderer, stack, state, many)
        minY = model.minY
        endCubes = model.endCubes
        radius = model.radius
        clearOutline()
        identity = state.identity
        this.mesh = model.mesh
        blank = this.mesh == null
    }

    private fun updateMatrix() {
        val matrix = this.matrix
        matrix.set((transform ?: renderer.matrix).unsafe)
        if (lift) matrix.translateYAssign(ItemCluster.modelLift(minY))
    }

    override fun collect(drawer: EntityDrawer) {
        if (mesh != null && !hidden) super.collect(drawer)
    }

    override fun compute() {
        hidden = renderer.cullsContent && !ContentCulling.visible(renderer.renderer.context, matrix.unsafe, radius)
    }

    override fun draw(mesh: Mesh) {
        val context = renderer.renderer.context
        context.system.set(settings(blended, culled))
        val view = if (zOffset) layered(context, matrix.unsafe) else matrix.unsafe
        if (!ItemStackDrawer.drawPack(context, mesh, view, view, light ?: renderer.light, blended, culled, resolved = resolved)) draw(mesh, view)
        EndCubeRenderer.drawItems(context, matrix.unsafe, endCubes)
    }

    private fun draw(mesh: Mesh, view: Mat4f) {
        val shader = renderer.renderer.features.block.item
        shader.use()
        shader.matrix = view
        shader.light = (light ?: renderer.light).index
        shader.diffuse = resolved
        shader.lights = CardinalLights.of(renderer.entity.session.world.dimension)
        ItemStackDrawer.drawMesh(mesh, renderer.renderer.context, view)
    }

    override fun drawOutline(shader: OutlineBlockShader) {
        val mesh = mesh?.takeIf { it.state == MeshStates.LOADED } ?: return
        shader.matrix = matrix.unsafe
        renderer.renderer.context.system[RenderingCapabilities.FACE_CULLING] = settings(blended, culled).faceCulling
        mesh.draw()
        if (endCubes.isEmpty()) return
        val context = renderer.renderer.context
        val key = listOf<Any?>(endCubes)
        if (outlineKey != key || outlineMesh == null) {
            clearOutline()
            val builder = BlockMeshBuilder(context)
            for (pass in endCubes) EndCubeRenderer.outline(builder, context.textures.whiteTexture.texture, pass.matrix)
            val outline = builder.bake().apply { load() }
            outlineMesh = outline
            outlineKey = key
        }
        outlineMesh?.draw()
    }

    private fun clearOutline() {
        val old = outlineMesh ?: return
        outlineMesh = null
        outlineKey = null
        renderer.renderer.queue += { old.dispose() }
    }

    override fun unload() {
        super.unload()
        blank = false
        endCubes = emptyList()
        clearOutline()
    }

    /** Forwards quads transformed by [matrix] to [target], recording the minimum Y and the Z size of their bounding box. */
    private class Bounds(val target: BlockVertexConsumer?, val matrix: Mat4f) : BlockVertexConsumer {
        var empty = true
        var minY = Float.MAX_VALUE
        var minZ = Float.MAX_VALUE
        var maxZ = -Float.MAX_VALUE
        val depth get() = if (empty) 0.0f else maxZ - minZ

        override fun ensureSize(primitives: Int) = target?.ensureSize(primitives) ?: Unit

        override fun addEndCube(matrix: Mat4f, effect: EndCubeEffect): Boolean {
            return target?.addEndCube(MMat4f(this.matrix).apply { this *= matrix }.unsafe, effect) ?: false
        }

        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
            val transformed = FloatArray(positions.size)
            for (i in 0 until positions.size / Vec3f.LENGTH) {
                val index = i * Vec3f.LENGTH
                val vertex = matrix * Vec3f(offset.x + positions[index], offset.y + positions[index + 1], offset.z + positions[index + 2])
                transformed[index] = vertex.x; transformed[index + 1] = vertex.y; transformed[index + 2] = vertex.z
                empty = false
                if (vertex.y < minY) minY = vertex.y
                if (vertex.z < minZ) minZ = vertex.z
                if (vertex.z > maxZ) maxZ = vertex.z
            }
            target?.addQuad(Vec3f.EMPTY, transformed, uv, texture, light, tint, ao)
        }
    }

    companion object {
        /** Whether a layer is translucent, so the item draws after the name tags and texts; other items draw with the solid models. */
        fun translucent(state: ItemRenderState) = state.layers.any { it.renderType == ItemLayerRenderType.TRANSLUCENT || it.specialModel?.translucent == true }

        /** Whether the item draws with blending: translucent layers, and special models that are translucent or have banner or shield patterns. */
        fun blended(state: ItemRenderState) = state.layers.any { it.renderType == ItemLayerRenderType.TRANSLUCENT || it.specialModel?.blended == true }

        /** The item pipelines cull back faces unless a special model's render type does not. */
        fun culled(state: ItemRenderState) = state.layers.none { it.specialModel?.culled == false }

        private data class Key(val stack: ItemStack, val context: DisplayContext, val identity: List<Any?>, val many: Boolean)

        /** The model of [stack] in [state], shared by all entities that show the same one. */
        fun shared(renderer: EntitiesRenderer, stack: ItemStack, state: ItemRenderState, many: Boolean) =
            shared(renderer.context, renderer.meshes, stack, state, many)

        fun shared(context: RenderContext, meshes: SharedMeshes, stack: ItemStack, state: ItemRenderState, many: Boolean = false) = meshes.get(Key(stack, state.context, state.identity, many)) {
            val mesh = BlockMeshBuilder(context, emission = true)
            val bounds = state.bounds()
            val amount = if (many) ItemCluster.amount(stack.count) else 1
            val seed = if (amount > 1) ItemCluster.seed(context.requireSession().registries.item.getId(stack.item), ItemCluster.damage(stack)) else 0L
            for (offset in ItemCluster.offsets(amount, bounds.sizeZ, seed)) {
                ItemStackDrawer.world(context, state, stack, offset, mesh, diffuse = true)
            }
            val endCubes = mesh.endCubes.toList()
            val radius = mesh.radius()
            SharedMeshes.Model(mesh.bakeOrNull(), endCubes, bounds.minY, radius)
        }

        fun zOffset(state: ItemRenderState?) = state?.layers?.any { it.special?.path == "head" } == true

        fun layered(context: RenderContext, matrix: Mat4f): Mat4f {
            val camera = context.camera
            return MMat4f(CameraUtil.layering(1.0f, Vec3f(camera.view.view.eyePosition - camera.offset.offset))).apply { this *= matrix }.unsafe
        }

        /** First-person matrices are already eye-relative, so scaling in view space is the same bias as the camera-centred world form above. */
        fun layered(matrix: Mat4f): Mat4f = MMat4f(CameraUtil.layering(1.0f, perspective = true)).apply { this *= matrix }.unsafe

        private val CULLED_OPAQUE by lazy { EntityLayer.Opaque.settings.copy(faceCulling = true) }
        private val CULLED_TRANSLUCENT by lazy { EntityLayer.TranslucentBlocks.settings.copy(faceCulling = true) }

        fun settings(translucent: Boolean, culled: Boolean) = when {
            !culled -> if (translucent) EntityLayer.TranslucentBlocks.settings else EntityLayer.Opaque.settings
            translucent -> CULLED_TRANSLUCENT
            else -> CULLED_OPAQUE
        }

        /** Held and worn items of a living entity add the display context index to the entity id. */
        fun seed(id: Int?, living: Boolean, context: DisplayContext) = (id ?: 0) + if (living) context.index else 0
    }
}
