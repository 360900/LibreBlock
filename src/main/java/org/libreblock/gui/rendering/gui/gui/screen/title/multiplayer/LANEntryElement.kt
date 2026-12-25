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
import kotlin.math.floor
import org.libreblock.client.server.LANServerListener
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.RowNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer

/** A discovered LAN world (spec ui/multiplayer-realms section 6.7). */
class LANEntryElement(
    guiRenderer: GUIRenderer,
    screen: MultiplayerScreen,
    val server: LANServerListener.LANServer,
    hideAddress: Boolean,
) : ServerListEntry(guiRenderer, screen) {
    private val title = text(ScreenText.tr(context, "lanServer.title"), WHITE)
    private val motd = text(server.motd, GRAY)
    private val address = text(if (hideAddress) ScreenText.tr(context, "selectServer.hiddenAddress") else server.address, GRAY)

    override fun rowTitle(output: NarrationOutput) = RowNarration.lan(output, server.motd)

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        renderBackground(offset, consumer, options)
        val content = offset + CONTENT
        title.render(content + Vec2f(35.0f, 1.0f), consumer, options)
        motd.render(content + Vec2f(35.0f, 12.0f), consumer, options)
        address.render(content + Vec2f(35.0f, 23.0f), consumer, options)
    }
}

/** The LAN scanning row between saved and discovered servers (spec ui/multiplayer-realms section 6.6). */
class LANHeaderElement(
    guiRenderer: GUIRenderer,
    screen: MultiplayerScreen,
) : ServerListEntry(guiRenderer, screen) {
    private val scanning: TextElement = text(ScreenText.tr(context, "lanServer.scanning"), WHITE, HorizontalAlignments.CENTER)
    private var shown = ServerListSprites.dots(System.currentTimeMillis())
    private val dots: TextElement = text(shown, GRAY, HorizontalAlignments.CENTER)

    override val joinable get() = false

    override fun rowTitle(output: NarrationOutput) = output.tr("lanServer.scanning")

    fun relabel() {
        scanning.text = ScreenText.tr(context, "lanServer.scanning")
    }

    override fun tick() {
        val text = ServerListSprites.dots(System.currentTimeMillis())
        if (text == shown) return
        shown = text
        dots.text = text
    }

    /** The header is selectable like any row, so it gets the selection outline too. */
    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        renderBackground(offset, consumer, options)
        val y = (ROW_HEIGHT - 2 * 9.0f) / 2.0f
        scanning.render(offset + Vec2f(floor((size.x - scanning.size.x) / 2.0f), y), consumer, options)
        dots.render(offset + Vec2f(floor((size.x - dots.size.x) / 2.0f), y + 9.0f), consumer, options)
    }
}
