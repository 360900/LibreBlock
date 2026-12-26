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

package org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer

import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.singleplayer.SingleplayerManager
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * "Saving world" while the server of [manager] saves and ends. Nothing ends it on its own; after [patience] the screen tells how long
 * it takes and when the server last wrote to its log, and lets the player end it.
 */
class SavingWorldScreen(
    guiRenderer: GUIRenderer,
    private val manager: SingleplayerManager,
    private val patience: Duration = PATIENCE,
    time: TimeSource = TimeSource.Monotonic,
) : WorldMessageScreen(guiRenderer, ScreenText.tr(guiRenderer.context, PauseMenu.SAVING)) {
    private val start = time.markNow()
    private var log = manager.serverLog
    private var logged = Duration.ZERO
    private var second = -1L

    /** What is shown below the box, empty until [patience] is over. */
    internal var status: List<ChatComponent> = emptyList()
        private set
    internal var end: ButtonElement? = null
        private set

    override fun tick() {
        super.tick()
        val elapsed = start.elapsedNow()
        if (elapsed.inWholeSeconds == second) return
        second = elapsed.inWholeSeconds
        val lines = manager.serverLog
        if (lines != log) {
            log = lines
            logged = elapsed
        }
        if (elapsed < patience) return
        if (end == null && manager.canEndSaving) end = button(own("singleplayer.saving.end")) { end() }
        status = listOf(
            own("singleplayer.saving.time", second),
            own("singleplayer.saving.log", (elapsed - logged).inWholeSeconds),
            own(if (end?.disabled == true) "singleplayer.saving.ending" else "singleplayer.saving.warning"),
        )
        layout(width, height)
        cacheUpToDate = false
    }

    private fun end() {
        end?.disabled = true
        second = -1L
        Thread({ manager.endSaving() }, "singleplayer-end-saving").apply {
            isDaemon = true
            start()
        }
    }

    private fun lines() = status.flatMap { lines(it, width - MARGIN * 2) }

    override fun layout(width: Int, height: Int) {
        super.layout(width, height)
        end?.let { move(it, width / 2 - ScreenSpec.BUTTON_WIDTH / 2, minOf(height / 2 + TEXT_Y + lines().size * ScreenSpec.FONT_HEIGHT + GAP, height - ScreenSpec.BUTTON_HEIGHT - GAP)) }
    }

    override fun drawForeground(canvas: HudCanvas) {
        super.drawForeground(canvas)
        centredLines(canvas, lines(), height / 2 + TEXT_Y)
    }

    private fun own(key: String, vararg data: Any?): ChatComponent = TextComponent(IntegratedLanguage.LANGUAGE.forceTranslate(libreblock(key), *data).message)

    companion object {
        /** Longer than a usual save, so that the button is no invitation. */
        val PATIENCE = 30.seconds
        private const val MARGIN = 10

        /** Below the message box, from the middle of the screen */
        private const val TEXT_Y = 37
        private const val GAP = 6
    }
}
