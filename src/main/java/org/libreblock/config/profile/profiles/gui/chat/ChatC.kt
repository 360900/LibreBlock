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

package org.libreblock.config.profile.profiles.gui.chat

import org.libreblock.config.profile.delegate.primitive.BooleanDelegate
import org.libreblock.config.profile.delegate.primitive.DoubleDelegate
import org.libreblock.config.profile.delegate.primitive.FloatDelegate
import org.libreblock.config.profile.delegate.types.EnumDelegate
import org.libreblock.config.profile.profiles.gui.GUIProfile
import org.libreblock.config.profile.profiles.gui.chat.internal.InternalC
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP

class ChatC(profile: GUIProfile) {
    val internal = InternalC(profile)

    /**
     * Hides the chat
     */
    var hidden by BooleanDelegate(profile, false)

    /**
     * The width of the chat in scaled pixels
     */
    var width by FloatDelegate(profile, 320f, arrayOf(40f..500f))

    /**
     * The height of the chat in scaled pixels
     */
    var height by FloatDelegate(profile, 180f, arrayOf(20f..500f))

    /**
     * The height of the chat in scaled pixels while it is not focused
     */
    var unfocusedHeight by FloatDelegate(profile, 90f, arrayOf(20f..500f))

    /**
     * Opacity of the chat text
     */
    var opacity by FloatDelegate(profile, 1.0f, arrayOf(0.0f..1.0f))

    /**
     * Opacity of text backgrounds
     */
    var textBackgroundOpacity by FloatDelegate(profile, 0.5f, arrayOf(0.0f..1.0f))

    /**
     * Draws the text background only for the chat; other texts use their own default opacity
     */
    var backgroundForChatOnly by BooleanDelegate(profile, true)

    /**
     * Additional line spacing of the chat
     */
    var lineSpacing by FloatDelegate(profile, 0.0f, arrayOf(0.0f..1.0f))

    /**
     * Scale of the chat
     */
    var scale by FloatDelegate(profile, 1.0f, arrayOf(0.0f..1.0f))

    /**
     * If false, the chat will appear in white
     * Will be sent to the server
     */
    var chatColors by BooleanDelegate(profile, true) // ToDo: Implement in the client

    /**
     * Chat mode
     * Will be sent to the server
     */
    var chatMode by EnumDelegate(profile, SettingsC2SP.ChatModes.EVERYTHING, SettingsC2SP.ChatModes)

    /**
     * Delay of player messages in seconds
     */
    var delay by DoubleDelegate(profile, 0.0, arrayOf(0.0..6.0))

    /**
     * Shows only player messages that are secure
     */
    var onlyShowSecureChat by BooleanDelegate(profile, false)

    /**
     * Signs sent chat messages and commands and sends the chat session to every server
     */
    var signChat by BooleanDelegate(profile, false)

    /**
     * Hides system messages that name a blocked player
     */
    var hideMatchedNames by BooleanDelegate(profile, true)

    /**
     * Keeps the chat input when closing the chat
     */
    var saveDrafts by BooleanDelegate(profile, false)

    /**
     * Shows command suggestions while typing; without it they show on Tab
     */
    var autoSuggestions by BooleanDelegate(profile, true)

    /**
     * Allows clicking web links in the chat
     */
    var webLinks by BooleanDelegate(profile, true)

    /**
     * Asks before opening a web link
     */
    var promptLinks by BooleanDelegate(profile, true)

    /**
     * What the narrator speaks
     */
    var narrator by EnumDelegate(profile, NarratorModes.OFF, NarratorModes)
}
