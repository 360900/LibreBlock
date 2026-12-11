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

package org.libreblock.gui.rendering.gui.gui.screen.menu.session.dialog

import org.libreblock.data.dialog.AfterAction
import org.libreblock.data.dialog.Dialog
import org.libreblock.gui.rendering.gui.GUIElement
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.protocol.network.session.play.PlaySession

/**
 * Dialog screens keep the screen they replaced directly below them, so the stack (top first) encodes each dialog's previous screen.
 * A warning screen sits above the screen it returns to.
 */
object DialogStack {

    enum class Kinds {
        DIALOG,
        WAITING,
        WARNING,
        OTHER,
        ;
    }

    fun <T> show(stack: MutableList<T>, dialog: T, kind: (T) -> Kinds) {
        when (stack.firstOrNull()?.let(kind)) {
            Kinds.WARNING -> {
                if (stack.size > 1 && kind(stack[1]) == Kinds.DIALOG) stack.removeAt(1)
                stack.add(1, dialog)
            }

            Kinds.DIALOG, Kinds.WAITING -> stack[0] = dialog
            else -> stack.add(0, dialog)
        }
    }

    fun <T> clear(stack: MutableList<T>, kind: (T) -> Kinds) {
        when (stack.firstOrNull()?.let(kind)) {
            Kinds.WARNING -> if (stack.size > 1 && kind(stack[1]) == Kinds.DIALOG) stack.removeAt(1)
            Kinds.DIALOG -> stack.removeAt(0)
            else -> Unit
        }
    }

    /** Replaces [screen] by the screen [after] targets: itself, its previous screen or a waiting screen */
    fun <T> transition(stack: MutableList<T>, screen: T, after: AfterAction, waiting: () -> T) {
        val index = stack.indexOf(screen)
        if (index < 0) return
        when (after) {
            AfterAction.NONE -> Unit
            AfterAction.CLOSE -> stack.removeAt(index)
            AfterAction.WAIT_FOR_RESPONSE -> stack[index] = waiting()
        }
    }

    fun unwrap(element: GUIElement): Any = (element as? LayoutedGUIElement<*>)?.element ?: element

    fun kind(element: GUIElement) = when (unwrap(element)) {
        is DialogScreen -> Kinds.DIALOG
        is WaitingForResponseScreen -> Kinds.WAITING
        is DialogWarningScreen -> Kinds.WARNING
        else -> Kinds.OTHER
    }

    fun show(guiRenderer: GUIRenderer, session: PlaySession, dialog: Dialog) {
        val screen = guiRenderer.gui.layout(DialogScreen(guiRenderer, session, dialog))
        guiRenderer.gui.rearrange { show(it, screen, ::kind) }
    }

    fun clear(guiRenderer: GUIRenderer) {
        guiRenderer.gui.rearrange { clear(it, ::kind) }
    }

    fun element(stack: List<GUIElement>, screen: Any) = stack.firstOrNull { unwrap(it) === screen }
}
