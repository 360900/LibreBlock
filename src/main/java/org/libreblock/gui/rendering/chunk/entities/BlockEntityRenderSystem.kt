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

package org.libreblock.gui.rendering.chunk.entities

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.renderer.beam.BeamDrawer
import org.libreblock.gui.rendering.chunk.entities.renderer.end.EndCubeRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.sign.SignTextMeshCache
import org.libreblock.gui.rendering.chunk.entities.shader.BeamShader
import org.libreblock.gui.rendering.chunk.entities.shader.EndPortalShader
import org.libreblock.gui.rendering.chunk.entities.shader.SignTextShader
import org.libreblock.gui.rendering.entities.feature.block.BlockMeshBuilder
import org.libreblock.gui.rendering.entities.feature.block.MovingBlockShader
import org.libreblock.gui.rendering.entities.feature.item.ItemShader
import org.libreblock.gui.rendering.entities.feature.mesh.SharedMeshes
import org.libreblock.gui.rendering.models.block.state.render.BlockRender
import org.libreblock.gui.rendering.models.item.DisplayContext
import org.libreblock.gui.rendering.models.item.ItemModels
import org.libreblock.gui.rendering.models.item.ItemOwnerView
import org.libreblock.gui.rendering.models.item.ItemRenderState
import org.libreblock.gui.rendering.models.item.ItemStackDrawer
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.generic.LineShader
import org.libreblock.gui.rendering.skeletal.SkeletalBatch
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.protocol.network.session.play.tick.TickTimer
import java.util.EnumMap

/** Per context and session state shared by block entity renderers: shaders, partial tick and lighting. Dropped when the session leaves the context, as its shaders and fog belong to that session. */
class BlockEntityRenderSystem private constructor(val context: RenderContext) {
    private val session = context.sessionOrPreparing
    val block = context.system.shader.create(libreblock("entities/features/block"), ::MovingBlockShader)
    val item = ItemShader(context.system.shader.create(vertex = libreblock("entities/player/held_item.vsh"), fragment = libreblock("entities/features/block.fsh")))
    val beam = context.system.shader.create(libreblock("block_entities/beam"), ::BeamShader)
    internal val beacons = BeamDrawer.BeaconBatch(this)
    val portal = context.system.shader.create(libreblock("block_entities/end_portal"), ::EndPortalShader)
    val text = SignTextShader(context.system.shader)
    val line = context.system.shader.create(libreblock("generic/line"), ::LineShader)
    val signText = SignTextMeshCache()
    val itemMeshes = SharedMeshes(Mesh::dispose)
    private val fixedItems = EnumMap<DisplayContext, HashMap<ItemStack, FixedItem>>(DisplayContext::class.java)
    private var loaded = false

    /** The translucent draws of this frame, made after the sky and in every stage of improved transparency: models, then beam glows, then moving blocks. */
    val models = ArrayList<() -> Unit>()
    val glows = ArrayList<() -> Unit>()
    val movingBlocks = ArrayList<() -> Unit>()
    private var heads: HeadRun? = null
    private var headFrame = Any()

    private class HeadRun(val material: SkeletalBatch.Material) {
        val poses = ArrayList<FloatArray>()
    }

    /** Translucent heads retain submission order; only neighbouring draws of the same skin and mesh join. */
    internal fun head(material: SkeletalBatch.Material, instance: SkeletalInstance, packed: PackedInstance, light: LightLevel) {
        val run = heads?.takeIf { it.material == material } ?: HeadRun(material).also { run ->
            heads = run
            models += { context.skeletal.batch.drawPacked(run.material, run.poses) }
        }
        run.poses += packed.pack(material, instance, light, ChatColors.WHITE.rgb(), headFrame)
    }

    /** The unit cube with all six faces, for end portal and end gateway block-state forms. */
    private val cube = lazy { EndCubeRenderer.cube(context, Directions.VALUES.toSet())!!.apply { load() } }
    val endCube by cube
    private val outlineCube = lazy { BlockMeshBuilder(context).apply { EndCubeRenderer.outline(this, context.textures.whiteTexture.texture) }.bake().apply { load() } }
    val endCubeOutline by outlineCube

    /** The frame's world partial tick, 1 while the tick rate freezes the level. */
    val partial: Float get() = TickTimer.GAME.world()

    val gameTime: Long get() = context.session?.world?.time?.age ?: 0L

    fun beginFrame() {
        clearTranslucent()
        for (items in fixedItems.values) items.clear()
    }

    fun clearTranslucent() {
        models.clear()
        if (heads != null) {
            heads = null
            headFrame = Any()
        }
        glows.clear()
        beacons.clear()
        movingBlocks.clear()
    }

    /** Identical fixed stacks use one resolution and bounds calculation per frame. */
    internal fun fixedItem(models: ItemModels, stack: ItemStack, display: DisplayContext, owner: ItemOwnerView?, seed: Int): FixedItem? {
        if (!models.fixed(stack)) return null
        return fixedItems.getOrPut(display) { HashMap() }.getOrPut(stack) { FixedItem(models.resolve(stack, display, owner, seed)) }
    }

    internal class FixedItem(val state: ItemRenderState) {
        val bounds by lazy(LazyThreadSafetyMode.NONE, state::bounds)
    }

    fun load() {
        if (loaded) return
        block.load()
        item.load()
        beam.load()
        portal.load()
        text.load()
        line.load()
        loaded = true
        context.cameraOrNull?.matrix?.updateShaders()
    }

    /** Whether the local player is using a spyglass, in any view. */
    val usingSpyglass: Boolean
        get() {
            val player = context.session?.player ?: return false
            val hand = player.using?.hand ?: return false
            return player.items.inventory[hand]?.item?.identifier == SPYGLASS
        }

    /** Whether the local player is looking through a spyglass in first person. */
    val scoping: Boolean get() = usingSpyglass && context.camera.view.view is FirstPersonView

    fun camera(position: BlockPosition): Vec3f {
        val offset = context.camera.offset.offset
        return Vec3f(position.x - offset.x, position.y - offset.y, position.z - offset.z)
    }

    fun light(position: BlockPosition): LightLevel {
        val world = context.session?.world ?: return LightLevel.MAX
        val chunk = world.chunks[position.chunkPosition] ?: return LightLevel.MAX
        return chunk.light[position.inChunkPosition]
    }

    fun drawMovingBlock(mesh: Mesh, matrix: Mat4f, model: BlockRender?) {
        context.system.set(BlockEntityRenderLogic.pistonSettings(model))
        block.use()
        block.cutout = BlockEntityRenderLogic.pistonCutout(model)
        block.matrix = matrix
        ItemStackDrawer.drawMesh(mesh, context, matrix)
    }

    private fun unload() {
        clearTranslucent()
        fixedItems.clear()
        signText.dispose()
        itemMeshes.forget()
        if (cube.isInitialized()) cube.value.unload()
        if (outlineCube.isInitialized()) outlineCube.value.unload()
        for (shader in arrayOf<Shader>(block, item, beam, portal, text, line)) if (loaded) shader.unload() else context.system.shader.forget(shader.native)
    }

    companion object {
        private val SPYGLASS = minecraft("spyglass")
        private val lock = Any()

        // kept on the context, not in a static map: a system refers to its context, so it would keep it alive
        fun of(context: RenderContext): BlockEntityRenderSystem = synchronized(lock) {
            context.blockEntitySystem?.takeIf { it.session === context.sessionOrPreparing } ?: BlockEntityRenderSystem(context).also { context.blockEntitySystem?.unload(); context.blockEntitySystem = it }
        }

        /** Drops the system of [context] when its session leaves or the resources reload. It unloads its shaders itself: they load with the session's play shaders, but after a reload only on first use, when nothing records them. */
        fun unload(context: RenderContext) = synchronized(lock) {
            val system = context.blockEntitySystem
            context.blockEntitySystem = null
            system?.unload()
        }
    }
}
