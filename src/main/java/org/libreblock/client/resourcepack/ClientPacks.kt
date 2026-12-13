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
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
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
    private val reloadListener = ::onReload

    fun install() {
        PackService.ui = this
        PackService.reloadListeners += reloadListener
        PackService.abort = {
            client.rendering.runOnRenderThread { client.context.renderer[GUIRenderer]?.hideReload() }
            client.leavePlay()
        }
        PackService.overlay = ::overlay
        PackService.progress = { ToastProgress({ title, message -> toast(title, message, ToastsElement.Kinds.PACK_DOWNLOAD) }) { gui { it.dismissToast(ToastsElement.Kinds.PACK_DOWNLOAD) } } }
        PackService.toast = { title, message -> toast(ToastText(title, emptyList()), message?.let { ToastText(it, emptyList()) }) }
    }

    fun uninstall() {
        PackService.reloadListeners -= reloadListener
        if (PackService.ui === this) {
            PackService.ui = PackService.NOOP_UI
            PackService.abort = {}
            PackService.overlay = { {} }
            PackService.progress = { PackService.LogProgress }
            PackService.toast = PackService::logToast
        }
    }

    private fun gui(action: (GUIRenderer) -> Unit) = client.rendering.runOnRenderThread { client.context.renderer[GUIRenderer]?.let(action) }

    private fun toast(title: ToastText, message: ToastText?, kind: ToastsElement.Kinds? = null) = gui {
        it.systemToast(PackTexts.text(title.key, *title.args.toTypedArray()), message?.let { message -> PackTexts.text(message.key, *message.args.toTypedArray()) }, kind)
    }

    private fun onReload() {
        ScreenText.invalidate()
        client.reloadNotifications()
        val session = client.session
        if (session != null) {
            LanguageUtil.reload(session.profiles.session.language ?: session.profiles.eros.general.language, session.assets) { code -> client.openScreen { LanguageErrorMenu.open(it, session.language, code) } }?.let { session.language = it }
        }
        client.rendering.runOnRenderThread {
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
        val gui = client.context.renderer[GUIRenderer] ?: return {}
        while (!recovery && gui.overlay != null && client.state != ClientStates.QUITTING) Thread.sleep(OVERLAY_POLL)
        val done = AtomicBoolean()
        var overlay: ReloadOverlay? = null
        if (!client.rendering.runOnRenderThread { gui.showReload(!recovery, done::get); overlay = gui.overlay }) return {}
        while (gui.overlay === overlay && overlay?.hidesScreen == false && client.state != ClientStates.QUITTING) Thread.sleep(OVERLAY_POLL)
        return { done.set(true) }
    }

    private fun close(gui: GUIRenderer) {
        val screen = this.screen ?: return
        this.screen = null
        gui.gui.elementOrder.find { (it as? LayoutedGUIElement<*>)?.layout === screen }?.let { gui.gui.pop(it) }
    }

    override fun prompt(prompt: PackPrompt) = client.openScreen { gui ->
        close(gui)
        val screen = ResourcePackScreen(gui, prompt, { PackService.run { PackService.handler.accept() } }, { PackService.run { PackService.handler.decline() } })
        this.screen = screen
        gui.gui.push(screen)
    }

    override fun closePrompt() = client.openScreen { close(it) }

    override fun disconnect(reason: String) {
        val session = client.session ?: return
        session.events.fire(KickEvent(session, ChatComponent.of(PackTexts.text(reason))))
        session.terminate()
    }

    override fun saveStatus(status: ServerPackStatus?) {
        val server = client.session?.server ?: return
        if (status != null) server.resourcePackPolicy = ResourcePackPolicy.of(status.accept)
        ServerList.saveSingle(server)
    }

    private companion object {
        const val OVERLAY_POLL = 20L
    }
}
