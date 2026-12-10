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

package org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.primitive.ColorElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.singleplayer.SingleplayerWorld
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class WorldEntryElement(
    guiRenderer: GUIRenderer,
    val world: SingleplayerWorld,
    private val onSelect: (WorldEntryElement) -> Unit,
    private val onPlay: (WorldEntryElement) -> Unit,
) : Element(guiRenderer) {
    private val background = ColorElement(guiRenderer, Vec2f.EMPTY, NORMAL_COLOR)
    private val name = TextElement(guiRenderer, world.name, background = null, parent = this)
    private val folder = TextElement(guiRenderer, line("selectWorld.folder", world.directoryName), background = null, parent = this)
    private val lastPlayed = TextElement(guiRenderer, lastPlayedText(world), background = null, parent = this)
    private val gameMode = TextElement(guiRenderer, line("selectWorld.gameMode", world.gameMode), background = null, parent = this)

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
            val textWidth = (value.x - TEXT_MARGIN * 2).coerceAtLeast(1.0f)
            name.prefMaxSize = Vec2f(textWidth, 12.0f)
            folder.prefMaxSize = Vec2f(textWidth, 11.0f)
            lastPlayed.prefMaxSize = Vec2f(textWidth, 11.0f)
            gameMode.prefMaxSize = Vec2f(textWidth / 2, 11.0f)
            cacheUpToDate = false
        }

    init {
        size = Vec2f(0.0f, ROW_HEIGHT)
    }

    override fun forceSilentApply() {
        background.size = Vec2f(size.x, ROW_HEIGHT)
        cacheUpToDate = false
    }

    override fun onChildChange(child: Element) {
        cacheUpToDate = false
        super.onChildChange(child)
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
        name.render(offset + Vec2f(TEXT_MARGIN, 2.0f), consumer, options)
        folder.render(offset + Vec2f(TEXT_MARGIN, 13.0f), consumer, options)
        lastPlayed.render(offset + Vec2f(TEXT_MARGIN, 24.0f), consumer, options)
        gameMode.render(offset + Vec2f(size.x - gameMode.size.x - TEXT_MARGIN, 13.0f), consumer, options)
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button == MouseButtons.LEFT && action == MouseActions.PRESS) {
            onSelect(this)
            if (count >= 2) onPlay(this)
        }
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (key == KeyCodes.KEY_ENTER && type == KeyChangeTypes.PRESS) onPlay(this)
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
        const val ROW_HEIGHT = 38.0f
        private const val TEXT_MARGIN = 3.0f

        private val NORMAL_COLOR = RGBAColor(0, 0, 0, 60)
        private val HOVERED_COLOR = RGBAColor(0, 0, 0, 120)
        private val SELECTED_COLOR = RGBAColor(255, 255, 255, 60)
        private val FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

        private fun line(key: String, value: Any): TextComponent {
            val label = IntegratedLanguage.LANGUAGE.forceTranslate(libreblock(key)).message
            return TextComponent("$label: $value").color(ChatColors.GRAY)
        }

        private fun lastPlayedText(world: SingleplayerWorld): TextComponent {
            val time = world.lastPlayed ?: return line("selectWorld.lastPlayed", IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("selectWorld.never")).message)
            return line("selectWorld.lastPlayed", FORMAT.format(java.time.Instant.ofEpochMilli(time.toEpochMilliseconds()).atZone(ZoneId.systemDefault())))
        }
    }
}
