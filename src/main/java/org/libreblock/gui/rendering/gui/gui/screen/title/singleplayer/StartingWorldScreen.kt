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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.client.quickplay.QuickPlayLog
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.DisconnectedScreen
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.protocol.versions.Versions
import org.libreblock.singleplayer.SingleplayerCrashException
import org.libreblock.singleplayer.SingleplayerEulaException
import org.libreblock.singleplayer.SingleplayerJavaException
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.WorldStore

class StartingWorldScreen(
    guiRenderer: GUIRenderer,
    private val world: SingleplayerWorld,
    private val store: WorldStore,
) : Menu(guiRenderer) {
    private val manager = SingleplayerManager(store)
    private val status = TextElement(guiRenderer, "singleplayer.starting".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
    private val cancelButton = ButtonElement(guiRenderer, "gui.cancel".i18n()) { cancel() }

    @Volatile
    private var cancelled = false
    private var started = false

    init {
        this += TextElement(guiRenderer, "singleplayer.starting.title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 20.0f))
        this += status
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 20.0f))
        this += cancelButton
    }

    override fun onOpen() {
        super.onOpen()
        if (started) return
        started = true
        Thread({ start() }, "singleplayer-start").apply {
            isDaemon = true
            start()
        }
    }

    override fun tick() {
        super.tick()
        val detail = manager.progress.detail ?: return
        if (status.text != detail) status.text = detail
    }

    private fun start() {
        try {
            val account = guiRenderer.environment.account ?: guiRenderer.environment.profiles.account.selected ?: throw IllegalStateException("No account selected")
            val endpoint = manager.start(world, account.username)
            if (cancelled) {
                manager.stop()
                return
            }
            val version = Versions[VersionLoader.VANILLA] ?: throw IllegalStateException("Version ${VersionLoader.VANILLA} is not loaded")
            val session = PlaySession(
                connection = NetworkConnection(ServerAddress(endpoint.host, endpoint.port), native = true),
                account = account,
                version = version,
                profiles = guiRenderer.environment.profiles,
            )
            manager.attach(session)
            SingleplayerSessions.attach(session, manager)
            context.queue += {
                if (cancelled) {
                    manager.stopAsync()
                } else {
                    try {
                        QuickPlayLog.world = QuickPlayLog.WorldData(QuickPlayLog.Type.SINGLEPLAYER, world.directoryName, world.name)
                        context.rendering.client?.connect(session)
                    } catch (failure: Throwable) {
                        manager.stopAsync()
                        showError(failure)
                    }
                }
            }
        } catch (failure: Throwable) {
            if (!cancelled) context.queue += { showError(failure) }
        }
    }

    private fun cancel() {
        if (cancelled) return
        cancelled = true
        Thread({ manager.stop() }, "singleplayer-cancel").apply {
            isDaemon = true
            start()
        }
        guiRenderer.gui.pop()
    }

    private fun showError(failure: Throwable) {
        val error = manager.error
        val message = when (failure) {
            is SingleplayerJavaException -> translated("singleplayer.error.java", failure.required, failure.current)
            is SingleplayerEulaException -> translated("singleplayer.error.eula")
            else -> error?.message ?: failure.message ?: failure.toString()
        }
        val reason = buildString {
            append(message)
            if (failure !is SingleplayerJavaException && failure !is SingleplayerEulaException) error?.hint?.let { append('\n').append(it) }
            (error?.crash ?: (failure as? SingleplayerCrashException)?.crashReport)?.let { append("\nCrash log: ").append(it.logFile) }
        }
        DisconnectedScreen.open(
            guiRenderer,
            ChatComponent.of("singleplayer.error.title".i18n()),
            ChatComponent.of(reason),
            "gui.toTitle".i18n(),
        ) {
            context.rendering.client?.backToTitle() ?: run {
                guiRenderer.gui.clear()
                guiRenderer.gui.push(TitleScreen)
            }
        }
    }

    companion object {
        fun open(guiRenderer: GUIRenderer, world: SingleplayerWorld, store: WorldStore = WorldStore()) {
            guiRenderer.gui.push(StartingWorldScreen(guiRenderer, world, store))
        }
    }
}

private fun translated(key: String, vararg data: Any?): String = IntegratedLanguage.LANGUAGE.forceTranslate(libreblock(key), *data).message
