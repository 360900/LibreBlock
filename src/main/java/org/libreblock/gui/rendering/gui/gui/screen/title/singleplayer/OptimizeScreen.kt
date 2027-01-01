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
import org.libreblock.singleplayer.CrashKind
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerState
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.process.WorldOptimize

/**
 * The optimize screen. The server optimizes the world at start with `--forceUpgrade` and stops; its log gives
 * one count of finished chunks for all dimensions, so there is one bar and no converted and skipped counts. Without such lines only the status text shows.
 */
class OptimizeScreen(
    guiRenderer: GUIRenderer, private val list: SelectWorldScreen, private val world: SingleplayerWorld, levelName: String, eraseCache: Boolean,
    private val manager: SingleplayerManager = list.managers(list.store),
    repairTerrain: Boolean = false,
) : WorldScreen(guiRenderer), EscapeHandler {
    private val title = tr("optimizeWorld.title", levelName)
    override val narrationTitle get() = title.plain
    val cancel = button(tr("gui.cancel"), 200) { cancel() }
    override val animated get() = true

    @Volatile
    private var stage = COUNTING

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
            manager.start(world, account?.username ?: PLAYER, SingleplayerManager.Optimize(eraseCache), repairTerrain = repairTerrain, requireTerrainConsent = true)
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
        val state = manager.optimized
        val status = when {
            manager.progress.state == SingleplayerState.BACKING_UP -> "selectWorld.waitingForBackup.title"
            state != null && stage == COUNTING -> UPGRADING
            else -> stage
        }
        centred(canvas, tr(status), layout.status, WorldListSpec.Optimize.STATUS)
        state?.takeIf { it.total > 0 }?.let { progress(canvas, layout, it) }
    }

    private fun progress(canvas: HudCanvas, layout: WorldListSpec.Optimize.Layout, state: WorldOptimize) {
        val black = layout.black
        canvas.fill(black.x, black.y, black.x + black.width, black.y + black.height, BLACK)
        canvas.text(tr("optimizeWorld.info.total", state.total), layout.x0, WorldListSpec.Optimize.INFO[2], WorldListSpec.Optimize.STATUS)
        canvas.fill(layout.x0, layout.y0, layout.x0 + WorldListSpec.Optimize.filled(state.progress), layout.y0 + 10, WorldListSpec.Optimize.COLORS["minecraft:overworld"]!!)
        centred(canvas, tr("optimizeWorld.progress.counter", state.done, state.total), layout.counter, WorldListSpec.Optimize.STATUS)
        centred(canvas, tr("optimizeWorld.progress.percentage", WorldListSpec.Upgrade.percentage(state.progress)), layout.percentage, WorldListSpec.Optimize.STATUS)
    }

    /** Finishing returns to the list; a server that could not start opens the title screen, and the manager keeps the world locked for the session. */
    override fun tick() {
        super.tick()
        if (left) return
        if (finished || stopped) return leave()
        if (failed && !cancelled) {
            left = true
            context.queue += {
                list.flows.toTitle()
                if (manager.error?.kind == CrashKind.DISK_SPACE) guiRenderer.worldDiskSpaceToast()
            }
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
        val stop = manager.requestCancel(worker)
        list.flows.stop(world) {
            try {
                stop()
            } finally {
                stopped = true
            }
        }
    }

    override fun onEscape() = Unit
    override val closesOnEscape get() = false

    private companion object {
        const val PLAYER = "Player"
        const val COUNTING = "optimizeWorld.stage.counting"
        const val UPGRADING = "optimizeWorld.stage.upgrading"
        const val BLACK = 0xFF000000.toInt()
    }
}
