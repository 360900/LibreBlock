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

package org.libreblock.data.container.creative

import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.via.OlderContent
import org.libreblock.tags.TagManager

/** Inputs of a content build (ui/creative-inventory rules 5 and 11); registries compare by identity and revision. */
class CreativeParameters(
    val features: Set<ResourceLocation>,
    val hasPermissions: Boolean,
    val registries: Registries,
    val tags: TagManager = TagManager(),
    /** The server's; an older release lacks items of this one. */
    val protocol: Int = ProtocolDefinition.PROTOCOL_VERSION,
) {
    private val revision = registries.revision

    fun matches(other: CreativeParameters?) = other != null && other.features == features && other.hasPermissions == hasPermissions && other.protocol == protocol && other.registries === registries && other.revision == revision
}

/** Two stacks are the same entry when item and components are equal (rule 6). */
data class CreativeEntry(val item: Item, val components: ItemComponents) {
    constructor(stack: ItemStack) : this(stack.item, stack.components)
}

enum class CreativeVisibility { BOTH, PARENT, SEARCH }

class CreativeTabContents(
    val items: List<ItemStack>,
    val search: List<ItemStack>,
) {
    val searchEntries: Set<CreativeEntry> = search.mapTo(HashSet()) { CreativeEntry(it) }

    operator fun contains(stack: ItemStack) = CreativeEntry(stack) in searchEntries

    companion object {
        val EMPTY = CreativeTabContents(emptyList(), emptyList())
    }
}

/** One tab's output while building (rules 6 to 9). */
class CreativeTabOutput(val parameters: CreativeParameters) {
    val registries get() = parameters.registries
    private val items = LinkedHashMap<CreativeEntry, ItemStack>()
    private val search = LinkedHashMap<CreativeEntry, ItemStack>()

    fun accept(stack: ItemStack, visibility: CreativeVisibility = CreativeVisibility.BOTH) {
        check(stack.count == 1) { "Creative stack count must be 1: $stack" }
        val entry = CreativeEntry(stack)
        check(visibility == CreativeVisibility.SEARCH || entry !in items) { "Duplicate creative stack: $stack" }
        if (!enabled(stack)) return
        if (visibility != CreativeVisibility.SEARCH) items.putIfAbsent(entry, stack)
        if (visibility != CreativeVisibility.PARENT) search.putIfAbsent(entry, stack)
    }

    /** In 26.4 every item requires only `minecraft:vanilla`. An older server would take another item in its place, or throw the player out. */
    private fun enabled(stack: ItemStack) = VANILLA in parameters.features && OlderContent.offers(parameters.protocol, stack, registries, parameters.features)

    fun item(id: String) = registries.item[minecraft(id)]

    /** Listed ids missing from the item registry. */
    val missing: MutableList<String> = mutableListOf()

    /** A registry the build needs is absent, a packet handling error. */
    var error: IllegalStateException? = null

    fun accept(id: String, components: Map<ResourceLocation, Any?> = emptyMap(), visibility: CreativeVisibility = CreativeVisibility.BOTH) {
        val item = item(id) ?: run { missing += id; return }
        accept(ItemStack(item, components = if (components.isEmpty()) ItemComponents.EMPTY else ItemComponents(components)), visibility)
    }

    operator fun String.unaryPlus() = accept(this)

    operator fun Iterable<String>.unaryPlus() = forEach { accept(it) }

    fun build() = CreativeTabContents(items.values.toList(), search.values.toList())

    companion object {
        val VANILLA = minecraft("vanilla")
    }
}

/** Every tab's contents for one set of parameters (rule 10). */
class CreativeContents(val parameters: CreativeParameters) {
    val tabs: Map<CreativeTabs, CreativeTabContents>
    var error: IllegalStateException? = null
        private set

    init {
        val tabs = LinkedHashMap<CreativeTabs, CreativeTabContents>()
        for (tab in CreativeTabs.entries) {
            if (tab.type != CreativeTabs.Types.CATEGORY) continue
            val output = CreativeTabOutput(parameters).apply { CreativeTabItems.fill(tab, this) }
            error = error ?: output.error
            tabs[tab] = output.build()
        }
        tabs[CreativeTabs.HOTBAR] = CreativeTabContents.EMPTY
        val search = LinkedHashMap<CreativeEntry, ItemStack>()
        for (contents in tabs.values) {
            for (stack in contents.search) search.putIfAbsent(CreativeEntry(stack), stack)
        }
        val all = search.values.toList()
        tabs[CreativeTabs.SEARCH] = CreativeTabContents(all, all)
        tabs[CreativeTabs.INVENTORY] = CreativeTabContents.EMPTY
        this.tabs = tabs
    }

    operator fun get(tab: CreativeTabs) = tabs[tab] ?: CreativeTabContents.EMPTY

    /** A category tab is shown only when its contents are non-empty (rule 4). */
    fun isShown(tab: CreativeTabs) = tab.type != CreativeTabs.Types.CATEGORY || this[tab].items.isNotEmpty()

    val shown get() = CreativeTabs.entries.filter { isShown(it) }
}
