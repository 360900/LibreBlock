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

import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayFactory
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.util.KUtil.toResourceLocation

class PowderSnowOverlay(context: RenderContext) : SimpleOverlay(context) {
    private val config = context.environment.profiles.rendering.overlay
    override val texture: Texture = context.textures.static.create(OVERLAY_TEXTURE)
    override var render: Boolean = false
        get() = config.powderSnow && field
    override var color = super.color

    override fun update() {
        val ticksFrozen = context.requireSession().player.ticksFrozen
        if (ticksFrozen <= 0) {
            this.render = false
            return
        }
        this.render = true
        val color = RGBAColor(1.0f, 1.0f, 1.0f, HudSpec.freezingAlpha(ticksFrozen))
        if (this.color == color) return
        this.color = color
        invalid = true
    }


    companion object : OverlayFactory<PowderSnowOverlay> {
        private val OVERLAY_TEXTURE = "misc/powder_snow_outline".toResourceLocation().texture()

        override fun build(context: RenderContext): PowderSnowOverlay? {
            if (!context.environment.assets.contains(OVERLAY_TEXTURE)) {
                // overlay not yet available (< 1.17)
                return null
            }
            return PowderSnowOverlay(context)
        }
    }
}
