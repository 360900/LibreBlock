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
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.hash.HashUtil.sha256
import de.bixilon.kutil.primitive.IntUtil.thousands
import de.bixilon.kutil.unit.UnitFormatter.format
import org.libreblock.client.server.FaviconManager.favicon
import org.libreblock.client.server.FaviconManager.saveFavicon
import org.libreblock.client.server.ServerCard
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.primitive.ColorElement
import org.libreblock.gui.rendering.gui.elements.primitive.DynamicImageElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.protocol.network.session.status.StatusSessionStates
import org.libreblock.protocol.status.ServerStatus
import org.libreblock.protocol.status.StatusPong

class ServerEntryElement(
    guiRenderer: GUIRenderer,
    val card: ServerCard,
    private val onSelect: (ServerEntryElement) -> Unit,
    private val onJoin: (ServerEntryElement) -> Unit,
) : Element(guiRenderer) {
    private val background = ColorElement(guiRenderer, Vec2f.EMPTY, NORMAL_COLOR)
    private val iconBackground = ColorElement(guiRenderer, ICON_SIZE, ICON_COLOR)
    private val favicon = DynamicImageElement(guiRenderer, defaultFavicon(guiRenderer), size = ICON_SIZE, parent = this)
    private val name = TextElement(guiRenderer, card.server.name, background = null, parent = this)
    private val motd = TextElement(guiRenderer, ChatComponent.EMPTY, background = null, parent = this)
    private val players = TextElement(guiRenderer, ChatComponent.EMPTY, background = null, parent = this)
    private val version = TextElement(guiRenderer, ChatComponent.EMPTY, background = null, parent = this)
    private val latency = TextElement(guiRenderer, ChatComponent.EMPTY, background = null, parent = this)

    private var lastState: StatusSessionStates = StatusSessionStates.WAITING
    private var lastStatus: ServerStatus? = null
    private var lastPong: StatusPong? = null
    private var lastError: Throwable? = null
    private var faviconHash: String? = null
    private var storedFaviconLoaded = false

    var selected = false
        set(value) {
            if (field == value) return
            field = value
            updateBackground()
        }

    private var hovered = false
        set(value) {
            if (field == value) return
            field = value
            updateBackground()
        }

    override val canFocus get() = true

    override var size: Vec2f
        get() = super.size
        set(value) {
            super.size = value
            background.size = Vec2f(value.x, ROW_HEIGHT)
            val textWidth = (value.x - TEXT_X - RIGHT_WIDTH).coerceAtLeast(1.0f)
            name.prefMaxSize = Vec2f(textWidth, 11.0f)
            motd.prefMaxSize = Vec2f(textWidth, 20.0f)
            cacheUpToDate = false
        }

    init {
        size = Vec2f(0.0f, ROW_HEIGHT)
        update()
    }

    override fun forceSilentApply() {
        background.size = Vec2f(size.x, ROW_HEIGHT)
        cacheUpToDate = false
    }

    override fun onChildChange(child: Element) {
        cacheUpToDate = false
        super.onChildChange(child)
    }

    override fun tick() {
        val ping = card.ping
        if (ping.state != lastState || ping.status !== lastStatus || ping.pong != lastPong || ping.error !== lastError) {
            update()
        }
    }

    private fun update() {
        val ping = card.ping
        lastState = ping.state
        lastStatus = ping.status
        lastPong = ping.pong
        lastError = ping.error

        val status = ping.status
        val error = ping.error
        when {
            error != null -> {
                motd.text = IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("multiplayer.status.cannot_connect"))
                players.text = ChatComponent.EMPTY
                version.text = ChatComponent.EMPTY
                latency.text = ChatComponent.EMPTY
            }
            status != null -> {
                motd.text = status.motd ?: ChatComponent.EMPTY
                players.text = playersText(status.usedSlots, status.slots)
                version.text = TextComponent(ping.serverVersion?.name ?: status.serverBrand ?: IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("multiplayer.status.unknown")).message).color(ChatColors.DARK_GRAY)
                latency.text = latencyText()
                status.favicon?.let { bytes -> saveFavicon(bytes) }
            }
            else -> {
                motd.text = IntegratedLanguage.LANGUAGE.translate(ping.state)
                players.text = ChatComponent.EMPTY
                version.text = ChatComponent.EMPTY
                latency.text = ChatComponent.EMPTY
            }
        }
        if (status?.favicon == null && !storedFaviconLoaded) {
            storedFaviconLoaded = true
            loadFavicon(card.server.favicon)
        }
        cacheUpToDate = false
    }

    private fun playersText(used: Int?, slots: Int?): ChatComponent {
        if (used == null || slots == null) return IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("multiplayer.status.unknown"))
        return TextComponent("${used.thousands()} / ${slots.thousands()}").color(ChatColors.GRAY)
    }

    private fun latencyText(): ChatComponent {
        val latency = card.ping.pong?.latency ?: return ChatComponent.EMPTY
        val color = when {
            latency.inWholeMilliseconds < 150 -> ChatColors.GREEN
            latency.inWholeMilliseconds < 300 -> ChatColors.YELLOW
            else -> ChatColors.RED
        }
        return TextComponent(latency.format()).color(color)
    }

    private fun saveFavicon(bytes: ByteArray) {
        val hash = bytes.sha256().toHex()
        if (card.server.faviconHash != hash) {
            DefaultThreadPool += { card.server.saveFavicon(bytes, hash) }
        }
        loadFavicon(bytes, hash)
    }

    private fun loadFavicon(bytes: ByteArray?, hash: String? = null) {
        bytes ?: return
        val identifier = hash ?: card.server.faviconHash ?: bytes.sha256().toHex()
        if (faviconHash == identifier) return
        faviconHash = identifier
        favicon.texture = context.textures.dynamic.pushRaw("favicon:$identifier") { bytes }
        cacheUpToDate = false
    }

    private fun updateBackground() {
        background.color = when {
            selected -> SELECTED_COLOR
            hovered -> HOVERED_COLOR
            else -> NORMAL_COLOR
        }
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        background.render(offset, consumer, options)
        iconBackground.render(offset + ICON_ORDER, consumer, options)
        if (favicon.texture != null) {
            favicon.render(offset + ICON_ORDER, consumer, options)
        }
        name.render(offset + Vec2f(TEXT_X, 2.0f), consumer, options)
        motd.render(offset + Vec2f(TEXT_X, 13.0f), consumer, options)

        val size = size
        players.render(offset + Vec2f(size.x - players.size.x - 3.0f, 2.0f), consumer, options)
        version.render(offset + Vec2f(size.x - version.size.x - 3.0f, 13.0f), consumer, options)
        latency.render(offset + Vec2f(size.x - latency.size.x - 3.0f, 24.0f), consumer, options)
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button == MouseButtons.LEFT && action == MouseActions.PRESS) {
            onSelect(this)
            if (count >= 2) onJoin(this)
        }
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (key == KeyCodes.KEY_ENTER && type == KeyChangeTypes.PRESS) {
            onJoin(this)
        }
        return true
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        hovered = true
        context.window.cursorShape = CursorShapes.HAND
        return true
    }

    override fun onMouseLeave(): Boolean {
        hovered = false
        context.window.resetCursor()
        return true
    }

    companion object {
        private fun defaultFavicon(guiRenderer: GUIRenderer): DynamicTexture? {
            val assets = try {
                guiRenderer.context.environment.assets
            } catch (_: Throwable) {
                return null
            }
            for (name in listOf(libreblock("misc/unknown_server"), minecraft("misc/unknown_server"))) {
                val data = assets.getOrNull(name.texture())?.use { it.readBytes() } ?: continue
                return guiRenderer.context.textures.dynamic.pushRaw("server-icon:default:$name", async = false) { data }
            }
            return null
        }

        const val ROW_HEIGHT = 36.0f

        private val ICON_SIZE = Vec2f(32.0f, 32.0f)
        private val ICON_ORDER = Vec2f(2.0f, 2.0f)
        private const val TEXT_X = 38.0f
        private const val RIGHT_WIDTH = 72.0f

        private val NORMAL_COLOR = RGBAColor(0, 0, 0, 60)
        private val HOVERED_COLOR = RGBAColor(0, 0, 0, 120)
        private val SELECTED_COLOR = RGBAColor(255, 255, 255, 60)
        private val ICON_COLOR = RGBAColor(0, 0, 0, 120)
    }
}
