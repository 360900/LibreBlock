/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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
import de.bixilon.kutil.array.ByteArrayUtil.toHex
import de.bixilon.kutil.hash.HashUtil.sha256
import org.libreblock.client.server.ServerData
import org.libreblock.client.server.ServerIcons
import org.libreblock.client.server.ServerPingState
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.RowNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.primitive.ColorElement
import org.libreblock.gui.rendering.gui.elements.primitive.DynamicImageElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.textures.TextureUtil.texture

/** A saved server row (spec ui/multiplayer-realms section 5). */
class ServerEntryElement(
    guiRenderer: GUIRenderer,
    screen: MultiplayerScreen,
    val server: ServerData,
    val index: Int,
    private val count: Int,
) : ServerListEntry(guiRenderer, screen) {
    private val favicon = DynamicImageElement(guiRenderer, defaultFavicon(guiRenderer), size = ICON_SIZE, parent = this)
    private val overlay = ColorElement(guiRenderer, ICON_SIZE, OVERLAY_COLOR)
    private val name = text(server.name, WHITE)
    private val motd = text(ChatComponent.EMPTY, GRAY)
    private val status = text(ChatComponent.EMPTY, GRAY)
    private var icon: ByteArray? = null
    private var shown: List<Any?> = emptyList()

    init {
        update()
    }

    /** Statement 41 of ui/narration; a server not yet pinged narrates as online with ping 0 and a null message of the day. */
    override fun rowTitle(output: NarrationOutput): String {
        val state = when (server.state) {
            ServerPingState.PINGING -> RowNarration.ServerStates.PINGING
            ServerPingState.UNREACHABLE -> RowNarration.ServerStates.UNREACHABLE
            ServerPingState.INCOMPATIBLE -> RowNarration.ServerStates.INCOMPATIBLE
            else -> RowNarration.ServerStates.ONLINE
        }
        val pinged = server.state != ServerPingState.INITIAL
        return RowNarration.server(output, server.name, state, if (pinged) server.ping.coerceAtLeast(0) else 0, if (pinged) server.motd.plain else null, server.version.plain, server.playerCount, server.players.map { it.plain })
    }

    private val statusText: ChatComponent
        get() = if (server.state == ServerPingState.INCOMPATIBLE) ChatComponent.plain(server.version.plain, TextComponent().color(ChatColors.RED), restricted = true) else server.status

    override fun tick() {
        update()
        if (server.state == ServerPingState.PINGING) cacheUpToDate = false
    }

    private fun update() {
        val state = listOf(server.name, server.motd, server.status, server.version, server.state, server.ping, server.iconPending)
        if (state != shown) {
            shown = state
            name.text = server.name
            motd.text = server.motd
            status.text = statusText
            cacheUpToDate = false
        }
        val bytes = server.icon
        if (bytes === icon) return
        icon = bytes
        if (bytes == null) {
            favicon.texture = defaultFavicon(guiRenderer)
        } else if (!ServerIcons.uploadable(bytes)) {
            server.icon = null
            icon = null
            favicon.texture = defaultFavicon(guiRenderer)
            screen.save()
        } else {
            favicon.texture = context.textures.dynamic.pushRaw("favicon:${bytes.sha256().toHex()}") { bytes }
        }
        cacheUpToDate = false
    }

    /** Lets go of the uploaded icon; the next update uploads it again. */
    fun release() {
        if (icon == null) return
        icon = null
        favicon.texture = null
    }

    override var size: Vec2f
        get() = super.size
        set(value) {
            super.size = value
            @Suppress("USELESS_CAST")
            (motd as TextElement?)?.prefMaxSize = Vec2f(maxOf(1.0f, value.x - 4.0f - 34.0f), 18.0f)
        }

    private val contentWidth get() = size.x - 4.0f
    private val iconX get() = contentWidth - 15.0f
    private val statusX get() = iconX - status.size.x - 5.0f

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        renderBackground(offset, consumer, options)
        val content = offset + CONTENT
        if (favicon.texture != null) favicon.render(content, consumer, options)
        name.render(content + Vec2f(35.0f, 1.0f), consumer, options)
        motd.render(content + Vec2f(35.0f, 12.0f), consumer, options)
        ServerListSprites.draw(guiRenderer, ServerListSprites.status(server, System.currentTimeMillis(), index), content, iconX, 0.0f, 10.0f, 8.0f, consumer, options)
        status.render(content + Vec2f(statusX, 1.0f), consumer, options)

        val mouse = mouse ?: return
        overlay.render(content, consumer, options)
        val hovered = ServerListSprites.iconAction(mouse - CONTENT, index, count)
        ServerListSprites.draw(guiRenderer, if (hovered == ServerListSprites.IconActions.JOIN) "server_list/join_highlighted" else "server_list/join", content, 0.0f, 0.0f, 32.0f, 32.0f, consumer, options)
        if (index > 0) ServerListSprites.draw(guiRenderer, if (hovered == ServerListSprites.IconActions.MOVE_UP) "server_list/move_up_highlighted" else "server_list/move_up", content, 0.0f, 0.0f, 32.0f, 32.0f, consumer, options)
        if (index < count - 1) ServerListSprites.draw(guiRenderer, if (hovered == ServerListSprites.IconActions.MOVE_DOWN) "server_list/move_down_highlighted" else "server_list/move_down", content, 0.0f, 0.0f, 32.0f, 32.0f, consumer, options)
    }

    override fun click(position: Vec2f, count: Int): Boolean {
        when (ServerListSprites.iconAction(position, index, this.count)) {
            ServerListSprites.IconActions.JOIN -> screen.join(this)
            ServerListSprites.IconActions.MOVE_UP -> screen.swap(index, index - 1)
            ServerListSprites.IconActions.MOVE_DOWN -> screen.swap(index, index + 1)
            null -> return false
        }
        return true
    }

    override fun tooltip(position: Vec2f): ChatComponent? {
        if (position.y < 0.0f || position.y > 8.0f) return null
        if (position.x >= iconX && position.x <= iconX + 10.0f) {
            val (key, argument) = ServerListSprites.tooltip(server)
            return if (argument == null) ScreenText.tr(context, key) else ScreenText.tr(context, key, argument)
        }
        if (server.iconPending || server.state != ServerPingState.SUCCESSFUL && server.state != ServerPingState.INCOMPATIBLE) return null
        if (position.x < statusX || position.x > statusX + status.size.x || server.players.isEmpty()) return null
        val lines = BaseComponent()
        for ((index, line) in server.players.withIndex()) {
            if (index > 0) lines += TextComponent("\n")
            lines += line
        }
        return lines
    }

    companion object {
        private val ICON_SIZE = Vec2f(32.0f, 32.0f)
        private val OVERLAY_COLOR = RGBAColor(0x90, 0x90, 0x90, 0xA0)

        fun defaultFavicon(guiRenderer: GUIRenderer): DynamicTexture? {
            val assets = try {
                guiRenderer.context.environment.assets
            } catch (_: Throwable) {
                return null
            }
            for (name in listOf(minecraft("misc/unknown_server"), libreblock("misc/unknown_server"))) {
                val data = assets.getOrNull(name.texture())?.use { it.readBytes() } ?: continue
                return guiRenderer.context.textures.dynamic.pushRaw("server-icon:default:$name", async = false) { ServerIcons.fit(data) }
            }
            return null
        }
    }
}
