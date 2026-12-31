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

package org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.cast.CastUtil.unsafeNull
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.blocks.flags.BlockFlags
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.CameraDefinition.NEAR_PLANE
import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayFactory
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.shader.pack.PackShaderFamilies
import org.libreblock.gui.rendering.shader.pack.model.PackPlace
import org.libreblock.gui.rendering.shader.pack.world.PackEffects
import org.libreblock.gui.rendering.system.base.MeshUtil.quadVertices
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.util.mesh.Mesh
import java.util.*

/** The block (suffocation) overlay of spec ui/hud statement 5b. */
class WallOverlay(context: RenderContext) : SimpleOverlay(context) {
    private val player get() = context.requireSession().player
    override var texture: Texture = unsafeNull()
    private var blockState: BlockState? = null
    override val render: Boolean
        get() = blockState != null && player.gamemode != Gamemodes.SPECTATOR && (context.requireSession().camera.entity as? LivingEntity)?.isSleeping != true
    override val color get() = TINT
    override val uvStart get() = Vec2f(1.0f, 0.0f)
    override val uvEnd get() = Vec2f(0.0f, 1.0f)
    private val random = Random()
    private var projection = Mat4f()

    override fun corner(x: Float, y: Float) = HudSpec.waterCorner(projection, x, y)

    override fun update() {
        val session = context.requireSession()
        val view = context.camera.view.view
        val projection = context.camera.matrix.projectionMatrix
        val near = HudSpec.nearPlaneBox(view.eyePosition.x, view.eyePosition.y, view.eyePosition.z, view.front.x.toDouble(), view.front.y.toDouble(), view.front.z.toDouble(), NEAR_PLANE.toDouble(), NEAR_PLANE / projection[0, 0].toDouble(), NEAR_PLANE / projection[1, 1].toDouble())
        val box = AABB(near[0], near[1], near[2], maxOf(near[3], Math.nextUp(near[0])), maxOf(near[4], Math.nextUp(near[1])), maxOf(near[5], Math.nextUp(near[2])))
        var found: Pair<BlockPosition, BlockState>? = null
        for (position in HudSpec.nearPlaneBlocks(near)) {
            val state = session.world[position]?.takeIf { it.block.identifier !in LevelEventHandler.INVISIBLE_RENDER } ?: continue
            if (BlockFlags.live(session.world, position, state)?.blocksView(box, position, session.tags, state.block) != true) continue
            found = Pair(position, state)
            break
        }
        if (found == null) {
            blockState = null
            return
        }
        val (position, state) = found
        if (this.blockState == state) return
        random.setSeed(position.hash)
        val texture = state.model?.getParticleTexture(random, position)
        this.blockState = state.takeIf { texture != null }
        this.texture = texture ?: return
        invalid = true
    }

    override fun drawPack(mesh: Mesh): Boolean {
        val effects = context.packEffects ?: return false
        if (effects.screen(projection, PackPlace.whole(texture), PackEffects.SCREEN, floatArrayOf(uvStart.x, uvEnd.y, uvEnd.x, uvEnd.y, uvEnd.x, uvStart.y, uvStart.x, uvStart.y), color)) return true
        effects.skipScreen(mesh.buffer.quadVertices(), PackShaderFamilies.TEXTURE_COLOR.stride)
        return false
    }

    override fun draw() {
        val projection = context.camera.matrix.perspective(context.camera.matrix.handFov)
        if (this.projection != projection) {
            this.projection = projection
            invalid = true
        }
        super.draw()
    }

    companion object : OverlayFactory<WallOverlay> {
        val TINT = RGBAColor(0x19, 0x19, 0x19, 0xFF)

        override fun build(context: RenderContext): WallOverlay {
            return WallOverlay(context)
        }
    }
}
