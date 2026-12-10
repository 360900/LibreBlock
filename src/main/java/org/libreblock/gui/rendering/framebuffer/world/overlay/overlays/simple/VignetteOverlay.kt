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
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayFactory
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.util.KUtil.toResourceLocation

class VignetteOverlay(context: RenderContext) : SimpleOverlay(context) {
    private val config = context.environment.profiles.rendering.overlay
    override val texture: Texture = context.textures.static.create(OVERLAY_TEXTURE)
    override val render: Boolean get() = config.vignette
    override var color = super.color
    private var value = 1.0f

    override fun update() {
        val player = context.requireSession().player
        val physics = player.physics
        val position = physics.position
        val eye = BlockPosition(position.x.toInt(), physics.eyeY.toInt(), position.z.toInt())
        val session = context.requireSession()
        val brightness = session.world.getBrightness(eye)
        value = HudSpec.vignetteNext(value, brightness)
        val border = session.world.border
        val distance = border.getDistanceTo(position)
        val strength = HudSpec.borderStrength(distance, maxOf(border.warningBlocks.toDouble(), 0.0))
        val tint = HudSpec.borderTint(value.coerceIn(0.0f, 1.0f), strength)
        val color = RGBAColor(tint ushr 16 and 0xFF, tint ushr 8 and 0xFF, tint and 0xFF, 255)
        if (this.color == color) return
        this.color = color
        invalid = true
    }

    override fun draw() {
        context.system.reset(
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

        override fun build(context: RenderContext): VignetteOverlay {
            return VignetteOverlay(context)
        }
    }
}
