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

package org.libreblock.gui.rendering.gui.hud.elements.title

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.modding.event.events.title.*
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.util.Initializable

/** Title and subtitle (spec ui/hud statements 58 and 59). */
class TitleElement(guiRenderer: GUIRenderer) : Element(guiRenderer), LayoutedElement, Initializable, AsyncDrawable {
    private val state = HudSpec.TitleState<ChatComponent>()

    override val layoutOffset: Vec2f get() = Vec2f.EMPTY

    override fun forceSilentApply() {
        _size = guiRenderer.scaledSize
        cacheUpToDate = false
    }

    override fun drawAsync() {
        if (state.timer > 0) cacheUpToDate = false
    }

    override fun tick() {
        state.tick()
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val title = state.title ?: return
        val alpha = state.alpha(context.session?.world?.environment?.partial ?: 0.0f)
        if (alpha <= 0) return
        val color = HudCanvas.alpha(alpha)
        val centre = offset + guiRenderer.scaledSize.let { Vec2f(it.x.toInt() / 2, it.y.toInt() / 2) }
        val large = HudCanvas(guiRenderer, centre, consumer, options, 4.0f)
        val width = large.width(title)
        large.textWithBackdrop(title, -width / 2, -10, width, color)
        val subtitle = state.subtitle ?: return
        val small = HudCanvas(guiRenderer, centre, consumer, options, 2.0f)
        val subtitleWidth = small.width(subtitle)
        small.textWithBackdrop(subtitle, -subtitleWidth / 2, 5, subtitleWidth, color)
    }

    override fun postInit() {
        context.events.listen<TitleResetEvent> {
            state.clear()
            state.resetTimes()
            cacheUpToDate = false
        }
        context.events.listen<TitleHideEvent> {
            state.clear()
            cacheUpToDate = false
        }
        context.events.listen<TitleSetEvent> {
            state.title(it.title)
            cacheUpToDate = false
        }
        context.events.listen<TitleSubtitleSetEvent> {
            state.subtitle(it.subtitle)
            cacheUpToDate = false
        }
        context.events.listen<TitleTimesSetEvent> {
            state.times(it.fadeIn.ticks, it.stay.ticks, it.fadeOut.ticks)
        }
    }

    companion object : HUDBuilder<LayoutedGUIElement<TitleElement>> {
        override val identifier = libreblock("title")

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<TitleElement> {
            return LayoutedGUIElement(TitleElement(guiRenderer))
        }
    }
}
