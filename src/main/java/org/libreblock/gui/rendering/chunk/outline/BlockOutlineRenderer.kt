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

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.entity.BlockWithEntity
import org.libreblock.data.registries.blocks.types.properties.offset.OffsetBlock
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderConstants
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.renderer.MeshSwapper
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.LineMeshBuilder
import org.libreblock.protocol.network.session.play.PlaySession

class BlockOutlineRenderer(
    val session: PlaySession,
    override val context: RenderContext,
) : WorldRenderer, AsyncRenderer, MeshSwapper<Mesh>, ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    override val layers = LayerSettings()
    private val profile = context.environment.profiles.block.outline

    private var position: BlockPosition? = null
    private var state: BlockState? = null

    override var mesh: Mesh? = null

    /**
     * Unloads the current mesh and creates a new one
     * Uses when the profile changed
     */
    private var reload = false

    override var nextMesh: Mesh? = null
    override var unload: Boolean = false

    override fun registerLayers() {
        layers.register(BlockOutlineLayer, context.shaders.genericColorShader, this::draw) { this.mesh == null }
    }

    override fun init(latch: AbstractLatch) {
        this.profile::enabled.observe(this) { reload = true }
        this.profile::collisions.observe(this) { reload = true }
        this.profile::outlineColor.observe(this) { reload = true }
        this.profile::debugColors.observe(this) { reload = true }
        this.profile::collisionColor.observe(this) { reload = true }
        this.profile::highContrast.observe(this) { reload = true }
    }

    private fun draw() {
        val mesh = mesh ?: return
        if (profile.showThroughWalls) {
            context.system.depth = DepthFunctions.ALWAYS
        }
        mesh.draw()
    }

    override fun postPrepareDraw() {
        if (unload) {
            this.position = null
            this.state = null
        }
        super<MeshSwapper>.postPrepareDraw()
    }


    override fun prepareDrawAsync() {
        val target = context.requireSession().camera.target.target.nullCast<BlockTarget>()

        val state = target?.state
        if (state == null || BlockStateFlags.OUTLINE !in state.flags || state.block !is OutlinedBlock || session.world.border.isOutside(target.blockPosition)) {
            unload = true
            return
        }

        if (target.distance >= session.player.reachDistance) {
            unload = true
            return
        }

        if (session.player.gamemode == Gamemodes.ADVENTURE || session.player.gamemode == Gamemodes.SPECTATOR) {
            if (target.state.block !is BlockWithEntity<*>) {
                unload = true
                return
            }
        }

        val offsetPosition = (target.blockPosition - context.camera.offset.offset)

        if (offsetPosition == position && target.state == this.state && !reload) { // TODO: also compare shapes, some blocks dynamically change it (e.g. scaffolding)
            return
        }

        if (!profile.enabled) {
            return
        }

        val mesh = LineMeshBuilder(context)

        val blockOffset = MVec3d(target.blockPosition)
        if (BlockStateFlags.OFFSET in state.flags && state.block is OffsetBlock) {
            blockOffset += target.state.block.getShapeOffset(target.blockPosition)
        }
        val block = state.block

        val outline = block.outlineShape ?: block.getOutlineShape(state) ?: target.entity?.let { block.getOutlineShape(session, target.blockPosition, state, it) } ?: block.getOutlineShape(session, target.blockPosition, state)

        if (outline != null) {
            if (profile.debugColors) mesh.drawShape(outline, blockOffset.unsafe, RenderConstants.DEFAULT_LINE_WIDTH, profile.outlineColor.rgba())
            else for (pass in passes(profile.highContrast)) mesh.drawShape(outline, blockOffset.unsafe, RenderConstants.DEFAULT_LINE_WIDTH * pass.width / DEFAULT_WIDTH, pass.color, if (pass.biased) BIAS else 0.0f)
        }


        if (BlockStateFlags.COLLISIONS in state.flags && state.block is CollidableBlock && profile.collisions) { // TODO: block entity
            var collision = block.collisionShape ?: block.getCollisionShape(state)
            if (collision == null) {
                val context = EntityCollisionContext.of(session.player)
                collision = context?.let { block.getCollisionShape(session, context, target.blockPosition, state) ?: target.entity?.let { block.getCollisionShape(session, context, target.blockPosition, state, it) } }
            }

            collision?.let { mesh.drawShape(it, blockOffset.unsafe, RenderConstants.DEFAULT_LINE_WIDTH, profile.collisionColor.rgba(), 0.005f) }
        }

        this.nextMesh = mesh.bake()


        this.position = offsetPosition
        this.state = state
        this.reload = false
    }

    private object BlockOutlineLayer : RenderLayer {
        override val settings = RenderSettings(
            polygonOffset = true,
            polygonOffsetFactor = -3.0f,
            polygonOffsetUnit = -3.0f,
        )
        override val priority get() = 1500
    }

    /** One outline pass with its width in pixels at the default 2.5 pixel line width (ui/social-accessibility 3.2). */
    data class Pass(val color: RGBAColor, val width: Float, val biased: Boolean = false)

    companion object : RendererBuilder<BlockOutlineRenderer> {
        private const val DEFAULT_WIDTH = 2.5f
        private const val BIAS = 0.001f
        private val OUTLINE_COLOR = RGBAColor(0, 0, 0, 102)
        private val STANDARD = listOf(Pass(OUTLINE_COLOR, DEFAULT_WIDTH))
        private val HIGH_CONTRAST = listOf(Pass(RGBAColor(0, 0, 0, 255), 7.0f), Pass(RGBAColor(0x57, 0xFF, 0xE1, 255), DEFAULT_WIDTH, true))

        fun passes(highContrast: Boolean) = if (highContrast) HIGH_CONTRAST else STANDARD

        override fun build(context: RenderContext): BlockOutlineRenderer {
            return BlockOutlineRenderer(context.requireSession(), context)
        }
    }
}
