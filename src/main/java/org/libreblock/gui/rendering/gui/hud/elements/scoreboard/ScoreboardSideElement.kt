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

package org.libreblock.gui.rendering.gui.hud.elements.scoreboard

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.scoreboard.ScoreboardObjective
import org.libreblock.data.scoreboard.ScoreboardPositions
import org.libreblock.data.scoreboard.ScoreboardScore
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.DrawnState
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable

/** The scoreboard sidebar (spec ui/hud statements 48 to 51). */
class ScoreboardSideElement(guiRenderer: GUIRenderer) : Element(guiRenderer), LayoutedElement, AsyncDrawable {
    private val session = context.requireSession()

    override val layoutOffset: Vec2f get() = Vec2f.EMPTY

    private val drawn = DrawnState()

    override fun drawAsync() {
        val drawn = drawn.begin()
        val objective = objective()
        drawn.add(objective)
        if (objective != null) {
            drawn.text(objective.displayName)
            drawn.format(objective.format)
            drawn.add(HudCanvas.backdrop(guiRenderer, 0.4f))
            drawn.add(HudCanvas.backdrop(guiRenderer, 0.3f))
            objective.scores.lock.acquire()
            for ((owner, score) in objective.scores.unsafe) {
                drawn.add(owner)
                drawn.add(score.value)
                drawn.text(score.display)
                drawn.format(score.format)
                drawn.team(session.scoreboard.getTeam(owner))
            }
            objective.scores.lock.release()
        }
        if (drawn.changed()) cacheUpToDate = false
    }

    override fun forceSilentApply() {
        _size = guiRenderer.scaledSize
        cacheUpToDate = false
    }

    private fun objective(): ScoreboardObjective? {
        val scoreboard = session.scoreboard
        val color = session.player.team?.formatting?.color
        val index = color?.let { (0 until 16).firstOrNull { index -> ChatColors.VALUES[index].rgb() == it } }
        if (index != null) scoreboard.positions[ScoreboardPositions.entries[ScoreboardPositions.TEAM_BLACK.ordinal + index]]?.let { return it }
        return scoreboard.positions[ScoreboardPositions.SIDEBAR]
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val objective = objective() ?: return
        val canvas = HudCanvas(guiRenderer, offset, consumer, options)
        objective.scores.lock.acquire()
        val scores = objective.scores.unsafe.entries.map { it.key to it.value }
        objective.scores.lock.release()
        val entries = HudSpec.sidebarEntries(scores, ScoreboardScore::value).map { (owner, score) ->
            Pair(HudSpec.ownerText(owner, score.display, session.scoreboard.getTeam(owner)?.formatting), HudSpec.scoreText(score.value, score.format, objective.format, HudSpec.SIDEBAR_FORMAT))
        }
        val title = objective.displayName ?: ChatComponent.of(objective.name)
        val titleWidth = canvas.width(title)
        val spacer = canvas.width(ChatComponent.of(": "))
        var width = titleWidth
        for ((owner, score) in entries) {
            val scoreWidth = canvas.width(score)
            width = maxOf(width, canvas.width(owner) + if (scoreWidth > 0) spacer + scoreWidth else 0)
        }
        val count = entries.size
        val bottom = HudSpec.sidebarBottom(canvas.height, count)
        val left = HudSpec.sidebarLeft(canvas.width, width.toFloat())
        val right = canvas.width - 1
        val top = bottom - count * 9
        canvas.fill(left - 2, top - 10, right, top - 1, HudCanvas.backdrop(guiRenderer, 0.4f))
        canvas.fill(left - 2, top - 1, right, bottom, HudCanvas.backdrop(guiRenderer, 0.3f))
        canvas.text(title, left + width / 2 - titleWidth / 2, top - 9, HudCanvas.WHITE, false, wrap = false)
        for ((index, entry) in entries.withIndex()) {
            val y = bottom - (count - index) * 9
            canvas.text(entry.first, left, y, HudCanvas.WHITE, false, wrap = false)
            canvas.text(entry.second, right - canvas.width(entry.second), y, HudCanvas.WHITE, false, wrap = false)
        }
    }

    /** Adds how [team] decorates the names of its members. */
    private fun DrawnState.team(team: Team?) {
        val formatting = team?.formatting
        text(formatting?.prefix)
        text(formatting?.suffix)
        add(formatting?.color?.rgb ?: -1)
    }

    companion object : HUDBuilder<LayoutedGUIElement<ScoreboardSideElement>> {
        override val identifier = libreblock("scoreboard")

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<ScoreboardSideElement> {
            return LayoutedGUIElement(ScoreboardSideElement(guiRenderer))
        }
    }
}
