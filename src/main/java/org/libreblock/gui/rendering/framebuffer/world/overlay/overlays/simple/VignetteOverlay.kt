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

import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayFactory
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.KUtil.toResourceLocation
import kotlin.math.floor

class VignetteOverlay(context: RenderContext) : SimpleOverlay(context) {
    private val config = context.environment.profiles.rendering.overlay
    override val texture: Texture = context.textures.static.create(OVERLAY_TEXTURE)
    override val render: Boolean get() = config.vignette
    override var color = super.color
    @Volatile
    private var value = 1.0f

    init {
        context.requireSession().ticker += { tick() }
    }

    /** One unpaused HUD tick (spec ui/hud statements 2c and 6). */
    private fun tick() {
        val session = context.session ?: return
        value = HudSpec.vignetteNext(value, session.world.getBrightness(eye(session)))
    }

    override fun update() {
        val session = context.requireSession()
        val strength = borderStrength(session)
        val tint = HudSpec.borderTint(value.coerceIn(0.0f, 1.0f), strength)
        val color = RGBAColor(tint ushr 16 and 0xFF, tint ushr 8 and 0xFF, tint and 0xFF, 255)
        if (this.color == color) return
        this.color = color
        invalid = true
    }

    override fun draw() {
        context.system.reset(
            depthTest = false,
            blending = true,
            sourceRGB = BlendingFunctions.ZERO,
            destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_COLOR,
            sourceAlpha = BlendingFunctions.ZERO,
            destinationAlpha = BlendingFunctions.ONE,
        )
        super.draw()
    }

    companion object : OverlayFactory<VignetteOverlay> {
        private val OVERLAY_TEXTURE = "misc/vignette".toResourceLocation().texture()

        fun eye(session: PlaySession): BlockPosition {
            val physics = session.camera.entity.physics
            return BlockPosition(floor(physics.position.x).toInt().clampX(), floor(physics.eyeY).toInt().clampY(), floor(physics.position.z).toInt().clampZ())
        }

        fun borderStrength(session: PlaySession): Float {
            val border = session.world.border
            val position = session.camera.entity.physics.position
            return HudSpec.borderStrength(border.getDistanceTo(position.x, position.z), border.warningDistance())
        }

        override fun build(context: RenderContext): VignetteOverlay {
            return VignetteOverlay(context)
        }
    }
}
