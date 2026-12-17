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

package org.libreblock.gui.rendering.gui.gui.screen.social

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.chat.message.ClientChatMessage
import org.libreblock.data.chat.type.DefaultMessageTypes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.social.SocialList
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.narrator.NarratorChannels
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.util.system.SystemUtil

/** Friend, mute and report actions for one player (ui/social-accessibility 1.8). */
class PlayerOptionsScreen(guiRenderer: GUIRenderer, private val entry: SocialList.Entry, private val changed: () -> Unit) : Menu(guiRenderer, WIDTH) {
    private val session = context.requireSession()
    private val social = session.social
    val status = TextElement(guiRenderer, "", background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
    private val mute = ButtonElement(guiRenderer, text(if (social.manager.isMuted(entry.uuid)) "gui.player_options.unmute" else "gui.player_options.mute")) { toggleMute() }

    init {
        mute.tooltipNarration = { text(if (social.manager.isMuted(entry.uuid)) "gui.player_options.unmute.tooltip" else "gui.player_options.mute.tooltip").plain }
        this += TextElement(guiRenderer, text("gui.player_options.title"), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 6.0f))
        this += SocialEntryElement.Face(guiRenderer, entry)
        this += ButtonElement(guiRenderer, entry.name) { SystemUtil.api?.setClipboard(entry.name) }.apply {
            narrationTitle = { WidgetNarration.buttonTitle(it, it.tr("gui.friends.my_profile_name.narration", entry.name)) }
            tooltipNarration = { text("chat.copy").plain }
        }
        this += status
        this += ButtonElement(guiRenderer, text("gui.player_options.send_request"), disabled = true) {}
        this += mute
        this += ButtonElement(guiRenderer, text("gui.player_options.report"), disabled = true) {}
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 6.0f))
        this += ButtonElement(guiRenderer, text("gui.done")) { guiRenderer.gui.pop() }
        update()
    }

    private fun text(key: String, vararg data: Any?): ChatComponent = session.language.forceTranslate(minecraft(key), *data)

    override fun tick() {
        super.tick()
        update()
    }

    private fun update() {
        val muted = social.manager.isMuted(entry.uuid)
        mute.textElement.text = text(if (muted) "gui.player_options.unmute" else "gui.player_options.mute")
        val (presence, wrapper) = SocialList.status(entry, muted, social.isAccountBlocked(entry.uuid))
        status.text = if (wrapper == null) text(presence) else text(wrapper, text(presence))
    }

    private fun toggleMute() {
        val muted = social.manager.toggleMute(entry.uuid)
        val feedback = text(if (muted) "gui.player_options.mute.feedback" else "gui.player_options.unmute.feedback", entry.name)
        session.events.fire(ChatMessageEvent(session, ClientChatMessage(feedback, session.registries.messageType[DefaultMessageTypes.CHAT]!!)))
        context.narrator.say(NarratorChannels.SYSTEM_NOW, feedback.plain)
        update()
        changed()
    }

    private companion object {
        const val WIDTH = 200.0f
    }
}
