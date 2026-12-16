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

package org.libreblock.data.container.stack

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.predicates.AdventurePredicates
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.NbtComponents

/** Data components an item stack sets ([added], raw values of their codecs) or removes from its item's defaults. */
data class ItemComponents(
    val added: Map<ResourceLocation, Any?> = emptyMap(),
    val removed: Set<ResourceLocation> = emptySet(),
    val dataForm: Boolean = false,
) {
    override fun equals(other: Any?): Boolean = other is ItemComponents && AdventurePredicates.sameComponents(this, other)

    override fun hashCode(): Int {
        var hash = removed.hashCode()
        for ((type, value) in added) hash += type.hashCode() xor AdventurePredicates.hashComponent(type, value)
        return hash
    }

    operator fun get(type: ResourceLocation) = added[type]

    /** Typed access to a component value. */
    @Suppress("UNCHECKED_CAST")
    fun <T> get(type: ResourceLocation, expected: Class<T>): T? = added[type]?.let { value ->
        require(expected.isInstance(value)) { "Component $type is not a ${expected.simpleName}" }
        value as T
    }

    fun text(type: ResourceLocation): ChatComponent? = added[type]?.let { ChatComponent.ofTree(it, null, null, false) }

    fun textList(type: ResourceLocation): List<ChatComponent> = added[type]?.unsafeCast<List<Any?>>()?.map { ChatComponent.ofTree(it, null, null, false) } ?: emptyList()

    fun int(type: ResourceLocation): Int? = added[type] as Int?

    fun float(type: ResourceLocation): Float? = added[type] as Float?

    fun bool(type: ResourceLocation): Boolean? = added[type] as Boolean?

    fun string(type: ResourceLocation): String? = added[type] as String?

    val customName: ChatComponent? get() = text(CUSTOM_NAME)
    val itemName: ChatComponent? get() = text(ITEM_NAME)
    val lore: List<ChatComponent> get() = textList(LORE)
    val damage: Int? get() = int(DAMAGE)
    val maxDamage: Int? get() = int(MAX_DAMAGE)
    val maxStackSize: Int? get() = int(MAX_STACK_SIZE)
    val dyedColor: Int? get() = int(DYED_COLOR)
    val unbreakable: Boolean get() = UNBREAKABLE in added
    val enchantmentGlintOverride: Boolean? get() = bool(ENCHANTMENT_GLINT_OVERRIDE)
    val rarity: Int? get() = int(RARITY)
    val itemModel: String? get() = string(ITEM_MODEL)
    val enchantments: Map<Int, Int>? get() = added[ENCHANTMENTS]?.unsafeCast<Map<Int, Int>>()
    val mapId: Int? get() = int(MAP_ID)
    val mapPostProcessing: MapPostProcessing?
        get() = int(MAP_POST_PROCESSING)?.let { if (it == 1) MapPostProcessing.SCALE else MapPostProcessing.LOCK }

    enum class MapPostProcessing {
        LOCK,
        SCALE,
    }

    companion object {
        val EMPTY = ItemComponents()

        private val CUSTOM_NAME = ResourceLocation.of("minecraft:custom_name")
        private val ITEM_NAME = ResourceLocation.of("minecraft:item_name")
        private val LORE = ResourceLocation.of("minecraft:lore")
        private val DAMAGE = ResourceLocation.of("minecraft:damage")
        private val MAX_DAMAGE = ResourceLocation.of("minecraft:max_damage")
        private val MAX_STACK_SIZE = ResourceLocation.of("minecraft:max_stack_size")
        private val DYED_COLOR = ResourceLocation.of("minecraft:dyed_color")
        private val UNBREAKABLE = ResourceLocation.of("minecraft:unbreakable")
        private val ENCHANTMENT_GLINT_OVERRIDE = ResourceLocation.of("minecraft:enchantment_glint_override")
        private val RARITY = ResourceLocation.of("minecraft:rarity")
        private val ITEM_MODEL = ResourceLocation.of("minecraft:item_model")
        private val ENCHANTMENTS = ResourceLocation.of("minecraft:enchantments")
        private val MAP_ID = ResourceLocation.of("minecraft:map_id")
        private val MAP_POST_PROCESSING = ResourceLocation.of("minecraft:map_post_processing")
    }
}
