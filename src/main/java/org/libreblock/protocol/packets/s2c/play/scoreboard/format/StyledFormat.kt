/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.packets.s2c.play.scoreboard.format

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponentDecoder
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

/** The score number as text in [style], a text component compound without content. */
class StyledFormat(val style: Map<String, Any?>) : NumberFormat {

    init {
        decode(0)
    }

    constructor(buffer: PlayInByteBuffer) : this((buffer.readNBT() as? Map<*, *>)?.unsafeCast<Map<String, Any?>>() ?: throw IllegalArgumentException("Number format style is not a compound"))

    private fun decode(value: Int) = TextComponentDecoder.decode(style + ("text" to value.toString()))

    override fun format(value: Int) = ChatComponent.ofTree(decode(value), null, null, restricted = true)
}
