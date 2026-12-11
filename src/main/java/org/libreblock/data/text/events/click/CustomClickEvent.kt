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

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.KUtil.toResourceLocation

/** A custom click action; chat sends it to the server unless it is one of chat's internal ids (spec ui/chat statement 33). */
data class CustomClickEvent(
    val id: ResourceLocation,
    val payload: Any?,
) : ClickEvent {

    companion object : ClickEventFactory<CustomClickEvent> {
        override val name: String = "custom"

        override fun build(json: JsonObject, restricted: Boolean): CustomClickEvent {
            return CustomClickEvent(json["id"].toString().toResourceLocation(), json["payload"])
        }
    }
}
