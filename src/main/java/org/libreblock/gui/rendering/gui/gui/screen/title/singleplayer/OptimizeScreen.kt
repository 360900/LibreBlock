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

import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.screen.spec.WorldListSpec
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerWorld

/**
 * The optimize screen (spec ui/world-list statement 57). The server optimizes the world at start with `--forceUpgrade` and stops; it reports
 * no chunk counts (spec protocol/server-management 61), so the chunk total stays 0 and only the status text shows.
 */
class OptimizeScreen(
    guiRenderer: GUIRenderer, private val list: SelectWorldScreen, private val world: SingleplayerWorld, levelName: String, eraseCache: Boolean,
    private val manager: SingleplayerManager = list.managers(list.store),
) : WorldScreen(guiRenderer), EscapeHandler {
    private val title = tr("optimizeWorld.title", levelName)
    override val narrationTitle get() = title.plain
    val cancel = button(tr("gui.cancel"), 200) { cancel() }
    override val animated get() = true

    @Volatile
    private var stage = "optimizeWorld.stage.counting"

    @Volatile
    private var finished = false

    @Volatile
    private var failed = false

    @Volatile
    private var cancelled = false

    /** The cancelled server ended. */
    @Volatile
    private var stopped = false
    private var left = false

    private val worker = Thread({
        try {
            val account = guiRenderer.environment.account ?: guiRenderer.environment.profiles.account.selected
            stage = "optimizeWorld.stage.upgrading"
            manager.start(world, account?.username ?: PLAYER, SingleplayerManager.Optimize(eraseCache))
            stage = "optimizeWorld.stage.finished"
            manager.stop()
            finished = true
        } catch (_: Throwable) {
            if (cancelled) return@Thread
            stage = "optimizeWorld.stage.failed"
            failed = true
        }
    }, "world-optimize").apply {
        isDaemon = true
        start()
    }

    override fun layout(width: Int, height: Int) = WorldListSpec.Optimize.layout(width, height).cancel.let { move(cancel, it.x, it.y) }

    override fun drawForeground(canvas: HudCanvas) {
        val layout = WorldListSpec.Optimize.layout(width, height)
        centred(canvas, title, WorldListSpec.Optimize.TITLE)
        centred(canvas, tr(stage), layout.status, WorldListSpec.Optimize.STATUS)
    }

    /** Finishing returns to the list; a server that could not start opens the title screen, and the manager keeps the world locked for the session. */
    override fun tick() {
        super.tick()
        if (left) return
        if (finished || stopped) return leave()
        if (failed && !cancelled) {
            left = true
            context.queue += { list.flows.toTitle() }
        }
    }

    private fun leave() {
        if (left) return
        left = true
        list.back(true)
    }

    /** The server can not leave a world half rewritten: the screen stays with its status until the server ended. */
    private fun cancel() {
        if (left || cancelled || finished) return
        cancelled = true
        cancel.disabled = true
        list.flows.stop(world) {
            try {
                manager.cancel(worker)
            } finally {
                stopped = true
            }
        }
    }

    override fun onEscape() = Unit
    override val closesOnEscape get() = false

    private companion object {
        const val PLAYER = "Player"
    }
}
