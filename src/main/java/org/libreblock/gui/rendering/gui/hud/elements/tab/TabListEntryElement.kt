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

package org.libreblock.gui.rendering.gui.hud.elements.tab

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.concurrent.pool.io.DefaultIOPool
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments.Companion.getOffset
import org.libreblock.gui.rendering.gui.elements.Pollable
import org.libreblock.gui.rendering.gui.elements.primitive.AtlasImageElement
import org.libreblock.gui.rendering.gui.elements.primitive.ColorElement
import org.libreblock.gui.rendering.gui.elements.primitive.DynamicImageElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.util.KUtil.nullCompare
import java.util.*

class TabListEntryElement(
    guiRenderer: GUIRenderer,
    val tabList: TabListElement,
    uuid: UUID,
    val item: PlayerAdditional,
    width: Float,
) : Element(guiRenderer), Pollable, Comparable<TabListEntryElement> {

    init {
        _parent = tabList
    }

    private val background: ColorElement

    private val skinElement = DynamicImageElement(guiRenderer, null, uvStart = Vec2f(0.125f), uvEnd = Vec2f(0.25f), size = Vec2f(8, 8), parent = this)

    // private val skinElement = ImageElement(guiRenderer, guiRenderer.context.textureManager.steveTexture, uvStart = Vec2f(0.125), uvEnd = Vec2f(0.25), size = Vec2i(512, 512))
    private val nameElement = TextElement(guiRenderer, "", background = null, properties = TextRenderProperties(allowNewLine = false), parent = this)
    private lateinit var pingElement: AtlasImageElement

    private var displayName: ChatComponent = item.tabDisplayName
    private var ping = item.ping
    private var gamemode: Gamemodes = item.gamemode
    private var name: String = item.name
    private var teamName = item.team?.name

    override var prefSize: Vec2f = Vec2f.EMPTY
    override var prefMaxSize: Vec2f
        get() = Vec2f(width, HEIGHT)
        set(value) = Unit
    override var size: Vec2f
        get() = maxSize
        set(value) = Unit

    var width: Float = width
        set(value) {
            if (value == field) {
                return
            }
            field = value
            forceApply()
        }

    init {
        background = ColorElement(guiRenderer, size, RGBAColor(120, 120, 120, 130))
        DefaultIOPool += { skinElement.texture = context.textures.skins.getSkin(uuid, item.properties, fetch = guiRenderer.context.requireSession().connection.nullCast<NetworkConnection>()?.client?.encrypted == true, async = false)?.texture }
        forceSilentApply()
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        background.render(offset, consumer, options)
        skinElement.render(offset + Vec2f(PADDING, PADDING), consumer, options)
        nameElement.render(offset + Vec2f(skinElement.size.x + PADDING * 3, PADDING), consumer, options)
        pingElement.render(offset + Vec2f(HorizontalAlignments.RIGHT.getOffset(maxSize.x, pingElement.size.x + PADDING), PADDING), consumer, options)
    }

    override fun forceSilentApply() {
        // ToDo (Performance): If something changed, should we just prepare the changed
        pingElement = AtlasImageElement(guiRenderer, tabList.atlas.getPing(ping))
        nameElement.prefMaxSize = Vec2f(maxOf(0.0f, maxSize.x - pingElement.size.x - skinElement.size.x - INNER_MARGIN), HEIGHT)

        nameElement.text = displayName

        this.prefSize = Vec2f((PADDING * 6) + skinElement.size.x + nameElement.prefSize.x + INNER_MARGIN + pingElement.prefSize.x, HEIGHT)
        background.size = size
        cacheUpToDate = false
    }

    override fun poll(): Boolean {
        val displayName = item.tabDisplayName
        val ping = item.ping
        val gamemode = item.gamemode
        val name = item.name
        val teamName = item.team?.name

        if (this.ping == ping && this.displayName == displayName && this.gamemode == gamemode && this.name == name && this.teamName == teamName) {
            return false
        }

        this.ping = ping
        this.displayName = displayName
        this.gamemode = gamemode
        this.name = name
        this.teamName = teamName

        return true
    }

    override fun compareTo(other: TabListEntryElement): Int {
        if (this.item.listPriority != other.item.listPriority) {
            return other.item.listPriority.compareTo(this.item.listPriority)
        }

        if (this.gamemode != other.gamemode) {
            if (this.gamemode == Gamemodes.SPECTATOR) {
                return 1
            }
            if (other.gamemode == Gamemodes.SPECTATOR) {
                return -1
            }
        }

        this.teamName?.nullCompare(other.teamName)?.let { return it }

        this.name.lowercase().nullCompare(other.name.lowercase())?.let { return it }

        return 0
    }

    override fun toString(): String {
        return displayName.legacy
    }

    companion object {
        const val HEIGHT = 11.0f
        const val INNER_MARGIN = 5.0f
        const val PADDING = 1.0f
    }
}
