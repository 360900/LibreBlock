/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.text.events.click

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.primitive.IntUtil.toInt
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** Turns a book page; other screens only log an error. */
data class ChangePageClickEvent(
    val page: Int,
) : ClickEvent {

    override fun onClick(guiRenderer: GUIRenderer, position: Vec2f, button: MouseButtons, action: MouseActions) {
        if (button != MouseButtons.LEFT || action != MouseActions.PRESS) return
        Log.log(LogMessageType.GENERAL, LogLevels.ERROR) { "Unhandled click event: $this" }
    }

    override fun serialize(json: Boolean) = mapOf("action" to name, "page" to page)

    companion object : ClickEventFactory<ChangePageClickEvent> {
        override val name: String = "change_page"

        override fun build(json: JsonObject, restricted: Boolean): ChangePageClickEvent {
            return ChangePageClickEvent((json["page"] ?: json["value"])?.toInt() ?: 1)
        }
    }
}
