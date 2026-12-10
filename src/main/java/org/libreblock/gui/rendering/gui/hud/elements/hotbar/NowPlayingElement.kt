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
package org.libreblock.gui.rendering.gui.hud.elements.hotbar

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions.Companion.copy
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer

class NowPlayingElement(guiRenderer: GUIRenderer) : Element(guiRenderer), LayoutedElement {
    private val state = NowPlayingState()
    private val text = TextElement(guiRenderer, ChatComponent.EMPTY, background = null, parent = this)
    private var description: ChatComponent? = null
    private var seen: ChatComponent? = null

    override val layoutOffset: Vec2f
        get() {
            val hotbar = guiRenderer.hud?.get(HotbarElement)
            val size = size
            return Vec2f(
                (guiRenderer.scaledSize.x - size.x) / 2.0f,
                guiRenderer.scaledSize.y - (hotbar?.element?.size?.y ?: 0.0f) - size.y - GAP,
            )
        }

    override fun forceSilentApply() {
        _size = text.size
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        if (!state.active) return
        text.render(offset, consumer, options.copy(alpha = state.alpha))
    }

    override fun onChildChange(child: Element) {
        forceSilentApply()
        parent?.onChildChange(this)
    }

    override fun tick() {
        super.tick()

        val current = context.requireSession().world.nowPlaying
        if (current !== seen) {
            seen = current
            description = current
            if (current == null) {
                state.hide()
                setText(null)
            } else {
                state.show()
                setText(current)
            }
            return
        }

        if (!state.active) return
        setText(if (state.tick()) description else null)
    }

    private fun setText(description: ChatComponent?) {
        text._chatComponent = if (description == null) {
            ChatComponent.EMPTY
        } else {
            context.requireSession().language.forceTranslate(KEY, data = arrayOf(description)).setFallbackColor(state.color)
        }
        text.forceApply()
    }

    companion object : HUDBuilder<LayoutedGUIElement<NowPlayingElement>> {
        private val KEY = minecraft("record.nowPlaying")
        private const val GAP = 15.0f
        override val identifier = libreblock("now_playing")

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<NowPlayingElement> {
            return LayoutedGUIElement(NowPlayingElement(guiRenderer))
        }
    }
}
