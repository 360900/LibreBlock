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

package org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.client.server.ServerData
import org.libreblock.client.server.ServerPingState
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasElement
import org.libreblock.gui.rendering.gui.atlas.AtlasManager
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import kotlin.math.floor

/** Server list sprites, status icons and row hit regions (spec ui/multiplayer-realms sections 5 and 6). */
object ServerListSprites {
    val ATLAS = libreblock("server_list/sprites")
    private val PINGING = Pair<String, Any?>("multiplayer.status.pinging", null)
    private val DOTS = arrayOf("O o o", "o O o", "o o O", "o O o")

    private val SPRITES: Map<String, Pair<Int, Int>> = buildMap {
        for (name in listOf("incompatible", "unreachable", "ping_1", "ping_2", "ping_3", "ping_4", "ping_5", "pinging_1", "pinging_2", "pinging_3", "pinging_4", "pinging_5")) put("server_list/$name", Pair(10, 8))
        for (name in listOf("join", "move_up", "move_down")) {
            put("server_list/$name", Pair(32, 32))
            put("server_list/${name}_highlighted", Pair(32, 32))
        }
    }

    fun register(atlas: AtlasManager) {
        val data: MutableMap<String, Any> = HashMap()
        for ((path, size) in SPRITES) {
            data[path] = mapOf("0" to mapOf("texture" to "minecraft:gui/sprites/$path", "resolution" to listOf(size.first, size.second)))
        }
        atlas.load(ATLAS, data)
    }

    operator fun get(gui: GUIRenderer, path: String): AtlasElement? = gui.atlas.getOrNull(ATLAS)?.get(path)

    fun draw(gui: GUIRenderer, path: String, offset: Vec2f, x: Float, y: Float, width: Float, height: Float, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val sprite = this[gui, path] ?: return
        consumer.addQuad(Vec2f(offset.x + x, offset.y + y), Vec2f(offset.x + x + width, offset.y + y + height), sprite.texture, sprite.uvStart, sprite.uvEnd, ChatColors.WHITE, options)
    }

    fun latency(ping: Long) = "server_list/" + when {
        ping < 150 -> "ping_5"
        ping < 300 -> "ping_4"
        ping < 600 -> "ping_3"
        ping < 1000 -> "ping_2"
        else -> "ping_1"
    }

    fun pinging(time: Long, row: Int): String {
        val raw = ((time / 100 + 2 * row) % 8).toInt()
        return "server_list/pinging_${(if (raw <= 4) raw else 8 - raw) + 1}"
    }

    fun status(server: ServerData, time: Long, row: Int): String {
        val state = server.state // read before the pending icon, which is set first
        return if (server.iconPending) server.pingSprite else status(state, server, time, row)
    }

    private fun status(state: ServerPingState, server: ServerData, time: Long, row: Int) = when (state) {
        ServerPingState.INITIAL -> "server_list/ping_1"
        ServerPingState.PINGING -> pinging(time, row).also { server.pingSprite = it }
        ServerPingState.UNREACHABLE -> "server_list/unreachable"
        ServerPingState.INCOMPATIBLE -> "server_list/incompatible"
        ServerPingState.SUCCESSFUL -> latency(server.ping)
    }

    fun tooltip(server: ServerData): Pair<String, Any?> {
        val state = server.state
        return if (server.iconPending) PINGING else tooltip(state, server)
    }

    private fun tooltip(state: ServerPingState, server: ServerData): Pair<String, Any?> = when (state) {
        ServerPingState.INITIAL, ServerPingState.PINGING -> PINGING
        ServerPingState.UNREACHABLE -> Pair("multiplayer.status.no_connection", null)
        ServerPingState.INCOMPATIBLE -> Pair("multiplayer.status.incompatible", null)
        ServerPingState.SUCCESSFUL -> Pair("multiplayer.status.ping", server.ping)
    }

    fun dots(time: Long) = DOTS[((time / 300) % 4).toInt()]

    enum class IconActions { JOIN, MOVE_UP, MOVE_DOWN }

    fun iconAction(position: Vec2f, row: Int, count: Int) = iconAction(floor(position.x).toInt(), floor(position.y).toInt(), row, count)

    /** The favicon overlay action under relative icon coordinates. */
    fun iconAction(dx: Int, dy: Int, row: Int, count: Int): IconActions? {
        if (dx !in 0 until 32 || dy !in 0 until 32) return null
        if (dx >= 16) return IconActions.JOIN
        if (dy < 16) return if (row > 0) IconActions.MOVE_UP else null
        return if (row < count - 1) IconActions.MOVE_DOWN else null
    }
}
