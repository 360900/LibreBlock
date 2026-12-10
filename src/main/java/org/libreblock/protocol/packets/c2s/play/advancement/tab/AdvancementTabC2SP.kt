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

package org.libreblock.protocol.packets.c2s.play.advancement.tab

import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer

abstract class AdvancementTabC2SP(
    val action: Action,
    val tab: ResourceLocation? = null,
) : PlayC2SPacket {

    override fun write(buffer: PlayOutByteBuffer) {
        buffer.writeVarInt(action.ordinal)
        if (action == Action.OPEN_TAB) {
            buffer.writeResourceLocation(tab ?: throw NullPointerException())
        }
    }

    enum class Action {
        OPEN_TAB,
        CLOSE_TAB,
        ;

        companion object : ValuesEnum<Action> {
            override val VALUES: Array<Action> = values()
            override val NAME_MAP: Map<String, Action> = EnumUtil.getEnumValues(VALUES)
        }
    }
}
