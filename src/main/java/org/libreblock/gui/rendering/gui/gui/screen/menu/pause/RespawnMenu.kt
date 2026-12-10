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

package org.libreblock.gui.rendering.gui.gui.screen.menu.pause

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.util.delegate.RenderingDelegate.observeRendering
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.ElementStates
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.protocol.network.session.play.PlaySessionStates

class RespawnMenu(guiRenderer: GUIRenderer) : Menu(guiRenderer) {

    init {
        background.tint = RGBAColor(0xFF, 0x00, 0x00, 0x7F)
        add(TextElement(guiRenderer, "You died!", background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 3.0f)))
        add(SpacerElement(guiRenderer, Vec2f(0, 20)))
        if (guiRenderer.context.requireSession().world.hardcore) {
            add(TextElement(guiRenderer, "This world is hardcore, you cannot respawn!"))
        } else {
            add(ButtonElement(guiRenderer, "Respawn") { respawn() })
        }
    }

    fun respawn() {
        guiRenderer.context.requireSession().util.respawn()
        canPop = true
        guiRenderer.gui.pop()
    }

    override fun onOpen() {
        super.onOpen()
        canPop = false
    }

    companion object : GUIBuilder<LayoutedGUIElement<RespawnMenu>> {

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<RespawnMenu> {
            return LayoutedGUIElement(RespawnMenu(guiRenderer))
        }

        private fun close(guiRenderer: GUIRenderer) {
            val element = guiRenderer.gui.getOrNull(this) ?: return
            if (element.state == ElementStates.CLOSED) return
            element.layout.canPop = true
            guiRenderer.gui.pop(element)
        }

        fun register(guiRenderer: GUIRenderer) {
            val session = guiRenderer.context.requireSession()
            session.player::healthCondition.observeRendering(this, context = guiRenderer.context) {
                if (guiRenderer.context.session !== session) return@observeRendering
                if (it.hp <= 0.0f) {
                    if (guiRenderer.gui.getOrNull(this)?.state != ElementStates.OPENED) {
                        guiRenderer.gui.open(this)
                    }
                } else {
                    close(guiRenderer)
                }
            }
            session::state.observeRendering(this, context = guiRenderer.context) {
                if (guiRenderer.context.session !== session || it != PlaySessionStates.SPAWNING) return@observeRendering
                close(guiRenderer)
            }
        }
    }
}
