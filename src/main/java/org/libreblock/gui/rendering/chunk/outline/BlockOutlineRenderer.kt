/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.chunk.outline

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.block.BeaconBlockEntity
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.EnchantingTableBlockEntity
import org.libreblock.data.entities.block.container.ChiseledBookshelfBlockEntity
import org.libreblock.data.entities.block.container.ContainerBlockEntity
import org.libreblock.data.entities.block.container.LecternBlockEntity
import org.libreblock.data.entities.block.container.storage.EnderChestBlockEntity
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.predicates.AdventurePredicates
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.blocks.shapes.shapeProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.blocks.types.properties.shape.outline.resolveOutlineShape
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.breaking.BreakingOverlayLogic
import org.libreblock.gui.rendering.chunk.outline.BlockOutlineLogic.Phase
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.shader.generic.LineShader
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.system.base.layer.LayerTransparency
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.layer.TranslucentLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.ScreenLineMeshBuilder
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.input.interaction.InteractionComponents

class BlockOutlineRenderer(
    val session: PlaySession,
    override val context: RenderContext,
) : WorldRenderer, AsyncRenderer, ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    override val layers = LayerSettings()
    private val profile = context.environment.profiles.block.outline
    private val shader = context.system.shader.create(libreblock("generic/line"), ::LineShader)

    private class Outline(val key: Any, val mesh: Mesh, val collision: Mesh?, lines: () -> FloatArray, val translucent: Boolean, val highContrast: Boolean) {
        /** The ends of its lines, for the shaders of a resource pack */
        val lines by lazy(LazyThreadSafetyMode.NONE, lines)
    }

    private var outline: Outline? = null
    private var next: Outline? = null
    private var unload = false
    private var reload = false

    override fun unload() {
        for (outline in listOfNotNull(outline, next)) {
            outline.mesh.dispose()
            outline.collision?.dispose()
        }
        outline = null
        next = null
    }

    override fun registerLayers() {
        for ((phase, layer) in PHASES) layers.register(layer, shader, { draw(phase) }, skip = { skip(phase) })
    }

    override fun init(latch: AbstractLatch) {
        this.profile::enabled.observe(this) { reload = true }
        this.profile::highContrast.observe(this) { reload = true }
        this.profile::collisions.observe(this) { reload = true }
        this.profile::outlineColor.observe(this) { reload = true }
        this.profile::debugColors.observe(this) { reload = true }
        this.profile::collisionColor.observe(this) { reload = true }
        this.profile::highContrast.observe(this) { reload = true }
    }

    override fun postInit(latch: AbstractLatch) {
        shader.load()
    }

    private fun skip(phase: Phase): Boolean {
        val outline = outline ?: return true
        if (phase == Phase.SHAPE_OUTLINES && outline.collision != null) return false
        return BlockOutlineLogic.passes(outline.highContrast, outline.translucent, 0.0f).none { it.phase == phase }
    }

    private fun draw(phase: Phase) {
        val outline = outline ?: return
        val size = context.window.size
        shader.viewMatrix = context.camera.matrix.viewMatrix
        shader.projectionMatrix = context.camera.matrix.projectionMatrix
        shader.clip = false
        shader.screenSize = Vec2f(size.x.toFloat(), size.y.toFloat())
        for (pass in BlockOutlineLogic.passes(outline.highContrast, outline.translucent, BlockOutlineLogic.lineWidth(size.x))) {
            if (pass.phase != phase) continue
            context.system.set(if (!pass.opaque) TRANSLUCENT else if (pass.depthBias) BIASED else OPAQUE)
            if (profile.showThroughWalls) context.system.depth = DepthFunctions.ALWAYS
            shader.color = if (profile.debugColors && !outline.highContrast) profile.outlineColor.rgba() else color(pass.color)
            shader.lineWidth = pass.width
            if (context.packLines?.draw(outline.lines, shader.color, pass.width, pass.opaque, pass.depthBias) != true) outline.mesh.draw()
        }
        val collision = outline.collision ?: return
        if (phase != Phase.SHAPE_OUTLINES) return
        context.system.set(TRANSLUCENT)
        shader.color = profile.collisionColor.rgba()
        shader.lineWidth = BlockOutlineLogic.lineWidth(size.x)
        collision.draw()
    }

    override fun postPrepareDraw() {
        if (unload) {
            outline?.let { it.mesh.unload(); it.collision?.unload() }
            outline = null
            unload = false
        }
        val next = this.next ?: return
        next.mesh.load()
        next.collision?.load()
        outline?.let { it.mesh.unload(); it.collision?.unload() }
        outline = next
        this.next = null
    }

    private fun hide() {
        if (outline != null || next != null) unload = true
    }

    private fun visible() = visible(profile.enabled, session.camera.entity, context.renderer[GUIRenderer], context.panoramic)

    override fun prepareDrawAsync() {
        val target = session.camera.target.target.nullCast<BlockTarget>()
        if (target == null || !visible() || BlockOutlineLogic.air(target.state.block.identifier) || session.world.border.isOutside(target.blockPosition) || target.distance >= session.player.reachDistance || !allowed(session, target)) return hide()
        val state = target.state
        val shape = state.resolveOutlineShape(session, target.blockPosition, target.entity) ?: return hide()

        val origin = MVec3d(target.blockPosition)
        val offset = context.camera.offset.offset
        val base = Vec3d(origin.x - offset.x, origin.y - offset.y, origin.z - offset.z)
        val highContrast = profile.highContrast
        val key = listOf(base, state, shape, highContrast)
        if (key == (next ?: outline)?.key && !reload && !unload) return

        val collision = if (profile.collisions && BlockStateFlags.COLLISIONS in state.flags && state.block is CollidableBlock) {
            val camera: Entity? = session.camera.entity
            val context = EntityCollisionContext.of(camera ?: session.player)
            state.block.getCollisionShape(session, context, target.blockPosition, state, session.world.getBlockEntityOrNull(target.blockPosition))
        } else null

        next = Outline(key, mesh(shape, base), collision?.let { mesh(it, base) }, { lines(shape, base) }, BreakingOverlayLogic.translucent(state), highContrast)
        unload = false
        reload = false
    }

    private fun lines(shape: Shape, base: Vec3d): FloatArray {
        val lines = ArrayList<Float>()
        for (edge in BlockOutlineLogic.edges(shape)) {
            lines += (base.x + edge.x1).toFloat(); lines += (base.y + edge.y1).toFloat(); lines += (base.z + edge.z1).toFloat()
            lines += (base.x + edge.x2).toFloat(); lines += (base.y + edge.y2).toFloat(); lines += (base.z + edge.z2).toFloat()
        }
        return lines.toFloatArray()
    }

    private fun mesh(shape: Shape, base: Vec3d): Mesh {
        val builder = ScreenLineMeshBuilder(context)
        for (edge in BlockOutlineLogic.edges(shape)) {
            builder.addLine(
                (base.x + edge.x1).toFloat(), (base.y + edge.y1).toFloat(), (base.z + edge.z1).toFloat(),
                (base.x + edge.x2).toFloat(), (base.y + edge.y2).toFloat(), (base.z + edge.z2).toFloat(),
                (edge.x2 - edge.x1).toFloat(), (edge.y2 - edge.y1).toFloat(), (edge.z2 - edge.z1).toFloat(),
            )
        }
        return builder.bake()
    }

    private class OutlineLayer(override val priority: Int, override val transparency: LayerTransparency) : RenderLayer {
        override val settings = RenderSettings(faceCulling = false)
    }

    /** One outline pass with its width in pixels at the default 2.5 pixel line width (ui/social-accessibility 3.2). */
    data class Pass(val color: RGBAColor, val width: Float, val biased: Boolean = false)

    companion object : RendererBuilder<BlockOutlineRenderer> {

        /** Whether the outline is drawn: enabled, a player camera, the [gui]'s HUD shown and no panorama capture. */
        fun visible(enabled: Boolean, camera: Entity?, gui: GUIRenderer?, panoramic: Boolean) = BlockOutlineLogic.visible(enabled, camera is PlayerEntity, gui?.hudHidden == true, panoramic)

        /** The build gate: build ability, else the spectator interactable test in the local game mode, else the adventure predicates. */
        fun allowed(session: PlaySession, target: BlockTarget): Boolean {
            val player = session.camera.entity.nullCast<LocalPlayerEntity>() ?: return true
            val canBuild = player.abilities.mayBuild
            return BlockOutlineLogic.allowed(canBuild, player.isLocalSpectator, { spectatorInteractable(session.world.getBlockEntity(target.blockPosition), target.state) }, { AdventurePredicates.outline(session, player.items.inventory[EquipmentSlots.MAIN_HAND], target.blockPosition) })
        }

        fun spectatorInteractable(entity: BlockEntity?, state: BlockState) = BlockOutlineLogic.spectatorInteractable(state.block.identifier, menu(entity, state))

        private fun menu(entity: BlockEntity?, state: BlockState): Boolean {
            if (entity is BeaconBlockEntity || entity is EnchantingTableBlockEntity) return true
            if (entity is LecternBlockEntity) return state.getOrNull(BlockProperties.LECTERN_BOOK) == true
            return entity is ContainerBlockEntity && entity !is EnderChestBlockEntity && entity !is ChiseledBookshelfBlockEntity
        }
        /** Translucent outlines of non-translucent blocks: after the translucent models, before the gizmos and translucent blocks. */
        private val SHAPE_OUTLINE_PRIORITY get() = TranslucentLayer.priority - 6
        private val CAN_BREAK = ResourceLocation.of("minecraft:can_break")
        private val CAN_PLACE_ON = ResourceLocation.of("minecraft:can_place_on")
        private val PHASES = listOf(Phase.SOLID to OutlineLayer(1400, LayerTransparency.OPAQUE), Phase.SHAPE_OUTLINES to OutlineLayer(SHAPE_OUTLINE_PRIORITY, LayerTransparency.TRANSLUCENT), Phase.AFTER_TRANSLUCENT to OutlineLayer(TranslucentLayer.priority + 50, LayerTransparency.TRANSLUCENT))
        private val OPAQUE = RenderSettings(faceCulling = false)
        private val BIASED = RenderSettings(faceCulling = false, polygonOffset = true, polygonOffsetFactor = 1.0f, polygonOffsetUnit = 1.0f)
        private const val DEFAULT_WIDTH = 2.5f

        private fun color(argb: Int) = RGBAColor((argb ushr 16) and 0xFF, (argb ushr 8) and 0xFF, argb and 0xFF, (argb ushr 24) and 0xFF)

        fun passes(highContrast: Boolean) = BlockOutlineLogic.passes(highContrast, false, DEFAULT_WIDTH).map { Pass(color(it.color), it.width, it.depthBias) }

        private val TRANSLUCENT = RenderSettings(faceCulling = false, blending = true, sourceRGB = BlendingFunctions.SOURCE_ALPHA, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, sourceAlpha = BlendingFunctions.ONE, destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA)

        override fun build(context: RenderContext): BlockOutlineRenderer {
            return BlockOutlineRenderer(context.requireSession(), context)
        }
    }
}
