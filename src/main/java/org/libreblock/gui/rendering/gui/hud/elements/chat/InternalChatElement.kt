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

package org.libreblock.gui.rendering.gui.hud.elements.chat

import de.bixilon.kmath.vec.vec2.f.MVec2f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.data.chat.message.internal.InternalChatMessage
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.hud.Skippable
import org.libreblock.util.delegate.RenderingDelegate.observeRendering

class InternalChatElement(guiRenderer: GUIRenderer) : AbstractChatElement(guiRenderer), Skippable, ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    private val chatProfile = profile.chat.internal
    private var active = false
        set(value) {
            field = value
            messages._active = value
            messages.forceSilentApply()
            forceApply()
        }
    override val skip: Boolean // skips hud draw and draws it in gui stage
        get() = chatProfile.hidden || active

    override val activeWhenHidden get() = true

    init {
        messages.fit = true // it shares the screen with the chat, the crosshair and the action bar
        messages.prefMaxSize = Vec2f(chatProfile.width, chatProfile.height)
        chatProfile::width.observeRendering(this, context = context) { messages.prefMaxSize = Vec2f(it, messages.prefMaxSize.y) }
        chatProfile::height.observeRendering(this, context = context) { messages.prefMaxSize = Vec2f(messages.prefMaxSize.x, it) }
        forceSilentApply()
    }


    fun receive(message: InternalChatMessage) {
        if (profile.chat.internal.hidden) return
        messages += message.raw
    }

    override fun forceSilentApply() {
        messages.silentApply()
        _size = Vec2f(messages.size.x + ChatElement.CHAT_INPUT_MARGIN * 2, messages.size.y + ChatElement.CHAT_INPUT_MARGIN * 2)
        cacheUpToDate = false
    }

    override fun onOpen() {
        active = true
        messages.onOpen()
    }

    override fun onClose() {
        active = false
        messages.onClose()
    }

    override fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        if (position.x < ChatElement.CHAT_INPUT_MARGIN) {
            return null
        }
        val offset = MVec2f(position)
        offset.x -= ChatElement.CHAT_INPUT_MARGIN

        val messagesSize = messages.size
        if (offset.y < messagesSize.y) {
            if (offset.x > messagesSize.x) {
                return null
            }
            return Pair(messages, offset.unsafe)
        }
        offset.y -= messagesSize.y
        return null
    }

    override fun onChildChange(child: Element) {
        forceSilentApply()
        super.onChildChange(child)
    }
}
