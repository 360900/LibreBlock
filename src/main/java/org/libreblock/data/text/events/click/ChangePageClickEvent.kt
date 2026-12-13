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
import de.bixilon.kutil.primitive.IntUtil.toInt

/** Turns a book page; it acts only in book screens. */
data class ChangePageClickEvent(
    val page: Int,
) : ClickEvent {

    override fun serialize(json: Boolean) = mapOf("action" to name, "page" to page)

    companion object : ClickEventFactory<ChangePageClickEvent> {
        override val name: String = "change_page"

        override fun build(json: JsonObject, restricted: Boolean): ChangePageClickEvent {
            return ChangePageClickEvent((json["page"] ?: json["value"])?.toInt() ?: 1)
        }
    }
}
