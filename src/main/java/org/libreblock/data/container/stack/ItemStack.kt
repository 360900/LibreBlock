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
package org.libreblock.data.container.stack

import de.bixilon.kutil.exception.Broken
import org.libreblock.data.Rarities
import org.libreblock.data.container.stack.properties.*
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.enchantment.Enchantment
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.DurableItem
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.text.ChatComponent

/** An [empty] stack has a [count] of 0 or less, only servers before 1.9 have them: see [counted]. Everywhere else no stack is null. */
data class ItemStack(
    val item: Item,
    val count: Int = 1,
    val display: DisplayProperty = DisplayProperty.DEFAULT,
    val durability: DurabilityProperty? = null,
    val enchanting: EnchantingProperty = EnchantingProperty.DEFAULT,
    val hide: HideProperty = HideProperty.DEFAULT,
    val nbt: NbtProperty = NbtProperty.DEFAULT,
    val components: ItemComponents = ItemComponents.EMPTY,
    val empty: Boolean = false,
) {
    /** Ticks left of the hotbar pop animation (inventory/player-slots rule 22). */
    var popTime = 0

    init {
        assert((count > 0) != empty) { "Must have positive stack count: $count" }
        if (durability != null) {
            assert(item is DurableItem) { "Can not have durability set when item is not durable" }
        }
    }

    val rarity: Rarities
        get() {
            val rarity = when {
                components.rarity != null -> Rarities.VALUES.getOrElse(components.rarity!!) { Rarities.COMMON }
                ResourceLocation.of("minecraft:rarity") in components.removed -> Rarities.COMMON
                else -> item.rarity
            }
            if (enchanting.enchantments.isEmpty()) {
                return rarity
            }

            return when (rarity) {
                Rarities.COMMON, Rarities.UNCOMMON -> Rarities.RARE
                Rarities.RARE, Rarities.EPIC -> Rarities.EPIC
            }
        }

    fun getDisplayName(language: Translator?): ChatComponent {
        display.displayName?.let { return it }
        if (language != null) {
            val translated = language.forceTranslate(item.translationKey)
            rarity.color.let { color -> translated.setFallbackColor(color) }
            return translated
        }
        return ChatComponent.of(toString())
    }

    fun matches(other: ItemStack?): Boolean {
        if (other == null) return false
        return item == other.item && display == other.display && durability == other.durability && enchanting == other.enchanting && hide == other.hide && nbt == other.nbt && components == other.components
    }

    @Deprecated("final", level = DeprecationLevel.ERROR)
    fun copy(): Unit = Broken()

    /** An independent copy of this stack, including its transient rendering and bundle state. */
    fun copyStack(): ItemStack = copy(item, count, display, durability, enchanting, hide, nbt, components, empty).also {
        it.popTime = popTime
        it.bundleSelectedIndex = bundleSelectedIndex
    }

    @Deprecated("final", level = DeprecationLevel.ERROR)
    fun with(): Unit = Broken()

    fun with(count: Int = this.count, durability: Int? = this.durability?.durability): ItemStack? {
        if (count <= 0) return null

        var durabilityProperty = this.durability

        if (durability != null) {
            durabilityProperty = durabilityProperty?.copy(durability = durability) ?: DurabilityProperty(durability = durability)
        }

        return copy(count = count, durability = durabilityProperty, empty = false)
    }

    /** The same with any [count], also one without items. */
    fun counted(count: Int) = copy(count = count, empty = count <= 0)

    fun with(enchantment: Enchantment, level: Int): ItemStack {
        return copy(enchanting = enchanting.with(enchantment, level))
    }

    override fun toString() = "Item(type=${item}, count=${count})"

    var bundleSelectedIndex: Int = -1
}
