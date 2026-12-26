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

package org.libreblock.gui.rendering.gui.hud.elements.wawla

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.formatting.color.RGBAColor.Companion.rgba
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.elements.primitive.ColorElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.hud.Skippable
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.hud.elements.wawla.block.BlockWawlaRows
import org.libreblock.gui.rendering.gui.hud.elements.wawla.block.WawlaBreakProgress
import org.libreblock.gui.rendering.gui.hud.elements.wawla.entity.EntityWawlaRows
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.floor

class WawlaHUDElement(guiRenderer: GUIRenderer) : Element(guiRenderer), LayoutedElement, AsyncDrawable, Skippable {
    internal var element: WawlaElement? = null
        private set
    /** What the texts of [element] were laid out for */
    private var fonts = -1
    private var screen = Vec2f.EMPTY

    val profile = guiRenderer.environment.profiles.gui.hud.wawla

    override val layoutOffset: Vec2f
        get() = Vec2f(floor((guiRenderer.scaledSize.x - ((element?.size?.x ?: 0.0f) + 2 * BACKGROUND_SIZE)) / 2), BACKGROUND_SIZE)

    override val skip get() = !profile.enabled


    override fun drawAsync() {
        val session = context.requireSession()
        val rows = rows(session)
        if (rows == null) {
            if (this.element == null) return
            this.element = null
            forceSilentApply()
            return
        }
        val target = session.camera.target.target
        val progress = if (target is BlockTarget) WawlaBreakProgress.of(session) else null

        var element = this.element
        if (element == null || element.rows != rows || fonts != context.fontRevision || screen != guiRenderer.scaledSize) {
            fonts = context.fontRevision
            screen = guiRenderer.scaledSize
            element = WawlaElement(this, rows)
            this.element = element
        } else if (element.progress == progress) return
        element.progress = progress
        forceSilentApply()
    }

    private fun rows(session: PlaySession): List<WawlaRow>? {
        val target = session.camera.target.target ?: return null
        val distance = target.distance
        return when {
            target is BlockTarget && profile.block.enabled && (!profile.limitReach || distance <= session.player.reachDistance) -> BlockWawlaRows.of(session, profile, target)
            target is EntityTarget && profile.entity.enabled && (!profile.limitReach || distance <= 3.0) -> EntityWawlaRows.of(session, profile, target) // TODO: use constant for distance
            else -> null
        }
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val element = this.element ?: return
        val size = element.size
        ColorElement(guiRenderer, size + BACKGROUND_SIZE * 2, 0x3c05aa.rgb().rgba()).render(offset, consumer, options)
        ColorElement(guiRenderer, size + (BACKGROUND_SIZE - 2) * 2, 0x160611A0.rgba()).render(offset + (BACKGROUND_SIZE - (BACKGROUND_SIZE - 2)), consumer, options)
        element.forceRender(offset + BACKGROUND_SIZE, consumer, options)
    }

    override fun onChildChange(child: Element) {
        forceSilentApply()
        super.onChildChange(this)
    }

    override fun forceSilentApply() {
        cacheUpToDate = false
    }

    companion object : HUDBuilder<LayoutedGUIElement<WawlaHUDElement>> {
        internal const val BACKGROUND_SIZE = 5.0f
        override val identifier = libreblock("wawla")

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<WawlaHUDElement> {
            return LayoutedGUIElement(WawlaHUDElement(guiRenderer))
        }
    }
}
