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

package org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple

import de.bixilon.kutil.cast.CastUtil.unsafeNull
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayFactory
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.system.base.texture.texture.Texture

/** The nether portal overlay of spec ui/hud statement 11. */
class PortalOverlay(context: RenderContext) : SimpleOverlay(context) {
    override var texture: Texture = unsafeNull()
    override var render = false
    override var color = super.color

    override fun update() {
        val session = context.requireSession()
        val intensity = session.player.distortion.portal(session.world.environment.partial)
        val texture = session.registries.block[NETHER_PORTAL]?.states?.default?.model?.getParticleTexture(null, BlockPosition.EMPTY)
        render = intensity > 0.0f && texture != null && context.renderer[GUIRenderer]?.hud?.enabled != false
        if (!render || texture == null) return
        val color = RGBAColor(255, 255, 255, HudSpec.portalAlpha(intensity))
        if (this.color == color && this.texture === texture) return
        this.color = color
        this.texture = texture
        invalid = true
    }

    companion object : OverlayFactory<PortalOverlay> {
        private val NETHER_PORTAL = minecraft("nether_portal")

        override fun build(context: RenderContext) = PortalOverlay(context)
    }
}
