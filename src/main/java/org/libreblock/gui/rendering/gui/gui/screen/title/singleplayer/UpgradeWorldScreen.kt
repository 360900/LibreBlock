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
import org.libreblock.gui.rendering.gui.gui.screen.spec.WorldListSpec.Upgrade
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.singleplayer.process.WorldUpgrade

/**
 * The upgrade progress screen (spec ui/world-list statement 58) over the server's file upgrade at start. The server reports one overall
 * fraction (spec protocol/server-management 68), so both bars and the percentage show it and the counts, stage and type texts are left out.
 * The server can not stop an upgrade: Cancel asks it to with [onCancel] and takes effect once the upgrade ended.
 */
class UpgradeWorldScreen(guiRenderer: GUIRenderer, private val upgrade: () -> WorldUpgrade?, private val failed: () -> Boolean, private val onCancel: () -> Unit, private val outcome: (Outcome) -> Unit) : WorldScreen(guiRenderer), EscapeHandler {
    val title = tr("upgradeWorld.title")
    override val narrationTitle get() = title.plain
    override val animated get() = true
    var cancelled = false
        private set
    val cancel = button(tr("gui.cancel"), Upgrade.BAR_WIDTH) { cancel() }
    private var ended = false

    enum class Outcome { FINISHED, CANCELLED, ABORTED }

    private fun cancel() {
        cancelled = true
        cancel.disabled = true
        if (!ended) onCancel()
    }

    override fun layout(width: Int, height: Int) = Upgrade.layout(width, height).cancel.let { move(cancel, it.x, it.y) }

    override fun drawForeground(canvas: HudCanvas) {
        val layout = Upgrade.layout(width, height)
        centred(canvas, title, layout.title)
        val progress = upgrade()?.progress ?: return centred(canvas, tr("upgradeWorld.info.scanning"), layout.bar.y, Upgrade.TEXT)
        bar(canvas, layout.bar.x, layout.bar.y, progress)
        bar(canvas, layout.bar.x, layout.typeBar, progress)
        centred(canvas, tr("upgradeWorld.progress.percentage", Upgrade.percentage(progress)), layout.percentage, Upgrade.TEXT)
    }

    private fun bar(canvas: HudCanvas, x: Int, y: Int, progress: Float) {
        canvas.fill(x, y, x + Upgrade.BAR_WIDTH, y + Upgrade.BAR_HEIGHT, BLACK)
        canvas.fill(x, y, x + Upgrade.filled(progress), y + Upgrade.BAR_HEIGHT, Upgrade.BAR)
    }

    override fun tick() {
        super.tick()
        if (ended) return
        val upgrade = upgrade() ?: return
        val outcome = when {
            upgrade.failed || (!upgrade.finished && failed()) -> Outcome.ABORTED
            upgrade.finished && cancelled -> Outcome.CANCELLED
            upgrade.finished -> Outcome.FINISHED
            else -> return
        }
        ended = true
        outcome(outcome)
    }

    override fun onEscape() = Unit
    override val closesOnEscape get() = false

    private companion object {
        const val BLACK = 0xFF000000.toInt()
    }
}
