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

package org.libreblock.gui.rendering.framebuffer.world.overlay.overlays

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.arm.HeldItemShader
import org.libreblock.gui.rendering.chunk.entities.model.EndCubePass
import org.libreblock.gui.rendering.chunk.entities.renderer.end.EndCubeRenderer
import org.libreblock.gui.rendering.entities.feature.block.BlockMeshBuilder
import org.libreblock.gui.rendering.framebuffer.world.overlay.Overlay
import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayFactory
import org.libreblock.gui.rendering.gui.hud.TotemActivation
import org.libreblock.gui.rendering.models.item.DisplayContext
import org.libreblock.gui.rendering.models.item.ItemOwnerView
import org.libreblock.gui.rendering.models.item.ItemStackDrawer
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.protocol.network.session.play.tick.TickTimer
import kotlin.time.TimeSource

/** The totem item activation of spec ui/hud statements 5a, 5e and 72 (entity/combat-visuals 29), drawn in 3D after the fire overlay. */
class TotemOverlay(private val context: RenderContext) : Overlay {
    private val shader = context.system.shader.create(libreblock("entities/features/block")) { HeldItemShader(it) }
    private var mesh: Mesh? = null
    private var identity: List<Any?>? = null
    private var endCubes: List<EndCubePass> = emptyList()
    override val render: Boolean
        get() = context.session?.player?.totemActivation?.active == true && context.models.item.models.loaded

    override fun postInit() = shader.load()

    override fun draw() {
        val session = context.requireSession()
        val totem = session.player.totemActivation
        val stack = totem.item ?: return
        val state = context.models.item.models.resolve(stack, DisplayContext.FIXED, null as ItemOwnerView?, 0)
        if (mesh == null || state.identity != identity) {
            unload()
            val builder = BlockMeshBuilder(context)
            ItemStackDrawer.world(context, state, stack, Vec3f.EMPTY, builder)
            identity = ArrayList(state.identity)
            endCubes = builder.endCubes.toList()
            if (builder.data.isEmpty && builder.endCubes.isEmpty()) return builder.drop()
            mesh = builder.bake().apply { load() }
        }
        val mesh = mesh ?: return
        val world = session.world
        val live = TickTimer.GAME.since(TimeSource.Monotonic.markNow() - session.player.lastTickTime)
        val size = Vec2f(context.window.size)
        val transform = totem.transform(TotemActivation.worldPartialTick(world.ticks.frozen, world.ticks.steps, false, live, live), size.x, size.y) ?: return

        context.framebuffer.post.drawHand {
            context.system.reset(faceCulling = false, depthTest = true, blending = true, depthMask = true)
            shader.use()
            shader.projection = context.camera.matrix.perspective(context.camera.matrix.handFov, size)
            shader.matrix = TotemActivation.matrix(transform)
            shader.tint = context.light.map.buffer[LightLevel.MAX.index]
            mesh.draw()
            EndCubeRenderer.drawItems(context, shader.matrix, endCubes, shader.projection)
        }
    }

    override fun unload() {
        mesh?.unload()
        mesh = null
        identity = null
        endCubes = emptyList()
    }

    companion object : OverlayFactory<TotemOverlay> {
        override fun build(context: RenderContext) = TotemOverlay(context)
    }
}
