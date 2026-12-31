/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.entities.entities.player.tab

import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.text.ChatComponent
import org.libreblock.util.ObservedGroup
import java.util.*

class TabList {
    val uuid: MutableMap<UUID, PlayerAdditional> = mutableMapOf()
    val name: MutableMap<String, PlayerAdditional> = mutableMapOf()

    /** Profile names of every player added this session (spec ui/chat statement 9). */
    val seen: MutableMap<String, UUID> = mutableMapOf()
    private val texts = ObservedGroup()
    var header by texts.observed(ChatComponent.EMPTY)
    var footer by texts.observed(ChatComponent.EMPTY)

    /** Both texts of one packet: whoever reads them in [exclusive] never gets those of two. */
    fun setTexts(header: ChatComponent, footer: ChatComponent) {
        val tell = exclusive {
            texts.change {
                this.header = header
                this.footer = footer
            }
        }
        tell()
    }

    /** Runs [action] with nobody else changing the list or the entries in it: what a packet changes shows all at once. */
    fun <T> exclusive(action: () -> T): T = synchronized(this, action)

    /** Each play phase starts with an empty list; the seen players stay (other/gaps-7 statement 10). */
    fun clear() = exclusive {
        uuid.clear()
        name.clear()
    }

    fun remove(uuid: UUID): Unit = exclusive {
        val entry = this.uuid.remove(uuid) ?: return@exclusive
        name.remove(entry.name, entry)
    }
}
