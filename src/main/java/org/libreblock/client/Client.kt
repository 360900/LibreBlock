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

package org.libreblock.client

import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.gui.RenderLoop
import org.libreblock.gui.rendering.ClientAssets
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.protocol.network.session.play.PlaySession

class Client(
    val profiles: SelectedProfiles = SelectedProfiles(),
    val environment: RenderEnvironment = ClientAssets.create(profiles),
) {
    val rendering = Rendering(environment)
    val context get() = rendering.context

    lateinit var loop: RenderLoop
        private set

    var state: ClientStates = ClientStates.BOOTING
        private set

    fun start(audio: Boolean = true) {
        state = ClientStates.BOOTING
        rendering.start(SimpleLatch(1), audio = audio)
        loop = rendering.awaitStarted()
        state = ClientStates.TITLE
        openTitle()
    }

    fun enterPlay(session: PlaySession) {
        check(context.session == null) { "A session is already attached" }
        state = ClientStates.CONNECTING
        try {
            rendering.attachSession(session)
        } catch (error: Throwable) {
            state = ClientStates.DISCONNECTED
            throw error
        }
        rendering.runOnRenderThread { context.renderer[GUIRenderer]?.gui?.clear() }
        state = ClientStates.PLAYING
    }

    fun leavePlay() {
        rendering.detachSession()
        state = ClientStates.TITLE
        openTitle()
    }

    private fun openTitle() {
        rendering.runOnRenderThread { context.renderer[GUIRenderer]?.gui?.open(TitleScreen) }
    }

    fun stop() {
        if (context.session != null) {
            rendering.detachSession()
        }
        state = ClientStates.QUITTING
        rendering.stop()
    }
}
