/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.input.key

import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.config.StaticConfiguration
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.chat.message.SimpleChatMessage
import org.libreblock.data.chat.type.DefaultMessageTypes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.input.key.manager.binding.BindingsManager
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.window.CursorModes
import org.libreblock.input.controls.DebugActions
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.entity.player.ChangeGameModeC2SP
import org.libreblock.util.KUtil.format
import org.libreblock.util.system.SystemUtil

object DebugKeyBindings {
    val DEBUG_POLYGON = libreblock("debug_polygon")
    val CURSOR_MODE = libreblock("cursor_mode")

    val PAUSE_INCOMING = libreblock("network_pause_incoming")
    val PAUSE_OUTGOING = libreblock("network_pause_outgoing")

    fun register(context: RenderContext) {
        val bindings = context.input.bindings

        bindings.registerRendering(context)
    }

    val COPY_LOCATION = libreblock("debug_copy_location")
    val SPECTATE = libreblock("debug_spectate")
    val FOCUS_PAUSE = libreblock("debug_focus_pause")

    fun registerPlay(context: RenderContext) {
        val bindings = context.input.bindings

        bindings.registerNetwork(context.requireSession())
    }

    /** Debug feedback: a chat line with the bold [debug.prefix] in yellow, or red for warnings */
    fun PlaySession.debugFeedback(key: String, warning: Boolean = false, vararg data: Any?) {
        val prefix = TextComponent(language.forceTranslate(minecraft("debug.prefix")).message, color = if (warning) ChatColors.RED else ChatColors.YELLOW).bold()
        chat.client(SimpleChatMessage(BaseComponent(prefix, " ", language.forceTranslate(minecraft(key), data = data)), registries.messageType[DefaultMessageTypes.CHAT]!!))
    }

    private fun f3(key: KeyCodes) = KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(key))

    private fun BindingsManager.registerDebug(context: RenderContext, session: PlaySession) {
        register(COPY_LOCATION, f3(KeyCodes.KEY_C)) {
            val player = session.player
            val position = player.physics.position
            val rotation = player.physics.rotation
            val dimension = session.world.name?.toString() ?: return@register
            SystemUtil.api?.setClipboard(DebugActions.copyLocation(dimension, position.x, position.y, position.z, rotation.yaw, rotation.pitch))
            session.debugFeedback("debug.copy_location.message")
        }
        register(SPECTATE, f3(KeyCodes.KEY_N)) {
            val player = session.player
            session.connection.send(ChangeGameModeC2SP(DebugActions.spectatorSwitch(player.gamemode, player.previousGamemode)))
        }
        register(FOCUS_PAUSE, f3(KeyCodes.KEY_P)) {
            val profile = context.environment.profiles.controls
            profile.pauseOnLostFocus = !profile.pauseOnLostFocus
            session.debugFeedback(if (profile.pauseOnLostFocus) "debug.pause_focus.on" else "debug.pause_focus.off")
        }
    }

    private fun BindingsManager.registerNetwork(session: PlaySession) {
        register(PAUSE_INCOMING, KeyBinding(
            KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4),
            KeyActions.STICKY to setOf(KeyCodes.KEY_I),
            ignoreConsumer = true,
        )) {
            val connection = session.connection.nullCast<NetworkConnection>() ?: return@register
            session?.util?.sendDebugMessage("Pausing incoming packets: ${it.format()}")
            connection.client!!.receiver.paused = it
        }

        register(PAUSE_OUTGOING, KeyBinding(
            KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4),
            KeyActions.STICKY to setOf(KeyCodes.KEY_O),
            ignoreConsumer = true,
        )) {
            val connection = session.connection.nullCast<NetworkConnection>() ?: return@register
            session?.util?.sendDebugMessage("Pausing outgoing packets: ${it.format()}")
            connection.client!!.sender.paused = it
        }
    }

    private fun BindingsManager.registerRendering(context: RenderContext) {
        val session = context.session

        register(DEBUG_POLYGON, KeyBinding(
            KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4),
            KeyActions.STICKY to setOf(KeyCodes.KEY_P),
        )) {
            val nextMode = if(it) PolygonModes.LINE else PolygonModes.FILL
            context.framebuffer.world.polygonMode = nextMode
            session?.util?.sendDebugMessage("Polygon mode: ${nextMode.format()}")
        }


        register(CURSOR_MODE, KeyBinding(
            KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4),
            KeyActions.PRESS to setOf(KeyCodes.KEY_M),
            ignoreConsumer = true,
        ), pressed = StaticConfiguration.DEBUG_MODE) {
            val next = when (context.window.cursorMode) {
                CursorModes.DISABLED -> CursorModes.NORMAL
                CursorModes.NORMAL -> CursorModes.DISABLED
                CursorModes.HIDDEN -> CursorModes.NORMAL
            }
            context.window.cursorMode = next
            session?.util?.sendDebugMessage("Cursor mode: ${next.format()}")
        }
    }
}
