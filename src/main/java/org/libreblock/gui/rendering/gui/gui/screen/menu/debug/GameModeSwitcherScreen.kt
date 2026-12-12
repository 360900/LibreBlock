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
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.input.key.KeyDisplayNames
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.packets.c2s.play.entity.player.ChangeGameModeC2SP

/** Game mode switcher of ui/controls statement 66, opened by F3+F4. */
class GameModeSwitcherScreen(guiRenderer: GUIRenderer) : Screen(guiRenderer) {
    override val menuBlur get() = false
    private val session = guiRenderer.context.requireSession()
    var selected: Gamemodes = defaultSelection(session.player.gamemode, session.player.previousGamemode)
        private set
    private var anchor: Vec2f? = null
    private var pointer: Vec2f? = null
    private val icons = ICONS.map { id -> session.registries.item[minecraft(id)]?.let { ScreenCanvas.item(guiRenderer, ItemStack(it)) } }

    override fun onOpen() {
        super.onOpen()
        selected = defaultSelection(session.player.gamemode, session.player.previousGamemode)
        anchor = null
        cacheUpToDate = false
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        pointer = position
        val anchor = anchor ?: position.also { anchor = it }
        if (position == anchor) return true
        val slot = slotAt(position.x.toInt(), position.y.toInt(), size.x.toInt(), size.y.toInt()) ?: return true
        if (ORDER[slot] != selected) {
            selected = ORDER[slot]
            cacheUpToDate = false
        }
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (key == KeyCodes.KEY_F4 && type == KeyChangeTypes.PRESS) {
            selected = nextMode(selected)
            anchor = pointer
            cacheUpToDate = false
            return true
        }
        if (key == KeyCodes.KEY_F3 && type == KeyChangeTypes.RELEASE) {
            switch()
            return true
        }
        return true
    }

    private fun switch() {
        if (selected != session.player.gamemode && session.player.permissionLevel >= GAME_MASTER) session.connection.send(ChangeGameModeC2SP(selected))
        guiRenderer.gui.pop()
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val canvas = ScreenCanvas(guiRenderer, offset, consumer, options)
        val width = size.x.toInt()
        val height = size.y.toInt()
        canvas.texture(BACKGROUND, width / 2 - 62, height / 2 - 58, 125, 75)
        for ((index, mode) in ORDER.withIndex()) {
            val x = slotX(width, index)
            val y = slotY(height)
            canvas.sprite(SLOT, x, y, SLOT_SIZE, SLOT_SIZE)
            canvas.item(icons[index], x + 5, y + 5)
            if (mode == selected) canvas.sprite(SELECTION, x, y, SLOT_SIZE, SLOT_SIZE)
        }
        val name = ScreenText.tr(context, "gameMode.${selected.name.lowercase()}")
        canvas.text(name, ScreenSpec.centeredLeft(width / 2, canvas.width(name)), height / 2 - 51)
        val hint = ScreenText.tr(context, "debug.gamemodes.select_next", TextComponent(KeyDisplayNames.of(context, KeyCodes.KEY_F4)).color(ChatColors.AQUA))
        canvas.text(hint, ScreenSpec.centeredLeft(width / 2, canvas.width(hint)), height / 2 + 5)
    }

    companion object : GUIBuilder<LayoutedGUIElement<GameModeSwitcherScreen>> {
        val ORDER = listOf(Gamemodes.CREATIVE, Gamemodes.SURVIVAL, Gamemodes.ADVENTURE, Gamemodes.SPECTATOR)
        private val ICONS = listOf("grass_block", "iron_sword", "buried_treasure_map", "ender_eye")
        const val BACKGROUND = "textures/gui/container/gamemode_switcher"
        const val SLOT = "gamemode_switcher/slot"
        const val SELECTION = "gamemode_switcher/selection"
        const val SLOT_SIZE = 26
        const val GAME_MASTER = 2

        fun defaultSelection(current: Gamemodes, previous: Gamemodes?): Gamemodes {
            if (previous != null) return previous
            return if (current == Gamemodes.CREATIVE) Gamemodes.SURVIVAL else Gamemodes.CREATIVE
        }

        fun nextMode(mode: Gamemodes): Gamemodes {
            val index = ORDER.indexOf(mode)
            return ORDER[(index + 1) % ORDER.size]
        }

        fun slotX(width: Int, index: Int) = width / 2 - 59 + 31 * index

        fun slotY(height: Int) = height / 2 - 31

        /** The slot under the pointer at (x, y) on a GUI of [width] by [height]. */
        fun slotAt(x: Int, y: Int, width: Int, height: Int): Int? {
            if (y < slotY(height) || y >= slotY(height) + SLOT_SIZE) return null
            return ORDER.indices.firstOrNull { x >= slotX(width, it) && x < slotX(width, it) + SLOT_SIZE }
        }

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<GameModeSwitcherScreen> {
            return LayoutedGUIElement(GameModeSwitcherScreen(guiRenderer))
        }
    }
}
