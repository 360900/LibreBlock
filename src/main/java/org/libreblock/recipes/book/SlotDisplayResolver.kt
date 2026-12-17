/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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
package org.libreblock.recipes.book

import org.libreblock.data.colors.DyeColors
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemDefaults
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.AnyFuelSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.CompositeSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.DyedSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.EmptySlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ItemSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ItemStackSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.OnlyWithComponentSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.SlotDisplay
import org.libreblock.protocol.protocol.buffers.play.SmithingTrimSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.TagSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.WithAnyPotionSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.WithRemainderSlotDisplay
import org.libreblock.tags.MinecraftTagTypes
import java.util.Random
import java.util.WeakHashMap

/** Resolves slot displays to stack lists (rule 30); a null element is an empty stack. */
class SlotDisplayResolver(val session: PlaySession) {
    fun resolve(display: SlotDisplay): List<ItemStack?> = when (display) {
        EmptySlotDisplay -> emptyList()
        AnyFuelSlotDisplay -> fuels()
        is WithAnyPotionSlotDisplay -> potions().flatMap { potion -> resolve(display.base).map { it?.with(POTION_CONTENTS, mapOf("potion" to potion)) } }
        is OnlyWithComponentSlotDisplay -> session.registries.dataComponentType.getOrNull(display.componentType).let { type -> resolve(display.base).filter { it != null && type != null && it.has(type) } }
        is ItemSlotDisplay -> listOf(stack(session.registries.item.getOrNull(display.item), 1, ItemComponents.EMPTY))
        is ItemStackSlotDisplay -> listOf(stack(session.registries.item.getOrNull(display.stack.item), display.stack.count, display.stack.components))
        is TagSlotDisplay -> items(display.tag).map { stack(it, 1, ItemComponents.EMPTY) }
        is DyedSlotDisplay -> dyed(display)
        is SmithingTrimSlotDisplay -> trims(display)
        is WithRemainderSlotDisplay -> resolve(display.ingredient)
        is CompositeSlotDisplay -> display.options.flatMap { resolve(it) }
    }

    fun first(display: SlotDisplay): ItemStack? = resolve(display).firstOrNull()

    fun items(set: Codecs.IdSet): List<Item?> {
        set.ids?.let { ids -> return ids.map { session.registries.item.getOrNull(it) } }
        val tag = set.tag ?: return emptyList()
        return session.tags[MinecraftTagTypes.ITEM]?.get(ResourceLocation.of(tag))?.map { it as Item } ?: emptyList()
    }

    private fun stack(item: Item?, count: Int, components: ItemComponents): ItemStack? {
        if (item == null) return null
        return ItemStackUtil.of(item, count, session, components)
    }

    private fun fuels(): List<ItemStack?> {
        val registry = session.registries.item
        val groups = ArrayList<Pair<Any?, MutableList<Item>>>()
        for (id in 0 until registry.size) {
            val item = registry.getOrNull(id) ?: continue
            val fuel = ItemDefaults.of(item, session.registries)[COOKING_FUEL] ?: continue
            val group = groups.firstOrNull { ItemDefaults.equals(it.first, fuel) }
            if (group != null) group.second += item else groups += Pair(fuel, arrayListOf(item))
        }
        return groups.flatMap { it.second }.map { stack(it, 1, ItemComponents.EMPTY) }
    }

    private fun potions(): List<Int> {
        val registry = session.registries.potion
        return (0 until registry.size).filter { registry.getOrNull(it) != null }
    }

    private fun dyed(display: DyedSlotDisplay): List<ItemStack?> {
        val dyes = resolve(display.dye)
        val targets = resolve(display.target)
        val result = ArrayList<ItemStack?>()
        if (dyes.isEmpty() || targets.isEmpty()) return result
        for (index in 0 until targets.size * dyes.size) {
            val target = targets[index % targets.size] ?: continue
            val color = dyeColor(dyes[index / targets.size])
            result += target.with(DYED_COLOR, color.rgb.rgb, 1)
            if (result.size >= LIMIT) break
        }
        return result
    }

    private fun dyeColor(stack: ItemStack?): DyeColors {
        return when (val raw = stack?.component(DYE)) {
            is Number -> DyeColors.VALUES.getOrNull(raw.toInt()) ?: DyeColors.WHITE
            is String -> DyeColors.VALUES.firstOrNull { it.name.equals(raw.removePrefix("minecraft:"), ignoreCase = true) } ?: DyeColors.WHITE
            else -> DyeColors.WHITE
        }
    }

    private fun trims(display: SmithingTrimSlotDisplay): List<ItemStack?> {
        val bases = resolve(display.base)
        val materials = resolve(display.material)
        val result = ArrayList<ItemStack?>()
        if (bases.isEmpty() || materials.isEmpty()) return result
        val random = Random(synchronized(SEEDS) { SEEDS.getOrPut(display) { Random().nextLong() } })
        for (attempt in 0 until 256) {
            val base = bases[random.nextInt(bases.size)]
            val material = materials[random.nextInt(materials.size)]
            val trim = material?.component(PROVIDES_TRIM_MATERIAL) ?: continue
            if (base == null) continue
            val value = mapOf("material" to trim, "pattern" to display.pattern)
            if (base.component(TRIM) == value) continue
            result += base.with(TRIM, value, 1)
            if (result.size >= LIMIT) break
        }
        return result
    }

    private fun ItemStack.component(type: ResourceLocation): Any? {
        if (type in components.removed) return null
        return components[type] ?: ItemDefaults.of(item, session.registries)[type]
    }

    private fun ItemStack.has(type: ResourceLocation) = component(type) != null || type in components.added

    private fun ItemStack.with(type: ResourceLocation, value: Any?, count: Int = this.count): ItemStack? {
        val added = LinkedHashMap(components.added)
        added[type] = value
        return stack(item, count, ItemComponents(added, components.removed - type))
    }

    companion object {
        const val LIMIT = 16
        private val SEEDS = WeakHashMap<SmithingTrimSlotDisplay, Long>()
        private val POTION_CONTENTS = minecraft("potion_contents")
        private val DYED_COLOR = minecraft("dyed_color")
        private val DYE = minecraft("dye")
        private val COOKING_FUEL = minecraft("cooking_fuel")
        private val TRIM = minecraft("trim")
        private val PROVIDES_TRIM_MATERIAL = minecraft("provides_trim_material")
    }
}
