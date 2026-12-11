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
import org.libreblock.data.chat.ChatTextPositions
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.narrator.NarratorChannels
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.util.Initializable

/** The action bar (spec ui/hud statement 60), fed by action-bar messages and the jukebox Now Playing message. */
class NowPlayingElement(guiRenderer: GUIRenderer) : Element(guiRenderer), LayoutedElement, Initializable {
    private val state = NowPlayingState()
    private var text: ChatComponent? = null
    private var animated = false
    private var seen: ChatComponent? = null

    override val layoutOffset: Vec2f get() = Vec2f.EMPTY

    override fun forceSilentApply() {
        _size = guiRenderer.scaledSize
        cacheUpToDate = false
    }

    override fun postInit() {
        context.events.listen<ChatMessageEvent> {
            if (it.message.type.position != ChatTextPositions.HOTBAR) return@listen
            show(it.message.text, false)
        }
    }

    private fun show(text: ChatComponent, animated: Boolean) {
        this.text = text
        this.animated = animated
        state.show()
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val text = text ?: return
        if (!state.active) return
        val alpha = HudSpec.actionBarAlpha(state.remaining.ticks.toFloat(), 0.0f)
        if (alpha <= 0) return
        val canvas = HudCanvas(guiRenderer, offset, consumer, options)
        val color = if (animated) state.color.rgb else 0xFFFFFF
        val width = canvas.width(text)
        canvas.textWithBackdrop(text, canvas.width / 2 - width / 2, canvas.height - ACTION_BAR_TOP, width, HudCanvas.alpha(alpha, color))
    }

    override fun tick() {
        super.tick()

        val current = context.requireSession().world.nowPlaying
        if (current != null && current !== seen) {
            seen = current
            val text = context.requireSession().language.forceTranslate(KEY, data = arrayOf(current))
            show(text, true)
            context.narrator.say(NarratorChannels.SYSTEM_NOW, text.message)
            return
        }
        if (state.active) {
            state.tick()
            cacheUpToDate = false
        }
    }

    companion object : HUDBuilder<LayoutedGUIElement<NowPlayingElement>> {
        private val KEY = minecraft("record.nowPlaying")
        private const val ACTION_BAR_TOP = 72
        override val identifier = libreblock("now_playing")

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<NowPlayingElement> {
            return LayoutedGUIElement(NowPlayingElement(guiRenderer))
        }
    }
}
