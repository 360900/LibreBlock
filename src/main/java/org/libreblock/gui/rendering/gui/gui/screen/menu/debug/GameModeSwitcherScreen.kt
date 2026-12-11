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

package org.libreblock.gui.rendering.gui.gui.screen.menu.debug

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.packets.c2s.play.entity.player.ChangeGameModeC2SP

/** Game Mode Switcher (F3+F4) of spec ui/debug-overlay, Behavior 6.5. */
class GameModeSwitcherScreen(guiRenderer: GUIRenderer) : Screen(guiRenderer) {
    override val menuBlur get() = false
    private val session = guiRenderer.context.requireSession()
    var selected: Gamemodes = defaultSelection(session.player.gamemode, session.player.previousGamemode)
        private set

    override fun onOpen() {
        super.onOpen()
        selected = defaultSelection(session.player.gamemode, session.player.previousGamemode)
        cacheUpToDate = false
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (key == KeyCodes.KEY_F4 && type == KeyChangeTypes.PRESS) {
            selected = nextMode(selected)
            cacheUpToDate = false
            return true
        }
        if (key == KeyCodes.KEY_F3 && type == KeyChangeTypes.RELEASE) {
            applySelection()
            return true
        }
        return super.onKey(key, type)
    }

    private fun applySelection() {
        val current = session.player.gamemode
        if (selected != current) {
            session.player.previousGamemode = current
            session.connection.send(ChangeGameModeC2SP(selected))
        }
        guiRenderer.gui.pop()
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val canvas = HudCanvas(guiRenderer, offset, consumer, options)
        val width = 128
        val height = 74
        val left = (canvas.width - width) / 2
        val top = (canvas.height - height) / 2
        canvas.fill(left, top, left + width, top + height, 0xC0101010.toInt())
        val title = TextComponent(label(selected))
        canvas.text(title, left + (width - canvas.width(title)) / 2, top + 8, HudCanvas.WHITE)
        val slotStart = left + (width - ORDER.size * 28 + 4) / 2
        for ((index, mode) in ORDER.withIndex()) {
            val sx = slotStart + index * 28
            val sy = top + 24
            val border = if (mode == selected) 0xFFFFFFFF.toInt() else 0xFF606060.toInt()
            canvas.fill(sx - 1, sy - 1, sx + 25, sy + 25, border)
            canvas.fill(sx, sy, sx + 24, sy + 24, if (mode == selected) 0xFF385070.toInt() else 0xFF202020.toInt())
            val icon = TextComponent(label(mode).take(2))
            canvas.text(icon, sx + (24 - canvas.width(icon)) / 2, sy + 8, HudCanvas.WHITE)
        }
        val hint = TextComponent("[F4] Next").color(ChatColors.GRAY)
        canvas.text(hint, left + (width - canvas.width(hint)) / 2, top + height - 15, HudCanvas.WHITE)
    }

    companion object : GUIBuilder<LayoutedGUIElement<GameModeSwitcherScreen>> {
        val ORDER = listOf(Gamemodes.CREATIVE, Gamemodes.SURVIVAL, Gamemodes.ADVENTURE, Gamemodes.SPECTATOR)

        fun defaultSelection(current: Gamemodes, previous: Gamemodes?): Gamemodes {
            if (previous != null) return previous
            return if (current == Gamemodes.CREATIVE) Gamemodes.SURVIVAL else Gamemodes.CREATIVE
        }

        fun nextMode(mode: Gamemodes): Gamemodes {
            val index = ORDER.indexOf(mode)
            return ORDER[(index + 1) % ORDER.size]
        }

        private fun label(mode: Gamemodes) = when (mode) {
            Gamemodes.CREATIVE -> "Creative"
            Gamemodes.SURVIVAL -> "Survival"
            Gamemodes.ADVENTURE -> "Adventure"
            Gamemodes.SPECTATOR -> "Spectator"
        }

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<GameModeSwitcherScreen> {
            return LayoutedGUIElement(GameModeSwitcherScreen(guiRenderer))
        }
    }
}
