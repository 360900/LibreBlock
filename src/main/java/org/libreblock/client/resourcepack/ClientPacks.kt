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

package org.libreblock.client.resourcepack

import org.libreblock.assets.pack.server.DownloadProgress
import org.libreblock.assets.pack.server.PackPrompt
import org.libreblock.assets.pack.server.ServerPackStatus
import org.libreblock.assets.pack.server.ServerPackUi
import org.libreblock.assets.pack.server.ToastProgress
import org.libreblock.assets.pack.server.ToastText
import org.libreblock.client.Client
import org.libreblock.client.server.ServerData
import org.libreblock.client.server.ServerData.ResourcePackPolicy
import org.libreblock.client.server.ServerList
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.ResourcePackScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.mods.PackTexts
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.gui.rendering.ResourceReload
import org.libreblock.gui.rendering.prepareReload
import org.libreblock.gui.rendering.reload.ReloadFrames
import org.libreblock.gui.rendering.title.ReloadOverlay
import org.libreblock.gui.rendering.shader.pack.PackShaderException
import org.libreblock.assets.pack.TerrainPackError
import org.libreblock.modding.event.events.KickEvent
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.concurrent.atomic.AtomicBoolean

/** Connects the pack service to a running client: prompts, disconnects and reload follow-ups */
class ClientPacks(private val client: Client) : ServerPackUi {
    @Volatile
    private var screen: ResourcePackScreen? = null
    @Volatile
    private var lastServer: ServerData? = null
    private val promptQueued = AtomicBoolean()
    private val reloadListener = ::onReload

    /** Installed as the pack service's client; [uninstall] ends it before anything else */
    private val active get() = PackService.ui === this

    fun install() {
        PackService.ui = this
        PackService.reloadListeners += reloadListener
        PackService.listeners = ResourceReload.LISTENERS
        PackService.abort = {
            if (active) {
                client.rendering.runOnRenderThread { client.context.renderer[GUIRenderer]?.hideReload() }
                client.abortPackReload(PackService.session)
            }
        }
        PackService.freeMemory = { active && client.freeMemory() }
        PackService.awaitOverlay = ::awaitOverlay
        PackService.overlay = ::overlay
        PackService.fence = client.context.fence::exclusive
        PackService.reloaded = client::prepareJoin
        client.context.reloadFailed = { error -> if (error is TerrainPackError) PackService.terrainFailed(error) else PackService.run { PackService.reloads.failed(error, (error as? PackShaderException)?.packs) } }
        PackService.progress = ::progress
        PackService.toast = { title, message -> toast(ToastText(title, emptyList()), message?.let { ToastText(it, emptyList()) }, ToastsElement.Kinds.PACK_LOAD_FAILURE) }
    }

    fun uninstall() {
        PackService.reloadListeners -= reloadListener
        if (PackService.ui === this) {
            PackService.ui = PackService.NOOP_UI
            PackService.listeners = 0
            PackService.abort = {}
            PackService.freeMemory = { false }
            PackService.awaitOverlay = {}
            PackService.overlay = { {} }
            PackService.fence = { it() }
            PackService.reloaded = {}
            client.context.reloadFailed = { throw it }
            PackService.progress = { PackService.LogProgress }
            PackService.toast = PackService::logToast
        }
        // Never waits for the renderer: stop calls this before anything else.
        client.context.queue += {
            close()
            client.context.renderer[GUIRenderer]?.dismissToast(ToastsElement.Kinds.PACK_DOWNLOAD)
        }
    }

    private fun gui(action: (GUIRenderer) -> Unit) = client.rendering.runOnRenderThread { client.context.renderer[GUIRenderer]?.let(action) }

    private fun toast(title: ToastText, message: ToastText?, kind: ToastsElement.Kinds? = null, valid: () -> Boolean = { true }) = gui {
        if (active && valid()) it.systemToast(PackTexts.text(title.key, *title.args.toTypedArray()), message?.let { message -> PackTexts.text(message.key, *message.args.toTypedArray()) }, kind)
    }

    /** The toast of one batch; it ends with the binding it was requested for */
    private fun progress(): DownloadProgress {
        val binding = PackService.manager.binding
        val current = { PackService.manager.binding === binding }
        return ToastProgress({ title, message -> toast(title, message, ToastsElement.Kinds.PACK_DOWNLOAD, current) }) { gui { if (active && current()) it.dismissToast(ToastsElement.Kinds.PACK_DOWNLOAD) } }
    }

    override fun dismissProgress() {
        gui { if (active) it.dismissToast(ToastsElement.Kinds.PACK_DOWNLOAD) }
    }

    /** The client is gone or its render loop stopped */
    private class Stopped : Exception(null, null, false, false)

    /** Applies on this thread while the render thread draws the overlay, and hands that what needs the graphics card. */
    private fun onReload() {
        if (!active) return
        val frames = ReloadFrames { action ->
            if (!client.rendering.runOnRenderThread { if (active) action() else throw Stopped() }) throw Stopped()
        }
        val reload = try {
            client.context.prepareReload(frames = frames)
        } catch (_: Stopped) {
            return
        }
        try {
            reload.prepare(PackService.reloads.steps::prepared)
            reload.apply(PackService.reloads.steps::step)
        } catch (_: Stopped) {
            return
        } finally {
            reload.close()
        }
    }

    /** A reload asked for while an overlay shows starts once that is gone. */
    private fun awaitOverlay() {
        val gui = client.context.renderer[GUIRenderer] ?: return
        while (gui.overlay != null && active) Thread.sleep(OVERLAY_POLL)
    }

    /** The loading overlay of a pack reload: only a recovery comes up without fade-in, the reload goes on once the overlay covers the screen, and its result is handled once the overlay finishes. */
    private fun overlay(recovery: Boolean): () -> Unit {
        val gui = client.context.renderer[GUIRenderer] ?: return {}
        val done = AtomicBoolean()
        var overlay: ReloadOverlay? = null
        if (!client.rendering.runOnRenderThread { if (active) { gui.showReload(!recovery, done::get, progress = { PackService.reloads.progress.toFloat() }); overlay = gui.overlay } }) return {}
        while (gui.overlay === overlay && overlay?.hidesScreen == false && active) Thread.sleep(OVERLAY_POLL)
        return {
            done.set(true)
            while (gui.overlay === overlay && overlay?.finished == false && active) Thread.sleep(OVERLAY_POLL)
        }
    }

    private fun close() {
        val screen = this.screen ?: return
        this.screen = null
        screen.close()
    }

    override fun prompt(prompt: PackPrompt) {
        if (!promptQueued.compareAndSet(false, true)) return
        client.queueScreen { gui ->
            promptQueued.set(false)
            val current = PackService.handler.prompt ?: return@queueScreen
            if (!active || !PackService.shows(current)) return@queueScreen
            try {
                close()
                val screen = ResourcePackScreen(gui, current, { PackService.answerPrompt(current, true) }, { PackService.answerPrompt(current, false) })
                this.screen = screen
                gui.gui.push(screen)
            } catch (error: Throwable) {
                Log.log(LogMessageType.ASSETS, LogLevels.WARN) { error }
            }
        }
    }

    override fun closePrompt() = client.openScreen {
        if (PackService.handler.prompt !== screen?.prompt) close()
    }

    override fun dropConnection() {
        val binding = PackService.manager.binding
        client.queueScreen {
            // A prompt may have opened meanwhile, including one from the next connection.
            val prompt = screen?.prompt
            if (prompt != null && prompt.requests.last().phase != PackService.manager.currentPhase) close()
            if (active && PackService.manager.binding === binding) it.dismissToast(ToastsElement.Kinds.PACK_DOWNLOAD)
        }
    }

    override fun disconnect(reason: String) {
        val session = PackService.session ?: return
        if (!active) return
        lastServer = session.server
        session.events.fire(KickEvent(session, ChatComponent.of(PackTexts.text(reason))))
        session.terminate()
    }

    override fun saveStatus(status: ServerPackStatus?): Boolean {
        val last = lastServer
        lastServer = null
        val server = last ?: PackService.session?.server ?: return false
        if (!active) return false
        if (status != null) server.resourcePackPolicy = ResourcePackPolicy.of(status.accept)
        ServerList.saveSingle(server)
        return true
    }

    private companion object {
        const val OVERLAY_POLL = 20L
    }
}
