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
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.TextComponentDecoder
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

/** The score number as text in [style]. */
class StyledFormat private constructor(private val style: TextComponent) : NumberFormat {

    /** [style] is a text component compound without content. */
    constructor(style: Map<String, Any?>) : this(TextComponentDecoder.decode(content(style)).component())

    constructor(buffer: PlayInByteBuffer) : this(buffer.decodeText(content(buffer.readNBT() as? Map<*, *> ?: throw IllegalArgumentException("Number format style is not a compound"))).component())

    override fun format(value: Int) = style.copy(message = value.toString(), formatting = style.formatting.copy())

    private companion object {
        /** Only the style counts, also when the compound has more. */
        fun content(style: Map<*, *>) = style.filterKeys { it != "type" && it != "extra" } + ("text" to "0")

        fun Any.component() = ChatComponent.ofTree(this, null, null, restricted = true).unsafeCast<TextComponent>()
    }
}
