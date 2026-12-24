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
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarratableScreen
import org.libreblock.gui.narrator.NarrationElements
import org.libreblock.gui.narrator.NarrationOutput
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
import org.libreblock.gui.rendering.title.ReloadOverlay
import org.libreblock.protocol.packets.c2s.play.entity.player.ChangeGameModeC2SP

/** Game mode switcher of ui/controls statement 66, opened by F3+F4; drawn per spec ui/gaps part B. */
class GameModeSwitcherScreen(guiRenderer: GUIRenderer) : Screen(guiRenderer), NarratableScreen {
    override val menuBlur get() = false
    private val session = guiRenderer.context.requireSession()
    private val state = State(defaultSelection(session.player.localGamemode, session.player.previousGamemode))
    private var drawn = Frame(state.highlighted, emptyList())
    private val icons = ICONS.map { id -> session.registries.item[minecraft(id)]?.let { ScreenCanvas.item(guiRenderer, ItemStack(it)) } }
    val selected: Gamemodes get() = state.highlighted
    private val switchKey get() = context.input.bindings.key(SWITCH) ?: KeyCodes.UNKNOWN
    private val switchName = KeyDisplayNames.of(context, switchKey)

    override val narrationTitle get() = ScreenText.tr(context, "gameMode.${state.highlighted.name.lowercase()}").plain
    override val narrateNavigation get() = false

    override fun narratables() = emptyList<NarratableEntry>()

    /** The hovered mode's name and the switch key usage; no widget, position or screen usage (ui/narration 53). */
    override fun narrateTitle(output: NarrationOutput) {
        output.add(NarrationElements.TITLE, narrationTitle)
        output.add(NarrationElements.USAGE, output.tr("debug.gamemodes.select_next", switchName))
    }

    /** What one frame draws: the mode name and the slots showing the selection sprite. */
    data class Frame(val name: Gamemodes, val selection: List<Int>)

    /** The highlighted mode, the slots' shown-selected flags and the recorded pointer (spec ui/gaps B2, B4, B8). */
    class State(private val default: Gamemodes) {
        var highlighted = default
            private set
        private val shown = BooleanArray(ORDER.size)
        private var recorded: Pair<Int, Int>? = null

        /** One GUI frame with the pointer at GUI pixel (x, y) on a [width] by [height] GUI. */
        fun frame(x: Int, y: Int, width: Int, height: Int) = frame(Pair(x, y), width, height)

        /** One GUI frame in which the pointer does not count as moved and nothing is recorded. */
        fun still() = frame(null, 0, 0)

        private fun frame(pointer: Pair<Int, Int>?, width: Int, height: Int): Frame {
            val name = highlighted
            val hovered = pointer?.takeIf { (recorded ?: it.also { recorded = it }) != it }?.let { slotAt(it.first, it.second, width, height) }
            val selection = ArrayList<Int>()
            for (slot in ORDER.indices) {
                if (shown[slot]) selection += slot
                shown[slot] = ORDER[slot] == highlighted
                if (hovered == slot) highlighted = ORDER[slot]
            }
            return Frame(name, selection)
        }

        /** The switch key: the next mode, and the pointer is recorded again. */
        fun next() {
            highlighted = nextMode(highlighted)
            recorded = null
        }

        /** A GUI resize re-creates the slots and restores the opening default; the recorded pointer stays. */
        fun relayout() {
            shown.fill(false)
            highlighted = default
        }
    }

    /**
     * Advances the frame state only on frames that draw the switcher: none while the reload overlay covers it, no hover while it fades out.
     * The pointer comes from the window and is scaled with the current GUI scale, so a resize or a move under the overlay counts once the switcher shows again.
     */
    override fun drawAsync() {
        val frame = when (guiRenderer.overlayPhase) {
            ReloadOverlay.Phases.COVERED -> return
            ReloadOverlay.Phases.FADE_OUT -> state.still()
            else -> {
                val pointer = with(guiRenderer) { context.input.mousePosition.scale() }
                state.frame(pointer.x.toInt(), pointer.y.toInt(), size.x.toInt(), size.y.toInt())
            }
        }
        if (frame == drawn) return
        drawn = frame
        cacheUpToDate = false
    }

    override fun onGuiResize() = state.relayout()

    override fun onMouseMove(position: Vec2f, absolute: Vec2f) = true

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (key == switchKey && type != KeyChangeTypes.RELEASE) {
            state.next()
            return true
        }
        if (context.input.isDebugModifierKey(key) && type == KeyChangeTypes.RELEASE) {
            switch()
            return true
        }
        return false
    }

    private fun switch() {
        if (selected != session.player.localGamemode && session.player.permissionLevel >= GAME_MASTER) session.connection.send(ChangeGameModeC2SP(selected))
        guiRenderer.gui.pop()
    }

    /** Only the panel replaces the background; then the texts and, per slot, slot sprite, selection sprite and icon (spec ui/gaps B1 to B3). */
    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val canvas = ScreenCanvas(guiRenderer, offset, consumer, options)
        val width = size.x.toInt()
        val height = size.y.toInt()
        val frame = drawn
        canvas.texture(BACKGROUND, panelX(width), panelY(height), PANEL_WIDTH, PANEL_HEIGHT)
        val name = ScreenText.tr(context, "gameMode.${frame.name.name.lowercase()}")
        canvas.text(name, ScreenSpec.centeredLeft(width / 2, canvas.width(name)), height / 2 - 51)
        val hint = ScreenText.tr(context, "debug.gamemodes.select_next", TextComponent(switchName).color(ChatColors.AQUA))
        canvas.text(hint, ScreenSpec.centeredLeft(width / 2, canvas.width(hint)), height / 2 + 5)
        for (index in ORDER.indices) {
            val x = slotX(width, index)
            val y = slotY(height)
            canvas.sprite(SLOT, x, y, SLOT_SIZE, SLOT_SIZE)
            if (index in frame.selection) canvas.sprite(SELECTION, x, y, SLOT_SIZE, SLOT_SIZE)
            canvas.item(icons[index], x + ICON_INSET, y + ICON_INSET)
        }
    }

    companion object : GUIBuilder<LayoutedGUIElement<GameModeSwitcherScreen>> {
        val ORDER = listOf(Gamemodes.CREATIVE, Gamemodes.SURVIVAL, Gamemodes.ADVENTURE, Gamemodes.SPECTATOR)
        private val ICONS = listOf("grass_block", "iron_sword", "buried_treasure_map", "ender_eye")
        const val BACKGROUND = "textures/gui/container/gamemode_switcher"
        const val SLOT = "gamemode_switcher/slot"
        const val SELECTION = "gamemode_switcher/selection"
        const val SLOT_SIZE = 26
        const val ICON_INSET = 5
        const val PANEL_WIDTH = 125
        const val PANEL_HEIGHT = 75
        const val GAME_MASTER = 2
        val SWITCH = libreblock("debug_gamemode_switcher")

        fun defaultSelection(current: Gamemodes, previous: Gamemodes?): Gamemodes {
            if (previous != null) return previous
            return if (current == Gamemodes.CREATIVE) Gamemodes.SURVIVAL else Gamemodes.CREATIVE
        }

        fun nextMode(mode: Gamemodes): Gamemodes {
            val index = ORDER.indexOf(mode)
            return ORDER[(index + 1) % ORDER.size]
        }

        fun panelX(width: Int) = width / 2 - 62

        fun panelY(height: Int) = height / 2 - 58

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
