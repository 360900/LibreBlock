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
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.decoration.GlowItemFrame
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.map.MapRecord
import org.libreblock.gui.rendering.chunk.entities.model.EndCubePass
import org.libreblock.gui.rendering.chunk.entities.renderer.MeshBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.end.EndCubeRenderer
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.gui.rendering.entities.feature.DrawableEntityRenderFeature
import org.libreblock.gui.rendering.entities.feature.FeatureDrawable
import org.libreblock.gui.rendering.entities.feature.OutlinedMeshFeature
import org.libreblock.gui.rendering.entities.feature.block.BlockMeshBuilder
import org.libreblock.gui.rendering.entities.feature.block.OutlineBlockShader
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.feature.mesh.SharedMeshes
import org.libreblock.gui.rendering.entities.model.code.EntityLight
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.glint.GlintVertexConsumer.Companion.glint
import org.libreblock.gui.rendering.light.CardinalLights
import org.libreblock.gui.rendering.map.MapGeometry
import org.libreblock.gui.rendering.models.block.BlockModel
import org.libreblock.gui.rendering.models.block.state.baked.BakedModel
import org.libreblock.gui.rendering.models.block.state.apply.SingleBlockStateApply
import org.libreblock.gui.rendering.models.item.DisplayContext
import org.libreblock.gui.rendering.models.item.EntityItemOwner
import org.libreblock.gui.rendering.models.item.ItemRenderUtil.getModel
import org.libreblock.gui.rendering.models.item.ItemStackDrawer
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.gui.rendering.models.raw.display.ModelDisplay
import org.libreblock.gui.rendering.system.base.RenderingCapabilities
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.MeshStates
import kotlin.time.Duration

class ItemFrameRenderer<E : ItemFrame>(
    renderer: EntitiesRenderer,
    entity: E,
    val isGlow: Boolean = entity is GlowItemFrame,
) : EntityRenderer<E>(renderer, entity) {
    private val frameFeature = ItemFrameFeature(this).register()

    override val renderOffset: Vec3f get() = renderOffset(entity.facing)

    /** rendering/entity-models behavior 85 and edge case 22: an invisible frame drops only its frame model, its item or map still draws. */
    override fun isHidden() = false

    override fun updateMatrix(delta: Duration) {
        val offset = renderer.context.camera.offset.offset
        val pos = entity.renderInfo.position
        matrix.apply {
            clearAssign()
            place(this, Vec3f((pos.x - offset.x).toFloat(), (pos.y - offset.y).toFloat(), (pos.z - offset.z).toFloat()), entity.facing, display?.transform)
        }
    }

    fun packedEntityLight() = EntityLight.pack(light)

    private class ItemFrameFeature(
        private val frameRenderer: ItemFrameRenderer<*>,
    ) : DrawableEntityRenderFeature(frameRenderer), OutlinedMeshFeature {
        /** The content's layer, that of the item's render type: opaque for a cutout or solid item, else translucent (maps, legacy models and no item). */
        override val layer get() = if (itemTranslucent) EntityLayer.TranslucentBlocks else EntityLayer.Opaque

        /** The frame model is solid whatever it holds; the alpha of its textures never blends. */
        private val model = object : FeatureDrawable {
            override val sort = this::class.java.hashCode()
            override val distance2 get() = this@ItemFrameFeature.distance2
            override fun draw() = drawFrame()
        }

        private var frameMesh: Mesh? = null
        private var frameMeshMapVariant: Boolean? = null
        private var itemMesh: Mesh? = null
        private var itemMeshKey: Any? = null
        private var itemOutlineMesh: Mesh? = null
        private var itemOutlineKey: Any? = null
        private var itemDiffuse = false
        private var itemTranslucent = true
        private var itemBlended = true
        private var itemCulled = false
        private var itemZOffset = false
        private var itemDisplayMatrix: Mat4f = Mat4f.EMPTY
        private var itemEndCubes: List<EndCubePass> = emptyList()

        private val frameModelMatrix = MMat4f()
        private val contentMatrix = MMat4f()
        private var stale = false
        private var activeMapId: Int? = null
        private var activeMapRecord: MapRecord? = null
        private var activeItem: ItemStack? = null

        override fun invalidate() {
            super.invalidate()
            stale = true
        }

        override fun update(delta: Duration) {
            if (stale) {
                stale = false
                unloadFrameMesh()
                unloadItemMesh()
                frameMeshMapVariant = null
                itemMeshKey = null
            }
            val entity = frameRenderer.entity
            val invisible = frameRenderer.isInvisible
            val stack = entity.item
            val mapId = stack?.components?.mapId
            val record = mapId?.let { frameRenderer.renderer.session.world.maps[it] }
            val showingMap = mapId != null && record != null

            activeMapId = if (showingMap) mapId else null
            activeMapRecord = if (showingMap) record else null
            activeItem = if (!showingMap) stack else null

            if (showingMap) {
                frameRenderer.renderer.session.world.maps.textures.extract(mapId!!, record!!)
            }

            if (!invisible && frameMeshMapVariant != showingMap) {
                unloadFrameMesh()
                frameMeshMapVariant = showingMap
                val baked = getFrameModel(frameRenderer.isGlow, showingMap)
                if (baked != null) {
                    frameMesh = frameRenderer.renderer.meshes.get(baked) { SharedMeshes.Model(BlockMeshBuilder(frameRenderer.renderer.context).apply { frame(this, baked) }.bakeOrNull()) }.mesh
                }
            } else if (invisible && frameMesh != null) {
                unloadFrameMesh()
                frameMeshMapVariant = null
            }

            val models = frameRenderer.renderer.context.models.item.models
            val state = activeItem?.takeIf { models.loaded }?.let { models.resolve(it, DisplayContext.FIXED, EntityItemOwner(entity), entity.id ?: 0) }
            val key = state?.let { Pair(activeItem, it.identity) } ?: activeItem
            if (key != itemMeshKey) {
                unloadItemMesh()
                itemMeshKey = key
                val itemStack = activeItem
                itemDiffuse = state != null
                itemTranslucent = state == null || ItemFeature.translucent(state)
                itemBlended = state == null || ItemFeature.blended(state)
                itemEndCubes = emptyList()
                itemCulled = state != null && ItemFeature.culled(state)
                itemZOffset = ItemFeature.zOffset(state)
                if (itemStack != null && state != null) {
                    itemDisplayMatrix = Mat4f()
                    if (!state.empty) {
                        val shared = ItemFeature.shared(frameRenderer.renderer, itemStack, state, many = false)
                        itemMesh = shared.mesh
                        itemEndCubes = shared.endCubes
                    }
                } else if (itemStack != null) {
                    val model = itemStack.item.getModel(frameRenderer.renderer.session)
                    if (model != null) {
                        itemDisplayMatrix = itemPlacement(model.getDisplay(DisplayPositions.FIXED))
                        val builder = BlockMeshBuilder(frameRenderer.renderer.context)
                        val tint = frameRenderer.renderer.context.tints.getItemTint(itemStack)
                        model.render(Vec3f.EMPTY, builder.glint(model.glint(itemStack, frameRenderer.renderer.session.tags)), itemStack, tint)
                        itemMesh = builder.bakeOrNull()
                        itemEndCubes = builder.endCubes.toList()
                    }
                }
            }

            frameModelMatrix.set(frameRenderer.layer(frameRenderer.matrix, PaintingRenderer.FORWARD).unsafe)
            frameModelMatrix.translateAssign(-0.5f, -0.5f, -0.5f)

            contentMatrix.set(frameRenderer.matrix.unsafe)
            if (showingMap) {
                applyMapContentTransform(contentMatrix, entity.itemRotation, invisible)
            } else if (activeItem != null) {
                applyItemContentTransform(contentMatrix, entity.itemRotation, invisible)
                contentMatrix *= itemDisplayMatrix
            }
        }

        override fun collect(drawer: EntityDrawer) {
            if (frameMesh != null && !frameRenderer.isInvisible) drawer += model
            super.collect(drawer)
        }

        private fun drawFrame() {
            val mesh = frameMesh ?: return
            if (mesh.state == MeshStates.PREPARING) mesh.load()
            val context = frameRenderer.renderer.context
            context.system.set(model.layer.settings)
            val shader = frameRenderer.renderer.features.block.shader
            shader.use()
            shader.matrix = frameModelMatrix.unsafe
            shader.tint = MapGeometry.lightColor(context.light.map.buffer, frameRenderer.packedEntityLight())
            shader.lights = CardinalLights.of(frameRenderer.entity.session.world.dimension)
            mesh.draw()
        }

        override fun draw() {
            val context = frameRenderer.renderer.context
            val entityLight = frameRenderer.packedEntityLight()

            val mapId = activeMapId
            val record = activeMapRecord
            if (mapId != null && record != null) {
                val mapLight = if (frameRenderer.isGlow) MapGeometry.GLOW_FRAME_MAP_LIGHT else entityLight
                context.mapDrawer?.draw(
                    matrix = contentMatrix.unsafe,
                    viewProjection = null,
                    packedLight = mapLight,
                    mapId = mapId,
                    record = record,
                    frameOnly = true,
                    handBackground = false,
                )
                return
            }

            val iMesh = itemMesh
            if (iMesh != null && activeItem != null) {
                if (iMesh.state == MeshStates.PREPARING) iMesh.load()
                context.system.set(ItemFeature.settings(itemBlended, itemCulled))
                val itemLight = (if (frameRenderer.isGlow) MapGeometry.FULL_BRIGHT_LIGHT else entityLight).let { LightLevel((it ushr 4) and 0xF, (it ushr 20) and 0xF) }
                val matrix = if (itemZOffset) ItemFeature.layered(context, contentMatrix.unsafe) else contentMatrix.unsafe
                if (!ItemStackDrawer.drawPack(context, iMesh, matrix, contentMatrix.unsafe, itemLight, itemBlended, itemCulled, resolved = itemDiffuse)) {
                    val shader = frameRenderer.renderer.features.block.item
                    shader.use()
                    shader.matrix = matrix
                    shader.light = itemLight.index
                    shader.diffuse = itemDiffuse
                    shader.lights = CardinalLights.of(frameRenderer.entity.session.world.dimension)
                    ItemStackDrawer.drawMesh(iMesh, context, contentMatrix.unsafe)
                }
                EndCubeRenderer.drawItems(context, contentMatrix.unsafe, itemEndCubes)
            }
        }

        override fun drawOutline(shader: OutlineBlockShader) {
            val context = frameRenderer.renderer.context
            val frame = frameMesh?.takeIf { it.state == MeshStates.LOADED && !frameRenderer.isInvisible }
            if (frame != null) {
                shader.matrix = frameModelMatrix.unsafe
                context.system[RenderingCapabilities.FACE_CULLING] = layer.settings.faceCulling
                frame.draw()
            }
            activeItem ?: return
            val mesh = itemMesh?.takeIf { it.state == MeshStates.LOADED } ?: return
            shader.matrix = contentMatrix.unsafe
            context.system[RenderingCapabilities.FACE_CULLING] = ItemFeature.settings(itemBlended, itemCulled).faceCulling
            mesh.draw()
            if (itemEndCubes.isEmpty()) return
            if (itemOutlineKey !== itemEndCubes || itemOutlineMesh == null) {
                clearItemOutline()
                val builder = BlockMeshBuilder(context)
                for (pass in itemEndCubes) EndCubeRenderer.outline(builder, context.textures.whiteTexture.texture, pass.matrix)
                itemOutlineMesh = builder.bake().apply { load() }
                itemOutlineKey = itemEndCubes
            }
            itemOutlineMesh?.draw()
        }

        private fun unloadFrameMesh() {
            val mesh = frameMesh ?: return
            frameMesh = null
            frameRenderer.renderer.queue += { mesh.dispose() }
        }

        private fun unloadItemMesh() {
            clearItemOutline()
            val mesh = itemMesh ?: return
            itemMesh = null
            frameRenderer.renderer.queue += { mesh.dispose() }
        }

        private fun clearItemOutline() {
            val old = itemOutlineMesh ?: return
            itemOutlineMesh = null
            itemOutlineKey = null
            frameRenderer.renderer.queue += { old.dispose() }
        }

        override fun unload() {
            unloadFrameMesh()
            unloadItemMesh()
            frameMeshMapVariant = null
            itemMeshKey = null
            itemZOffset = false
            itemEndCubes = emptyList()
        }
    }

    companion object : RegisteredEntityModelFactory<ItemFrame>, Identified {
        override val identifier get() = ItemFrame.identifier

        private var regularFrame: SingleBlockStateApply? = null
        private var regularFrameMap: SingleBlockStateApply? = null
        private var glowFrame: SingleBlockStateApply? = null
        private var glowFrameMap: SingleBlockStateApply? = null

        override fun register(loader: ModelLoader) {
            regularFrame = loadModel(loader, "block/item_frame")
            regularFrameMap = loadModel(loader, "block/item_frame_map")
            glowFrame = loadModel(loader, "block/glow_item_frame")
            glowFrameMap = loadModel(loader, "block/glow_item_frame_map")
        }

        private fun loadModel(loader: ModelLoader, name: String): SingleBlockStateApply? {
            val model = loader.block.loadUsed(minecraft(name)) ?: return null
            return SingleBlockStateApply(if (model.nameless) BlockModel.MISSING.copy() else model).apply { load(loader.context.textures) }
        }

        fun getFrameModel(isGlow: Boolean, mapVariant: Boolean): BakedModel? {
            val apply = when {
                isGlow && mapVariant -> glowFrameMap
                isGlow -> glowFrame
                mapVariant -> regularFrameMap
                else -> regularFrame
            }
            return apply?.bake()
        }

        /** The faces of [model], lit by their normal after the frame's rotation; a face with a shade of its own keeps that one. */
        fun frame(builder: BlockMeshBuilder, model: BakedModel) {
            for (side in model.faces) for (face in side) {
                builder.diffuse = !face.shadeOverridden
                if (face.shadeOverridden) face.render(Vec3f.EMPTY, builder, null, null, null) else face.renderUnshaded(Vec3f.EMPTY, builder, null)
            }
        }

        fun facingAngles(facing: Directions): Pair<Float, Float> = when (facing) {
            Directions.UP -> -90.0f to 180.0f
            Directions.DOWN -> 90.0f to 180.0f
            Directions.NORTH -> 0.0f to 0.0f
            Directions.SOUTH -> 0.0f to 180.0f
            Directions.WEST -> 0.0f to 90.0f
            Directions.EAST -> 0.0f to -90.0f
        }

        /** The render offset added to the frame's render position: 0.3 blocks along the horizontal facing step and −0.25 vertically. */
        fun renderOffset(facing: Directions) = Vec3f(facing.vector.x * 0.3f, -0.25f, facing.vector.z * 0.3f)

        /** The render [position] moved by the [renderOffset], the offset subtracted again by the frame renderer, then [applyFramePlacement]. */
        fun place(matrix: MMat4f, position: Vec3f, facing: Directions, display: Mat4f? = null) {
            val render = renderOffset(facing)
            matrix.translateAssign(position.x + render.x, position.y + render.y, position.z + render.z)
            matrix.translateAssign(-render.x, -render.y, -render.z)
            if (display != null) matrix *= display
            applyFramePlacement(matrix, facing)
        }

        fun applyFramePlacement(matrix: MMat4f, facing: Directions) {
            val step = facing.vector
            matrix.translateAssign(step.x * 0.46875f, step.y * 0.46875f, step.z * 0.46875f)
            val (xRot, yRot) = facingAngles(facing)
            if (xRot != 0.0f) matrix.rotateXAssign(xRot.rad)
            if (yRot != 0.0f) matrix.rotateYAssign(yRot.rad)
        }

        /** The fixed display context transform of the framed item's model, then −0.5 on each axis to centre the model. */
        fun itemPlacement(display: ModelDisplay?) = MeshBlockEntityRenderer.itemPlacement(display?.let { Triple(it.translation, it.rotation, it.scale) })

        fun mapRotationDegrees(itemRotation: Int): Float = (((itemRotation % 4) + 4) % 4) * 90.0f

        fun applyMapContentTransform(matrix: MMat4f, itemRotation: Int, invisible: Boolean) {
            val zOffset = if (invisible) 0.5f else 0.4375f
            matrix.translateAssign(0.0f, 0.0f, zOffset)
            matrix.rotateZAssign((mapRotationDegrees(itemRotation) + 180.0f).rad)
            matrix.scaleAssign(1.0f / 128.0f)
            matrix.translateAssign(-64.0f, -64.0f, -1.0f)
        }

        fun applyItemContentTransform(matrix: MMat4f, itemRotation: Int, invisible: Boolean) {
            val zOffset = if (invisible) 0.5f else 0.4375f
            matrix.translateAssign(0.0f, 0.0f, zOffset)
            matrix.rotateZAssign((itemRotation * 45.0f).rad)
            matrix.scaleAssign(0.5f)
        }

        fun shouldDrawAsMap(stack: ItemStack?, maps: org.libreblock.data.world.map.WorldMaps): Boolean {
            val id = stack?.components?.mapId ?: return false
            return maps[id] != null
        }

        override fun create(renderer: EntitiesRenderer, entity: ItemFrame) = ItemFrameRenderer(renderer, entity, isGlow = false)
    }

    object GlowFactory : RegisteredEntityModelFactory<GlowItemFrame>, Identified {
        override val identifier get() = GlowItemFrame.identifier
        override fun register(loader: ModelLoader) = ItemFrameRenderer.register(loader)
        override fun create(renderer: EntitiesRenderer, entity: GlowItemFrame) = ItemFrameRenderer(renderer, entity, isGlow = true)
    }
}
