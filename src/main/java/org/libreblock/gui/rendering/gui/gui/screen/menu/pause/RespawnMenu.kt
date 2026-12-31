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

package org.libreblock.gui.rendering.gui.gui.screen.menu.pause

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.click.OpenURLClickEvent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.ElementStates
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import org.libreblock.gui.rendering.gui.gui.screen.spec.ConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Death
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.modding.event.events.PlayerDeathEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.util.delegate.RenderingDelegate.observeRendering

/** The death screen (spec ui/screens statements 24 to 26). */
class RespawnMenu(guiRenderer: GUIRenderer) : SpecScreen(guiRenderer, Backgrounds.DEATH) {
    override val menuBlur get() = false
    private val hardcore = context.session?.world?.hardcore == true
    override val narrationTitle get() = tr(if (hardcore) "deathScreen.title.hardcore" else "deathScreen.title").plain
    private val causeText = add(CauseText(guiRenderer))
    var cause: ChatComponent? = null
        set(value) {
            field = value
            causeText.text = value ?: ChatComponent.EMPTY
            move(causeText, ScreenSpec.centeredLeft(width / 2, causeText.textWidth), Death.CAUSE_Y)
        }
    val respawnButton = button(tr(if (hardcore) "deathScreen.spectate" else "deathScreen.respawn"), 200) { respawn() }
    val titleButton = button(tr("deathScreen.titleScreen"), 200) { toTitle() }
    private var ticks = 0

    init {
        canPop = false
    }

    override fun layout(width: Int, height: Int) {
        Death.respawn(width, height).let { move(respawnButton, it.x, it.y) }
        Death.titleScreen(width, height).let { move(titleButton, it.x, it.y) }
        move(causeText, ScreenSpec.centeredLeft(width / 2, causeText.textWidth), Death.CAUSE_Y)
    }

    fun respawn() {
        context.session?.util?.respawn()
        respawnButton.disabled = true
    }

    private fun toTitle() {
        if (hardcore) return PauseMenu.leaveWorld(guiRenderer, title = true)
        lateinit var confirm: ConfirmScreen
        confirm = ConfirmScreen(guiRenderer, tr("deathScreen.quit.confirm"), ChatComponent.EMPTY, tr("deathScreen.titleScreen"), tr("deathScreen.respawn"), Backgrounds.DEATH, Death.BUTTON_DELAY, onEscape = { confirm.close() }) { quit ->
            if (quit) return@ConfirmScreen PauseMenu.leaveWorld(guiRenderer, title = true)
            context.session?.util?.respawn()
            close(guiRenderer)
        }
        guiRenderer.gui.push(confirm)
    }

    override fun drawForeground(canvas: HudCanvas) {
        val title = tr(if (hardcore) "deathScreen.title.hardcore" else "deathScreen.title")
        canvas.text(title, (2 * (Death.titleCenter(width) / 2 - canvas.width(title) / 2)).toFloat(), Death.TITLE_Y.toFloat(), scale = 2.0f)
        val score = scoreText()
        canvas.text(score, ScreenSpec.centeredLeft(width / 2, canvas.width(score)), Death.SCORE_Y)
    }

    fun scoreText(): ChatComponent = tr("deathScreen.score.value", TextComponent(context.session?.player?.score ?: 0).color(ChatColors.YELLOW))

    override fun onOpen() {
        // before the initial focus, which waiting buttons do not take
        respawnButton.disabled = true
        titleButton.disabled = true
        super.onOpen()
        canPop = false
        ticks = 0
    }

    override fun tick() {
        super.tick()
        if (++ticks == Death.BUTTON_DELAY) {
            respawnButton.disabled = false
            titleButton.disabled = false
        }
    }

    /** The cause of death: hover text shows, and only an open-URL click event runs. */
    private class CauseText(guiRenderer: GUIRenderer) : TextElement(guiRenderer, ChatComponent.EMPTY, background = null, properties = TextRenderProperties(charSpacing = CharSpacing.VERTICAL)) {
        override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
            if (getTextComponentAt(position) { it.clickEvent != null }?.first?.clickEvent !is OpenURLClickEvent) return true
            return super.onMouseAction(position, button, action, count)
        }
    }

    companion object : GUIBuilder<LayoutedGUIElement<RespawnMenu>> {

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<RespawnMenu> {
            return LayoutedGUIElement(RespawnMenu(guiRenderer))
        }

        private fun close(guiRenderer: GUIRenderer) {
            val element = guiRenderer.gui.getOrNull(this) ?: return
            if (element.state == ElementStates.CLOSED) return
            while (guiRenderer.gui.elementOrder.firstOrNull().let { it != null && it !== element }) {
                val top = guiRenderer.gui.elementOrder.first()
                if (top is LayoutedGUIElement<*>) top.element.canPop = true
                guiRenderer.gui.pop(top)
            }
            element.layout.canPop = true
            guiRenderer.gui.pop(element)
        }

        private fun open(guiRenderer: GUIRenderer, cause: ChatComponent?) {
            val element = guiRenderer.gui[this]
            if (cause != null) element.layout.cause = cause
            if (element.state != ElementStates.OPENED && guiRenderer.gui.elementOrder.none { it === element }) {
                if (cause == null) element.layout.cause = null
                ContainerGUIManager.keepMenus(guiRenderer)
                guiRenderer.gui.open(this, cause == null)
            }
        }

        /** No screen while the local player is dead: the death screen, with the cause only if the player died before the GUI listened, or a respawn when it is not shown. */
        fun openDead(guiRenderer: GUIRenderer, session: PlaySession) {
            if (!session.player.showDeathScreen) return session.util.respawn()
            val cause = session.player.unshownDeath
            session.player.unshownDeath = null
            open(guiRenderer, cause)
        }

        fun register(guiRenderer: GUIRenderer) {
            val session = guiRenderer.context.requireSession()
            session.events.listen<PlayerDeathEvent> {
                if (guiRenderer.joining) return@listen // shown once the connecting screen closed
                session.player.unshownDeath = null
                guiRenderer.context.queue += { if (guiRenderer.context.session === session) open(guiRenderer, it.message) }
            }
            fun observeHealth() {
                session.player::healthCondition.observeRendering(this, context = guiRenderer.context) {
                    if (guiRenderer.context.session !== session) return@observeRendering
                    if (it.hp > 0.0f) close(guiRenderer)
                }
            }
            observeHealth(); session.onPlayerChanged { observeHealth() }
            session::state.observeRendering(this, context = guiRenderer.context) {
                if (guiRenderer.context.session !== session || it != PlaySessionStates.SPAWNING) return@observeRendering
                close(guiRenderer)
            }
        }
    }
}
