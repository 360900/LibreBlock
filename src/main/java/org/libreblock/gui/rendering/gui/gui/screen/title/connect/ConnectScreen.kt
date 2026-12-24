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

package org.libreblock.gui.rendering.gui.gui.screen.title.connect

import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.gui.narrator.NarratorChannels
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Connect
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates

/** The connecting screen (spec ui/screens statement 28, ui/multiplayer-realms section 7.1); LibreBlock's own loading states show their own text. */
class ConnectScreen(
    guiRenderer: GUIRenderer,
    session: PlaySession?,
    val transfer: Boolean = false,
    private val onCancel: () -> Unit = { session?.terminate(); Unit },
) : SpecScreen(guiRenderer) {
    var session: PlaySession? = session
        private set
    val status = add(TextElement(guiRenderer, status(), background = null, properties = TextRenderProperties(charSpacing = CharSpacing.VERTICAL)))
    private val cancel = button(tr("gui.cancel"), 200) { onCancel() }
    private var narrated = 0L

    /** The screen looks the same while the world is already drawn behind it. */
    override val panorama get() = true
    override val animated get() = true

    init {
        canPop = false
        session?.let(::observe)
    }

    fun bind(session: PlaySession) {
        if (this.session === session) return
        this.session = session
        observe(session)
        update()
    }

    private fun observe(session: PlaySession) {
        session::state.observe(this) { state ->
            if (state == PlaySessionStates.PLAYING) return@observe
            context.queue += { update() }
        }
        session::connectStatus.observe(this) { context.queue += { update() } }
    }

    private fun update() {
        status.text = status()
        forceSilentApply()
    }

    private fun status(): Any {
        val session = session
        if (session == null) {
            val key = if (transfer) "connect.transferring" else "connect.connecting"
            return ScreenText.trOrNull(context, key) ?: key
        }
        val state = session.state
        val key = session.connectStatus ?: if (transfer && state in CONNECTING) "connect.transferring" else KEYS[state]
        return key?.let { ScreenText.trOrNull(context, it) } ?: state
    }

    override fun layout(width: Int, height: Int) {
        move(status, ScreenSpec.centeredLeft(width / 2, status.textWidth), Connect.status(height))
        Connect.cancel(width, height).let { move(cancel, it.x, it.y) }
    }

    fun cancel() = onCancel()

    /** Speaks `narrator.joining` whenever more than 2000 ms passed since the last time (ui/multiplayer-realms 7.1). */
    override fun tick() {
        session?.deferred?.tick()
        super.tick()
        val now = System.currentTimeMillis()
        if (now - narrated <= WidgetNarration.LOADING_NARRATION_MS) return
        narrated = now
        context.narrator.say(NarratorChannels.SYSTEM_NOW, tr("narrator.joining").plain)
    }

    companion object {
        private val CONNECTING = setOf(PlaySessionStates.WAITING, PlaySessionStates.ESTABLISHING, PlaySessionStates.HANDSHAKING, PlaySessionStates.LOGGING_IN)
        private val KEYS = mapOf(
            PlaySessionStates.WAITING to "connect.connecting",
            PlaySessionStates.ESTABLISHING to "connect.connecting",
            PlaySessionStates.HANDSHAKING to "connect.connecting",
            PlaySessionStates.LOGGING_IN to "connect.connecting",
            PlaySessionStates.JOINING to "connect.joining",
        )

        fun open(guiRenderer: GUIRenderer, session: PlaySession?, transfer: Boolean = false, onCancel: (() -> Unit)? = null, keepParent: Boolean = false): ConnectScreen {
            val screen = ConnectScreen(guiRenderer, session, transfer, onCancel ?: { session?.terminate(); Unit })
            if (keepParent) {
                guiRenderer.gui.ensureTitleScreen()
                guiRenderer.gui.push(screen)
            } else {
                guiRenderer.gui.open(screen)
            }
            return screen
        }
    }
}
