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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.NarratorChannels
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.ReconfigureScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Terrain
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GuiBlend
import org.libreblock.gui.rendering.title.TitleBackgroundRenderer
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.load.WorldLoadReasons
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.util.delegate.RenderingDelegate.observeRendering

/** "Loading terrain..." shown while the client loads after login or respawn, with its background by transition reason (spec ui/screens statements 30 to 32, ui/title-loading statements 20 to 24). */
class TerrainScreen(guiRenderer: GUIRenderer, val session: PlaySession) : SpecScreen(guiRenderer, Backgrounds.MENU), TitleBackgroundRenderer.BackgroundScreen {
    var reason = session.load.reason
        private set

    init {
        canPop = false
    }

    private var narrated = 0L
    private var closing = false

    override val narrateNavigation get() = false

    /** Server progress is unknown on this screen, so its title stays empty (ui/narration 52). */
    override fun narrateTitle(output: NarrationOutput) = WidgetNarration.loadingTitle(output, null)

    override val menuBlur get() = reason == WorldLoadReasons.OTHER
    override val panorama get() = reason == WorldLoadReasons.OTHER
    override val endPortal get() = reason == WorldLoadReasons.END_PORTAL

    /** Takes the reason of a new load without reopening (statement 20). */
    fun update() {
        reason = session.load.reason
        cacheUpToDate = false
    }

    /** Closed before it was drawn: the next frame shows the world. */
    override fun onClose() {
        super.onClose()
        guiRenderer.context.withoutWorld = false
    }

    override fun layout(width: Int, height: Int) = Unit

    override fun drawBackground(canvas: HudCanvas) {
        when (reason) {
            WorldLoadReasons.OTHER -> {
                val blurred = menuBlur && (context.environmentOrNull?.profiles?.gui?.menuBackgroundBlur ?: 0) >= 1
                if (!blurred) ScreenBackground.panorama(canvas)
                ScreenBackground.menu(canvas)
            }
            WorldLoadReasons.NETHER_PORTAL -> {
                canvas.fill(0, 0, canvas.width, canvas.height, 0xFF000000.toInt())
                val texture = session.registries.block[NETHER_PORTAL]?.states?.default?.model?.getParticleTexture(null, BlockPosition(0, 0, 0)) ?: return
                canvas.consumer.addQuad(canvas.offset, canvas.offset + Vec2f(canvas.width, canvas.height), GuiBlend.OPAQUE.texture(texture), Vec2f.EMPTY, Vec2f(1.0f, 1.0f), HudCanvas.argb(HudCanvas.WHITE), canvas.options)
            }
            WorldLoadReasons.END_PORTAL -> Unit
        }
    }

    override fun drawForeground(canvas: HudCanvas) {
        val text = tr("multiplayer.downloadingTerrain")
        canvas.text(text, ScreenSpec.centeredLeft(width / 2, canvas.width(text)), Terrain.textTop(height, null))
    }

    /** Closes once the client load sent player_loaded and the session plays (statement 24). */
    override fun tick() {
        super.tick()
        if (session.state != PlaySessionStates.SPAWNING || context.session !== session) {
            if (!closing && context.session === session && session.state == PlaySessionStates.PLAYING) context.narrator.say(NarratorChannels.SYSTEM_NOW, tr("narrator.ready_to_play").plain)
            closing = true
            return close()
        }
        val now = System.currentTimeMillis()
        if (now - narrated <= WidgetNarration.LOADING_NARRATION_MS) return
        narrated = now
        guiRenderer.gui.narration.changed(this)
    }

    companion object {
        private val NETHER_PORTAL = minecraft("nether_portal")

        private fun create(guiRenderer: GUIRenderer, session: PlaySession) = TerrainScreen(guiRenderer, session).also { guiRenderer.context.withoutWorld = true }

        /** Opens the screen in place of the open ones, an open one is updated in place. While [session] still joins, its connecting screen stays instead. */
        private fun open(guiRenderer: GUIRenderer, session: PlaySession) {
            if (guiRenderer.joining || reconfiguring(session)) return
            val top = (guiRenderer.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout
            if (top is TerrainScreen) return top.update()
            if (guiRenderer.gui.screens.any { it is ReconfigureScreen }) return guiRenderer.gui.replace(create(guiRenderer, session))
            guiRenderer.gui.clear(preserveChat = true)
            guiRenderer.gui.push(create(guiRenderer, session))
        }

        /** Covers the world of a [session] attached before it plays, below what the server opened meanwhile; not while the connecting screen covers it or the server reconfigures the session. */
        fun cover(guiRenderer: GUIRenderer, session: PlaySession) {
            val screens = guiRenderer.gui.screens
            if (session.state != PlaySessionStates.SPAWNING || guiRenderer.joining || reconfiguring(session) || screens.any { it is TerrainScreen }) return
            guiRenderer.gui.insert(screens.size, create(guiRenderer, session))
        }

        private fun reconfiguring(session: PlaySession) = (session.connection as? NetworkConnection)?.state == ProtocolStates.CONFIGURATION

        /** The world plays: a screen on top closes itself, one below another screen just goes. */
        private fun finish(guiRenderer: GUIRenderer) {
            val screen = guiRenderer.gui.screens.firstNotNullOfOrNull { it as? TerrainScreen } ?: return
            if ((guiRenderer.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout === screen) screen.tick() else guiRenderer.gui.remove(screen)
        }

        fun register(guiRenderer: GUIRenderer) {
            val session = guiRenderer.context.requireSession()
            var attaching = true
            session::state.observeRendering(this, instant = true, context = guiRenderer.context) {
                if (guiRenderer.context.session !== session) return@observeRendering
                when (it) {
                    PlaySessionStates.PLAYING -> finish(guiRenderer)
                    // what the server opened during the attach stays, only the menus of the title go
                    PlaySessionStates.SPAWNING -> if (attaching && guiRenderer.gui.screens.none { screen -> screen is TitleScreen }) cover(guiRenderer, session) else open(guiRenderer, session)
                    else -> Unit
                }
            }
            attaching = false
        }
    }
}
