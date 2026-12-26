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
package org.libreblock.gui.rendering.gui.gui.screen.menu.dialog

import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.dialog.Dialog
import org.libreblock.data.dialog.DialogNavigation
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.GUIElement
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** Opens, replaces and clears dialog screens on the GUI stack (spec ui/dialogs). */
object DialogScreens {

    private class Stack(private val gui: GUIManager) : DialogNavigation.Stack<Any> {
        override val screens: List<Any> get() = gui.elementOrderSnapshot().map { (it as? LayoutedGUIElement<*>)?.layout ?: it }

        override fun kind(screen: Any) = when {
            screen is DialogScreen -> DialogNavigation.Kind.DIALOG
            screen is WaitingScreen -> DialogNavigation.Kind.WAITING
            screen is DialogConfirmScreen && screen.warning -> DialogNavigation.Kind.WARNING
            else -> DialogNavigation.Kind.OTHER
        }

        override fun push(screen: Any) = gui.push(screen as LayoutedElement)
        override fun insert(index: Int, screen: Any) = gui.insert(index, screen as LayoutedElement)

        override fun remove(screen: Any) {
            val element = (if (screen is LayoutedElement) gui.find(screen) else screen as? GUIElement) ?: return
            if (element.canPop) gui.pop(element) else gui.rearrange { it.remove(element) }
        }

        override fun replace(screen: Any, next: Any) {
            val index = screens.indexOf(screen)
            val element = gui.layout(next as LayoutedElement)
            gui.rearrange { it[index] = element }
        }
    }

    private fun stack(guiRenderer: GUIRenderer) = Stack(guiRenderer.gui)

    fun translate(guiRenderer: GUIRenderer, key: String, vararg args: Any?): ChatComponent = ScreenText.tr(guiRenderer.context, key, *args)

    fun open(guiRenderer: GUIRenderer, dialog: Dialog, session: PlaySession? = guiRenderer.context.session) {
        DialogNavigation.open(stack(guiRenderer), DialogScreen(guiRenderer, dialog, session))
    }

    /** Whether there is something to [clear], on any thread */
    fun isOpen(guiRenderer: GUIRenderer) = stack(guiRenderer).let { stack -> stack.screens.any { stack.kind(it) != DialogNavigation.Kind.OTHER } }

    fun clear(guiRenderer: GUIRenderer) {
        DialogNavigation.clear(stack(guiRenderer))
    }

    fun switch(screen: DialogScreen, target: DialogNavigation.Target) {
        DialogNavigation.switch(stack(screen.guiRenderer), screen, target) { WaitingScreen(screen.guiRenderer) }
        if (target == DialogNavigation.Target.CURRENT) screen.clearFocus()
    }

    fun replace(screen: DialogScreen, dialog: Dialog) {
        DialogNavigation.replace(stack(screen.guiRenderer), screen, DialogScreen(screen.guiRenderer, dialog, screen.session))
    }

    fun targetIsNone(screen: DialogScreen, target: DialogNavigation.Target) = DialogNavigation.targetIsNone(stack(screen.guiRenderer), screen, target)

    fun close(guiRenderer: GUIRenderer, screen: LayoutedElement) {
        stack(guiRenderer).remove(screen)
    }

    fun push(guiRenderer: GUIRenderer, screen: LayoutedElement) {
        guiRenderer.gui.push(screen)
    }

    /** Opens the warning screen of the dialog header button (spec ui/dialogs statement 29). */
    fun warn(guiRenderer: GUIRenderer, session: PlaySession? = guiRenderer.context.session) {
        session ?: return
        val singleplayer = SingleplayerSessions.manager(session) != null
        lateinit var screen: DialogConfirmScreen
        val back = { close(guiRenderer, screen) }
        screen = DialogConfirmScreen(
            guiRenderer,
            translate(guiRenderer, "menu.custom_screen_info.title"),
            translate(guiRenderer, "menu.custom_screen_info.contents"),
            listOf(
                translate(guiRenderer, if (singleplayer) "menu.returnToMenu" else "menu.disconnect") to { disconnect(guiRenderer, session) },
                translate(guiRenderer, "gui.back") to back,
            ),
            warning = true,
            onEscape = back,
        )
        push(guiRenderer, screen)
    }

    private fun disconnect(guiRenderer: GUIRenderer, session: PlaySession) {
        if (SingleplayerSessions.manager(session) != null) return PauseMenu.leaveWorld(guiRenderer)
        val reason = translate(guiRenderer, "menu.custom_screen_info.disconnect")
        guiRenderer.context.rendering.client?.leave(session, reason) ?: session.terminate()
    }

    /** Opens a dialog of the synced registry, logging decode errors. */
    fun open(guiRenderer: GUIRenderer, id: ResourceLocation) {
        val session = guiRenderer.context.session ?: return
        val dialog = try {
            session.dialogs[id]
        } catch (error: Throwable) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not decode dialog $id: $error" }
            null
        } ?: return
        open(guiRenderer, dialog)
    }

    fun register(guiRenderer: GUIRenderer) {
        guiRenderer.context.input.bindings.registerCheck(QUICK_ACTIONS to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_G)))
    }

    fun openQuickActions(guiRenderer: GUIRenderer) {
        val session = guiRenderer.context.requireSession()
        open(guiRenderer, session.dialogs.quickActionsDialog() ?: return)
    }

    val QUICK_ACTIONS = libreblock("quick_actions")
}
