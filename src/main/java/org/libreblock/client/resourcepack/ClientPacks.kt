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
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.RenderLoader.reloadResources
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageErrorMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.ResourcePackScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.mods.PackTexts
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.gui.rendering.title.ReloadOverlay
import org.libreblock.modding.event.events.KickEvent
import java.util.concurrent.atomic.AtomicBoolean

/** Connects the pack service to a running client: prompts, disconnects and reload follow-ups */
class ClientPacks(private val client: Client) : ServerPackUi {
    @Volatile
    private var screen: ResourcePackScreen? = null
    @Volatile
    private var lastServer: ServerData? = null
    private val reloadListener = ::onReload

    /** Installed as the pack service's client; [uninstall] ends it before anything else */
    private val active get() = PackService.ui === this

    fun install() {
        PackService.ui = this
        PackService.reloadListeners += reloadListener
        PackService.abort = {
            if (active) {
                client.rendering.runOnRenderThread { client.context.renderer[GUIRenderer]?.hideReload() }
                client.abortPackReload(PackService.session)
            }
        }
        PackService.overlay = ::overlay
        PackService.fence = client.context.fence::exclusive
        client.context.reloadFailed = { error -> PackService.run { PackService.reloads.failed(error) } }
        PackService.progress = ::progress
        PackService.toast = { title, message -> toast(ToastText(title, emptyList()), message?.let { ToastText(it, emptyList()) }) }
    }

    fun uninstall() {
        PackService.reloadListeners -= reloadListener
        if (PackService.ui === this) {
            PackService.ui = PackService.NOOP_UI
            PackService.abort = {}
            PackService.overlay = { {} }
            PackService.fence = { it() }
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

    private fun onReload() {
        if (!active) return
        ScreenText.invalidate()
        client.reloadNotifications()
        // data/resource-packs 53-54: the previous connection may still be unloading while the next one starts.
        val session = PackService.session
        if (session?.languageOrNull != null) {
            LanguageUtil.reload(session.profiles.session.language ?: session.profiles.eros.general.language, session.assets) { code -> client.openScreen { LanguageErrorMenu.open(it, session.language, code) } }?.let { session.language = it }
        }
        val fonts = client.context.prepareFonts(client.context.environment.assets)
        // closed unless the reload uploaded it: an inactive owner, a stopped render loop or a reload that throws first drop it
        fonts.use {
            client.rendering.runOnRenderThread {
                if (!active) return@runOnRenderThread
                val context = client.context
                context.renderer[GUIRenderer]?.reloadAtlas()
                context.reloadResources(fonts)
            }
        }
    }

    /** The loading overlay of a pack reload: one asked for while an overlay shows starts once that is gone, only a recovery comes up without fade-in, and the reload goes on once the overlay covers the screen (data/resource-packs rules 36 and 39). */
    private fun overlay(recovery: Boolean): () -> Unit {
        val gui = client.context.renderer[GUIRenderer] ?: return {}
        while (!recovery && gui.overlay != null && active) Thread.sleep(OVERLAY_POLL)
        val done = AtomicBoolean()
        var overlay: ReloadOverlay? = null
        if (!client.rendering.runOnRenderThread { if (active) { gui.showReload(!recovery, done::get, progress = { PackService.reloads.progress.toFloat() }); overlay = gui.overlay } }) return {}
        while (gui.overlay === overlay && overlay?.hidesScreen == false && active) Thread.sleep(OVERLAY_POLL)
        return { done.set(true) }
    }

    private fun close() {
        val screen = this.screen ?: return
        this.screen = null
        screen.close()
    }

    override fun prompt(prompt: PackPrompt) = client.openScreen { gui ->
        // Only the live prompt of the bound connection opens.
        if (!active || PackService.handler.prompt !== prompt) return@openScreen
        close()
        val screen = ResourcePackScreen(gui, prompt, { PackService.answerPrompt(prompt, true) }, { PackService.answerPrompt(prompt, false) })
        this.screen = screen
        gui.gui.push(screen)
    }

    override fun closePrompt() = client.openScreen {
        if (PackService.handler.prompt !== screen?.prompt) close()
    }

    override fun disconnect(reason: String) {
        val session = PackService.session ?: return
        if (!active) return
        lastServer = session.server
        session.events.fire(KickEvent(session, ChatComponent.of(PackTexts.text(reason))))
        session.terminate()
    }

    override fun saveStatus(status: ServerPackStatus?) {
        val server = PackService.session?.server ?: lastServer ?: return
        if (!active) return
        if (status != null) server.resourcePackPolicy = ResourcePackPolicy.of(status.accept)
        ServerList.saveSingle(server)
    }

    private companion object {
        const val OVERLAY_POLL = 20L
    }
}
