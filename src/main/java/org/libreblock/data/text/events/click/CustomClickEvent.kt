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

package org.libreblock.data.text.events.click

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.identified.ResourceLocationUtil
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.protocol.packets.c2s.play.chat.CustomClickActionC2SP

/** A custom click action; chat sends it to the server unless it is one of chat's internal ids (spec ui/chat statement 33). */
data class CustomClickEvent(
    val id: ResourceLocation,
    val payload: Any?,
) : ClickEvent {

    override fun onClick(guiRenderer: GUIRenderer, position: Vec2f, button: MouseButtons, action: MouseActions) {
        if (button != MouseButtons.LEFT || action != MouseActions.PRESS) return
        if (id in INTERNAL) return
        guiRenderer.context.session?.connection?.send(CustomClickActionC2SP(id, payload))
    }

    override fun serialize(json: Boolean) = mutableMapOf<String, Any>("action" to name, "id" to id.toString()).apply { payload?.let { this["payload"] = it } }

    companion object : ClickEventFactory<CustomClickEvent> {
        override val name: String = "custom"
        val INTERNAL = setOf(minecraft("internal/expand_chat_queue"), minecraft("internal/go_to_restrictions_screen"))

        override fun build(json: JsonObject, restricted: Boolean): CustomClickEvent {
            return CustomClickEvent(ResourceLocationUtil.identifier(json["id"].toString()), json["payload"])
        }
    }
}
