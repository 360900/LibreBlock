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
package org.libreblock.data.text

import de.bixilon.kutil.enums.BitEnumSet
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.events.click.ClickEvent
import org.libreblock.data.text.events.hover.HoverEvent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.RGBAColor
import java.util.*

/** An `object` content: drawn as one sprite glyph, its [message] is the fallback text of plain text extraction. */
class ObjectComponent(
    val sprite: ObjectSprite,
    fallback: String,
    color: RGBAColor? = null,
    formatting: BitEnumSet<FormattingCodes> = FormattingCodes.set(),
    font: ResourceLocation? = null,
    clickEvent: ClickEvent? = null,
    hoverEvent: HoverEvent? = null,
    shadowColor: Int? = null,
    insertion: String? = null,
) : TextComponent(fallback, color, formatting, font, clickEvent, hoverEvent, shadowColor, insertion) {

    override fun copy(): ChatComponent = ObjectComponent(sprite, message, color, formatting.copy(), font, clickEvent, hoverEvent, shadowColor, insertion)

    override fun equals(other: Any?) = other is ObjectComponent && sprite == other.sprite && super.equals(other)
    override fun hashCode() = sprite.hashCode()

    sealed interface ObjectSprite {
        val fallback: String
    }

    data class AtlasSprite(val atlas: ResourceLocation, val sprite: ResourceLocation) : ObjectSprite {
        override val fallback get() = if (atlas == BLOCKS) "[${sprite.short()}]" else "[${sprite.short()}@${atlas.short()}]"
    }

    data class PlayerSprite(val name: String?, val id: UUID?, val texture: ResourceLocation?, val slim: Boolean?, val hat: Boolean) : ObjectSprite {
        override val fallback get() = if (name != null) "[$name head]" else "[unknown player head]"

        val uuid: UUID get() = id ?: name?.let { UUID.nameUUIDFromBytes("OfflinePlayer:$it".toByteArray(Charsets.UTF_8)) } ?: NIL

        /** Index into the default skins, 0 to 8 slim and 9 to 17 wide. */
        val defaultSkin: Int get() = Math.floorMod(uuid.hashCode(), DEFAULT_SKINS.size * 2)
    }

    companion object {
        const val PLACEHOLDER = '￼'
        val BLOCKS = ResourceLocation(Namespaces.MINECRAFT, "blocks")
        val NIL = UUID(0L, 0L)
        val DEFAULT_SKINS = arrayOf("alex", "ari", "efe", "kai", "makena", "noor", "steve", "sunny", "zuri")

        fun defaultSkin(index: Int) = ResourceLocation(Namespaces.MINECRAFT, "entity/player/${if (index < DEFAULT_SKINS.size) "slim" else "wide"}/${DEFAULT_SKINS[index % DEFAULT_SKINS.size]}")

        private fun ResourceLocation.short() = if (namespace == Namespaces.MINECRAFT) path else toString()
    }
}
