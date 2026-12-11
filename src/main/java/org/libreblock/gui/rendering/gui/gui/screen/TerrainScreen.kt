/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen

import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Terrain
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.util.delegate.RenderingDelegate.observeRendering

/** "Loading terrain..." shown while spawning until the camera's section is ready (spec ui/screens statements 30 to 32). */
class TerrainScreen(guiRenderer: GUIRenderer, val session: PlaySession) : SpecScreen(guiRenderer, Backgrounds.MENU) {
    private val opened = System.currentTimeMillis()

    init {
        canPop = false
    }

    override fun layout(width: Int, height: Int) = Unit

    override fun drawBackground(canvas: HudCanvas) {
        canvas.fill(0, 0, canvas.width, canvas.height, 0xFF000000.toInt())
        ScreenBackground.menu(canvas, inWorld = false)
    }

    override fun drawForeground(canvas: HudCanvas) {
        val text = tr("multiplayer.downloadingTerrain")
        canvas.text(text, ScreenSpec.centeredLeft(width / 2, canvas.width(text)), Terrain.textTop(height, null))
    }

    override fun tick() {
        super.tick()
        if (ready()) close()
    }

    fun ready(): Boolean {
        val player = session.player
        val eye = player.physics.positionInfo.eyePosition
        val dimension = session.world.dimension
        return Terrain.ready(
            session.util.chunksLoadStarted,
            System.currentTimeMillis() - opened,
            eye.y < dimension.minY || eye.y > dimension.maxY,
            player.gamemode == Gamemodes.SPECTATOR,
            player.healthCondition.hp <= 0.0f,
            compiled(SectionPosition.of(eye.chunkPosition, eye.sectionHeight)),
        )
    }

    private fun compiled(position: SectionPosition): Boolean {
        val chunk = session.world.chunks[position.chunkPosition] ?: return false
        val section = chunk[position.y]
        if (section == null || section.blocks.isEmpty) return true
        val renderer = context.renderer[ChunkRenderer] ?: return true
        return renderer.loaded[position] != null
    }

    companion object {

        fun register(guiRenderer: GUIRenderer) {
            val session = guiRenderer.context.requireSession()
            session::state.observeRendering(this, instant = true, context = guiRenderer.context) {
                if (guiRenderer.context.session !== session || it != PlaySessionStates.SPAWNING) return@observeRendering
                val top = guiRenderer.gui.elementOrder.firstOrNull()
                if (top is LayoutedGUIElement<*> && top.layout is TerrainScreen) return@observeRendering
                guiRenderer.gui.clear()
                guiRenderer.gui.push(TerrainScreen(guiRenderer, session))
            }
        }
    }
}
