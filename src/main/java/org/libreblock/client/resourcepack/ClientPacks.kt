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
import org.libreblock.client.ClientStates
import org.libreblock.client.server.ServerData.ResourcePackPolicy
import org.libreblock.client.server.ServerList
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.RenderLoader.reloadTextures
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
    private var active = false
    private var clientGeneration = 0L
    private val reloadListener = ::onReload

    private fun isActive() = active && PackService.isCurrentClient(this, clientGeneration) && client.state != ClientStates.QUITTING

    fun install() {
        active = true
        clientGeneration = PackService.registerClient(this)
        PackService.ui = this
        PackService.reloadListeners += reloadListener
        PackService.abort = {
            if (isActive()) {
                client.rendering.runOnRenderThread { client.context.renderer[GUIRenderer]?.hideReload() }
                client.abortPackReload()
            }
        }
        PackService.overlay = ::overlay
        PackService.progress = { progress() }
        PackService.toast = { title, message -> if (isActive()) toast(ToastText(title, emptyList()), message?.let { ToastText(it, emptyList()) }) }
    }

    internal fun isQuitting() = client.state == ClientStates.QUITTING

    /** Stops this client's pack ownership before teardown can block; [uninstall] still cleans the UI afterwards. */
    fun fence() {
        active = false
        PackService.deactivateClient(this, clientGeneration)
        if (PackService.ui === this) PackService.fenceClient()
    }

    fun uninstall() {
        active = false
        PackService.deactivateClient(this, clientGeneration)
        PackService.reloadListeners -= reloadListener
        if (PackService.ui === this) {
            PackService.ui = PackService.NOOP_UI
            PackService.abort = {}
            PackService.overlay = { {} }
            PackService.progress = { PackService.LogProgress }
            PackService.toast = PackService::logToast
            PackService.fenceClient()
        }
        PackService.unregisterClient(this, clientGeneration)
        gui { renderer ->
            close()
            renderer.dismissToast(ToastsElement.Kinds.PACK_DOWNLOAD)
        }
    }

    private fun gui(action: (GUIRenderer) -> Unit) = client.rendering.runOnRenderThread { client.context.renderer[GUIRenderer]?.let(action) }

    private fun toast(title: ToastText, message: ToastText?, kind: ToastsElement.Kinds? = null) = gui {
        if (!isActive()) return@gui
        it.systemToast(PackTexts.text(title.key, *title.args.toTypedArray()), message?.let { message -> PackTexts.text(message.key, *message.args.toTypedArray()) }, kind)
    }

    private fun progress(): DownloadProgress {
        val token = clientGeneration
        val binding = PackService.bindingGeneration
        fun current() = active && clientGeneration == token && PackService.isCurrentClient(this, token) && PackService.bindingGeneration == binding && client.state != ClientStates.QUITTING
        return ToastProgress(
            { title, message ->
                gui { renderer ->
                    if (!current()) return@gui
                    renderer.systemToast(PackTexts.text(title.key, *title.args.toTypedArray()), message?.let { text -> PackTexts.text(text.key, *text.args.toTypedArray()) }, ToastsElement.Kinds.PACK_DOWNLOAD)
                }
            },
            {
                gui { renderer ->
                    if (current()) renderer.dismissToast(ToastsElement.Kinds.PACK_DOWNLOAD)
                }
            },
        )
    }

    override fun dismissProgress() {
        if (!isActive()) return
        gui { if (isActive()) it.dismissToast(ToastsElement.Kinds.PACK_DOWNLOAD) }
    }

    private fun onReload() {
        if (!isActive()) return
        ScreenText.invalidate()
        client.reloadNotifications()
        // data/resource-packs 53-54: the previous connection may still be unloading while the next one starts.
        val session = client.packSession
        if (session?.languageOrNull != null) {
            LanguageUtil.reload(session.profiles.session.language ?: session.profiles.eros.general.language, session.assets) { code -> client.openScreen { LanguageErrorMenu.open(it, session.language, code) } }?.let { session.language = it }
        }
        client.rendering.runOnRenderThread {
            if (!isActive()) return@runOnRenderThread
            val context = client.context
            context.renderer[GUIRenderer]?.reloadAtlas()
            context.reloadTextures()
            context.system.shader.reload()
            context.reloadFonts()
            context.tints.reload()
        }
    }

    /** The loading overlay of a pack reload: one asked for while an overlay shows starts once that is gone, only a recovery comes up without fade-in, and the reload goes on once the overlay covers the screen (data/resource-packs rules 36 and 39). */
    private fun overlay(recovery: Boolean): () -> Unit {
        if (!isActive()) return {}
        val gui = client.context.renderer[GUIRenderer] ?: return {}
        while (!recovery && gui.overlay != null && isActive()) Thread.sleep(OVERLAY_POLL)
        if (!isActive()) return {}
        val done = AtomicBoolean()
        var overlay: ReloadOverlay? = null
        if (!client.rendering.runOnRenderThread { if (isActive()) { gui.showReload(!recovery, done::get); overlay = gui.overlay } }) return {}
        while (gui.overlay === overlay && overlay?.hidesScreen == false && isActive()) Thread.sleep(OVERLAY_POLL)
        return { done.set(true) }
    }

    private fun close() {
        val screen = this.screen ?: return
        this.screen = null
        screen.close()
    }

    override fun prompt(prompt: PackPrompt) {
        val token = clientGeneration
        val binding = PackService.bindingGeneration
        client.openScreen { gui ->
            if (!isActive() || clientGeneration != token || PackService.bindingGeneration != binding || PackService.handler.prompt !== prompt) return@openScreen
            close()
            val screen = ResourcePackScreen(gui, prompt, { PackService.answerPrompt(prompt, true) }, { PackService.answerPrompt(prompt, false) })
            this.screen = screen
            gui.gui.push(screen)
        }
    }

    override fun closePrompt() {
        val token = clientGeneration
        client.openScreen { _ ->
            if (clientGeneration != token) return@openScreen
            val screen = this.screen ?: return@openScreen
            if (PackService.handler.prompt !== screen.prompt) close()
        }
    }

    override fun disconnect(reason: String) {
        if (!isActive()) return
        val session = client.session ?: return
        session.events.fire(KickEvent(session, ChatComponent.of(PackTexts.text(reason))))
        session.terminate()
    }

    override fun saveStatus(status: ServerPackStatus?) {
        if (!isActive()) return
        val server = client.session?.server ?: return
        if (status != null) server.resourcePackPolicy = ResourcePackPolicy.of(status.accept)
        ServerList.saveSingle(server)
    }

    private companion object {
        const val OVERLAY_POLL = 20L
    }
}
