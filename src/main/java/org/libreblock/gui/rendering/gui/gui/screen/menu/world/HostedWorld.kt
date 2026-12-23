/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.menu.world

import org.libreblock.data.entities.entities.player.local.PlayerPrivateKey
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.events.click.CopyToClipboardClickEvent
import org.libreblock.data.text.events.hover.TextHoverEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.StartingWorldScreen
import org.libreblock.gui.rendering.profiling.ProfilingSources
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.singleplayer.LanHost
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.singleplayer.WorldHost
import org.libreblock.singleplayer.WorldStore
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.concurrent.CompletableFuture
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.HostOptionsSpec as Spec

/** Apply on a hosted world: the host calls run in order off the render thread, the scope change last. */
object HostedWorld {
    private val executor = ProfilingSources.newSingleThreadExecutor("world-options-host") { Thread(it, "world-options-host").apply { isDaemon = true } }

    /**
     * The host steps in order; [lock] sends the lock after the host has set the difficulty. A step that fails does not stop the
     * others. When the host does not take a forced game mode set by hand, [rejected] learns whether a publish depended on it, and
     * that publish is left out.
     */
    fun apply(host: WorldHost, changes: Spec.Changes, lock: () -> Unit, rejected: (publishing: Boolean) -> Unit = {}, scope: (Spec.Scope) -> Unit) {
        executor.execute {
            step { changes.difficulty?.let(host::setDifficulty) }
            step(lock)
            step { changes.allowCommands?.let(host::setAllowCommands) }
            val refused = changes.forcedGameMode?.let { forced -> step { host.setForcedGameMode(forced) } != true } == true && changes.forceChosen
            step { changes.defaultGameMode?.let(host::setDefaultGameMode) }
            step { changes.personalGameMode?.let(host::setPersonalGameMode) }
            step { changes.commandAccess?.let(host::setCommandAccess) }
            val publishing = changes.scope?.port != null
            if (refused) rejected(publishing)
            changes.scope?.takeUnless { refused && publishing }?.let(scope)
        }
    }

    private fun <T> step(action: () -> T): T? = try {
        action()
    } catch (error: Throwable) {
        Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Could not apply the world options: $error" }
        null
    }

    /** The host did not take the forced game mode set by hand: a client system message, which also says when publishing was left out. */
    fun rejected(gui: GUIRenderer, publishing: Boolean) {
        val context = gui.context
        val session = context.session ?: return
        context.queue += { session.util.sendSystem(ScreenText.tr(context, if (publishing) FORCE_REJECTED_PUBLISH else FORCE_REJECTED)) }
    }

    /** Reads [value] from the host off the render thread, after the Apply steps handed over before; [then] gets the value, [failed] what [value] threw. */
    fun <T> read(value: () -> T, failed: (Throwable) -> Unit, then: (T) -> Unit) = executor.execute { runCatching(value).fold(then, failed) }

    /** The messages of a scope change, in order. */
    fun messages(context: (String, Array<out Any?>) -> ChatComponent, scope: Spec.Scope, published: Boolean): List<ChatComponent> = buildList {
        if (scope.wasPublished) add(context(Spec.STOPPED, emptyArray()))
        val port = scope.port ?: return@buildList
        if (!published) {
            add(context(Spec.FAILED, emptyArray()))
            return@buildList
        }
        val text = port.toString()
        val number = TextComponent(text).color(ChatColors.GREEN).clickEvent(CopyToClipboardClickEvent(text)).hoverEvent(TextHoverEvent(context("chat.copy.click", emptyArray()))).apply { insertion = text }
        add(context(Spec.STARTED, arrayOf(context("chat.square_brackets", arrayOf(number)))))
    }

    /** Each message as a client system message, narrated as system speech; the window title follows the published state. */
    private fun post(session: PlaySession, messages: List<ChatComponent>) {
        for (message in messages) session.util.sendSystem(message)
    }

    private fun translate(gui: GUIRenderer): (String, Array<out Any?>) -> ChatComponent = { key, data -> ScreenText.tr(gui.context, key, *data) }

    /** Publishing restarts the client's online social state and starts a profile key pair request before listening. */
    fun publish(session: PlaySession, scope: Spec.Scope): CompletableFuture<PlayerPrivateKey?>? {
        if (scope.port == null) return null
        session.social.restart()
        if (!scope.wasPublished) {
            SingleplayerSessions.manager(session)?.socialOnline = true
            if (session.secureChat.signing) session.social.requestBlocked(session.account, again = true)
        }
        return session.player.keyManagement.startPending()
    }

    /**
     * The external server cannot start or stop listening while it runs, so the client lets go of the session, the server restarts on
     * the new address after a save and the client joins it again behind the starting screen; the messages follow once it plays.
     */
    fun changeScope(gui: GUIRenderer, host: WorldHost, scope: Spec.Scope) {
        val manager = host as? SingleplayerManager ?: return
        val context = gui.context
        val session = context.session ?: return
        val keys = publish(session, scope)
        if (!scope.wasPublished && scope.port != null && !LanHost.available(scope.port)) {
            context.queue += { post(session, messages(translate(gui), scope, false)) }
            return
        }
        val world = manager.world ?: return
        val client = context.rendering.client ?: return
        var published = false
        manager.detach()
        client.suspendPlay { next ->
            next.gui.push(StartingWorldScreen(next, world, WorldStore(), manager, launch = { manager.rebind(scope.port).also { published = it.published }.endpoint }, title = RESTARTING.i18n(), account = session.account) { joined ->
                client.whenPlaying(joined) {
                    keys?.let { joined.player.keyManagement.startPending(it) }
                    post(joined, messages(translate(next), scope, published))
                }
            })
        }
    }

    private const val RESTARTING = "singleplayer.restarting.title"
    const val FORCE_REJECTED = "singleplayer.force_game_mode.rejected"
    const val FORCE_REJECTED_PUBLISH = "singleplayer.force_game_mode.rejected.publish"
}
