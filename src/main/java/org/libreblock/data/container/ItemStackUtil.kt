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

package org.libreblock.data.container

import de.bixilon.kutil.json.MutableJsonObject
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.stack.properties.*
import org.libreblock.data.registries.item.items.DurableItem
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.libreblock.protocol.network.session.play.PlaySession

object ItemStackUtil {

    fun of(item: Item, count: Int = 1): ItemStack? {
        if (count == 0) return null

        return ItemStack(item, count)
    }

    fun of(item: DurableItem, count: Int = 1, durability: Int, session: PlaySession, nbt: MutableJsonObject? = null): ItemStack? {
        item as Item

        val property = when {
            nbt == null || nbt.isEmpty() -> DurabilityProperty(durability = durability)
            else -> DurabilityProperty.of(item, nbt)?.copy(durability = durability)
        }

        return of(item, count, session, nbt, durability = property)
    }

    fun of(item: Item, count: Int, session: PlaySession, nbt: MutableJsonObject? = null, durability: DurabilityProperty? = null): ItemStack? {
        if (count == 0) return null

        if (nbt == null || nbt.isEmpty()) return ItemStack(item, count, durability = durability)

        val display = DisplayProperty.of(session.language, nbt)
        val durability = durability ?: DurabilityProperty.of(item, nbt)
        val enchanting = EnchantingProperty.of(session.registries.enchantment, nbt)
        val hide = HideProperty.of(nbt)

        val nbt = NbtProperty.of(nbt)

        return ItemStack(item, count, display, durability, enchanting, hide, nbt)
    }

    fun of(item: Item, count: Int, session: PlaySession, components: ItemComponents): ItemStack? {
        if (count == 0) return null
        if (components == ItemComponents.EMPTY) return ItemStack(item, count)

        val name = components[CUSTOM_NAME]?.let { ChatComponent.ofTree(it, session.language, null, false) }
        val lore = components[LORE]?.unsafeCast<List<Any?>>()?.map { ChatComponent.ofTree(it, session.language, null, false) } ?: emptyList()
        val color = components[DYED_COLOR]?.let { (it as Int).rgb() }
        val display = DisplayProperty(name, lore, color)

        val durability = (item as? DurableItem)?.takeIf { it.maxDurability > 0 }?.let { durable -> DurabilityProperty(durable.maxDurability - ((components[DAMAGE] as Int?) ?: 0), UNBREAKABLE in components.added) }
        val enchanting = components[ENCHANTMENTS]?.unsafeCast<Map<Int, Int>>()?.let { EnchantingProperty(it.mapKeys { (id, _) -> session.registries.enchantment[id] }) } ?: EnchantingProperty.DEFAULT

        return ItemStack(item, count, display, durability, enchanting, components = components)
    }

    private val CUSTOM_NAME = minecraft("custom_name")
    private val LORE = minecraft("lore")
    private val DYED_COLOR = minecraft("dyed_color")
    private val DAMAGE = minecraft("damage")
    private val UNBREAKABLE = minecraft("unbreakable")
    private val ENCHANTMENTS = minecraft("enchantments")
}
