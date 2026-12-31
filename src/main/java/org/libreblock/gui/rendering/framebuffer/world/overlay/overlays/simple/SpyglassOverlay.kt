/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.framebuffer.world.overlay.Overlay
import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayFactory
import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayManager.Companion.OVERLAY_Z
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.SimpleTextureMeshBuilder
import org.libreblock.protocol.network.session.play.tick.TickTimer
import kotlin.time.TimeSource

/** The spyglass scope of spec ui/hud statement 9, drawn while scoping in first person. */
class SpyglassOverlay(private val context: RenderContext) : Overlay {
    private val player get() = context.requireSession().player
    private val texture: Texture = context.textures.static.create(TEXTURE)
    private val shader = context.shaders.genericTexture2dShader
    private data class Key(val width: Int, val height: Int, val square: HudSpec.Square, val revision: Int)
    private var scale = HudSpec.SPYGLASS_IDLE
    private var frame = TimeSource.Monotonic.markNow()
    private var key: Key? = null
    private var mesh: Mesh? = null
    private var border: Mesh? = null
    override var render = false
        private set

    override fun update() {
        val now = TimeSource.Monotonic.markNow()
        val delta = ((now - frame) / TickTimer.GAME.interval).toFloat()
        frame = now
        render = scoping(context, player)
        scale = if (render) HudSpec.spyglassScale(scale, delta) else HudSpec.SPYGLASS_IDLE
    }

    override fun draw() {
        val size = context.renderer[GUIRenderer]?.scaledSize ?: return
        if (!texture.uploaded) return
        val width = size.x.toInt()
        val height = size.y.toInt()
        if (width <= 0 || height <= 0) return
        val square = HudSpec.spyglassSquare(width, height, scale)
        fun x(value: Int) = value * 2.0f / width - 1.0f
        fun y(value: Int) = 1.0f - value * 2.0f / height
        fun SimpleTextureMeshBuilder.quad(x0: Int, y0: Int, x1: Int, y1: Int, texture: Texture, start: Vec2f, end: Vec2f, black: Boolean) {
            if (x1 <= x0 || y1 <= y0) return
            val color = if (black) ChatColors.BLACK else ChatColors.WHITE
            addVertex(x(x0), y(y1), OVERLAY_Z, texture, texture.transformUV(Vec2f(start.x, end.y)), color)
            addVertex(x(x0), y(y0), OVERLAY_Z, texture, texture.transformUV(start), color)
            addVertex(x(x1), y(y0), OVERLAY_Z, texture, texture.transformUV(Vec2f(end.x, start.y)), color)
            addVertex(x(x1), y(y1), OVERLAY_Z, texture, texture.transformUV(end), color)
            addIndexQuad()
        }
        val white = context.textures.whiteTexture
        val key = Key(width, height, square, context.textures.static.revision)
        if (this.key != key) {
            unload()
            val scope = SimpleTextureMeshBuilder(context)
            scope.quad(square.left, square.top, square.right, square.bottom, texture, Vec2f.EMPTY, Vec2f.ONE, false)
            mesh = scope.bake().apply { load() }
            if (square.top > 0 || square.bottom < height || square.left > 0 || square.right < width) {
                val frame = SimpleTextureMeshBuilder(context)
                frame.quad(0, 0, width, square.top, white.texture, white.uvStart, white.uvEnd, true)
                frame.quad(0, square.bottom, width, height, white.texture, white.uvStart, white.uvEnd, true)
                frame.quad(0, square.top, square.left, square.bottom, white.texture, white.uvStart, white.uvEnd, true)
                frame.quad(square.right, square.top, width, square.bottom, white.texture, white.uvStart, white.uvEnd, true)
                border = frame.bake().apply { load() }
            }
            this.key = key
        }
        shader.use()
        shader.textureUnit = ShaderTextureIds.array(texture.shaderId)
        mesh?.draw()
        border?.let {
            shader.textureUnit = ShaderTextureIds.array(white.texture.shaderId)
            it.draw()
        }
    }

    override fun unload() {
        mesh?.unload()
        mesh = null
        border?.unload()
        border = null
        key = null
    }

    companion object : OverlayFactory<SpyglassOverlay> {
        private val TEXTURE = minecraft("misc/spyglass_scope").texture()
        private val SPYGLASS = minecraft("spyglass")

        fun scoping(context: RenderContext, player: LocalPlayerEntity): Boolean {
            if (!context.camera.view.view.renderOverlays) return false
            val hand = player.using?.hand ?: return false
            return player.items.inventory[hand]?.item?.identifier == SPYGLASS
        }

        override fun build(context: RenderContext): SpyglassOverlay {
            return SpyglassOverlay(context)
        }
    }
}
