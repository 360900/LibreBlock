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

package org.libreblock.gui.rendering.gui.gui.screen

import de.bixilon.kmath.vec.vec2.f.MVec2f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.registries.misc.event.world.handler.win.WinGameEvent
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments.Companion.getOffset
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.packets.c2s.play.entity.player.ClientActionC2SP

@Deprecated("ToDo")
class CreditsScreen(
    guiRenderer: GUIRenderer,
) : Screen(guiRenderer) {
    private val headerElement = TextElement(guiRenderer, "Minecraft", background = null, properties = TextRenderProperties(scale = 3.0f), parent = this)
    private val textElement = TextElement(guiRenderer, "Ähm, yes. This is not yet implemented -/-\nI don't know how to make moving text in the current gui system.\nI am so sorry...", background = null, parent = this)

    init {
        guiRenderer.context.rendering.audioPlayer?.credits = true
        guiRenderer.context.session?.let { it.world.music.credits = true }
    }


    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)

        val size = size

        val offset = MVec2f(offset)
        headerElement.render(offset.unsafe + HorizontalAlignments.CENTER.getOffset(size, headerElement.size), consumer, options)
        offset.y += headerElement.size.y

        offset.y += size.y / 30
        textElement.render(offset.unsafe + HorizontalAlignments.CENTER.getOffset(size, textElement.size), consumer, options)
    }

    override fun onClose() {
        super.onClose()
        guiRenderer.context.rendering.audioPlayer?.credits = false
        guiRenderer.context.session?.let { it.world.music.credits = false }
        guiRenderer.context.requireSession().connection.send(ClientActionC2SP(ClientActionC2SP.ClientActions.PERFORM_RESPAWN))
    }

    companion object {

        fun register(guiRenderer: GUIRenderer) {
            guiRenderer.context.events.listen<WinGameEvent> {
                if (!it.showCredits) {
                    return@listen
                }
                guiRenderer.gui.push(CreditsScreen(guiRenderer))
            }
        }
    }
}
