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

import org.libreblock.data.registries.effects.vision.VisionEffect
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.accessibility.AccessibilityEffects
import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayFactory
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture

/** The nausea overlay of spec ui/hud statement 12, added to the scene (statement 2b). */
class NauseaOverlay(context: RenderContext) : SimpleOverlay(context) {
    private val camera = context.environment.profiles.rendering.camera
    override val texture: Texture = context.textures.static.create(TEXTURE)
    override var render = false
    override var color = super.color
    override var extent = 1.0f

    override fun update() {
        val session = context.requireSession()
        val partial = session.world.environment.partial
        val strength = AccessibilityEffects.nauseaOverlay(session.player.distortion.portal(partial), session.player.effectBlend(VisionEffect.Nausea, partial), camera.screenEffects)
        render = strength > 0.0f && context.renderer[GUIRenderer]?.hud?.enabled != false
        if (!render) return
        val tint = HudSpec.nauseaTint(strength)
        val color = RGBAColor(tint ushr 16 and 0xFF, tint ushr 8 and 0xFF, tint and 0xFF, 255)
        val extent = HudSpec.nauseaSize(strength)
        if (this.color == color && this.extent == extent) return
        this.color = color
        this.extent = extent
        invalid = true
    }

    override fun draw() {
        context.system.reset(
            blending = true,
            sourceRGB = BlendingFunctions.ONE,
            destinationRGB = BlendingFunctions.ONE,
            sourceAlpha = BlendingFunctions.ZERO,
            destinationAlpha = BlendingFunctions.ONE,
        )
        super.draw()
    }

    companion object : OverlayFactory<NauseaOverlay> {
        private val TEXTURE = minecraft("misc/nausea").texture()

        override fun build(context: RenderContext) = NauseaOverlay(context)
    }
}
