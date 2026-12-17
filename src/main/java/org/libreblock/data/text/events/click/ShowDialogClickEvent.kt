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
package org.libreblock.data.text.events.click

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.dialog.DialogHolder
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreens
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** Opens a dialog given by registry id or inline definition (spec ui/dialogs statement 1). */
class ShowDialogClickEvent(
    val dialog: Any,
) : ClickEvent {

    fun holder(session: PlaySession): DialogHolder? = try {
        DialogCodec.decodeHolder(dialog, session.registries, session.languageView, session.dialogs, registryAccess = true)
    } catch (error: Throwable) {
        Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not decode dialog $dialog: $error" }
        null
    }

    override fun onClick(guiRenderer: GUIRenderer, position: Vec2f, button: MouseButtons, action: MouseActions) {
        if (button != MouseButtons.LEFT || action != MouseActions.PRESS) return
        val session = guiRenderer.context.session ?: return
        val dialog = try {
            holder(session)?.let { session.dialogs.resolve(it) }
        } catch (error: Throwable) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not decode dialog ${this.dialog}: $error" }
            null
        } ?: return
        DialogScreens.open(guiRenderer, dialog)
    }

    override fun serialize(json: Boolean) = mapOf("action" to name, "dialog" to dialog)

    override fun hashCode() = dialog.hashCode()

    override fun equals(other: Any?) = other is ShowDialogClickEvent && other.dialog == dialog

    companion object : ClickEventFactory<ShowDialogClickEvent> {
        override val name: String = "show_dialog"

        override fun build(json: JsonObject, restricted: Boolean): ShowDialogClickEvent {
            return ShowDialogClickEvent(json["dialog"] ?: throw IllegalArgumentException("Missing dialog"))
        }
    }
}
