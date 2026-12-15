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

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.MinecraftTagTypes
import java.util.Locale

/** The name and tag search trees of the search tab (ui/creative-inventory rules 31 to 37), with exact substring matching. */
class CreativeSearch {
    private class Tags(val members: Map<ResourceLocation, List<RegistryItem>>, val byItem: Map<RegistryItem, List<ResourceLocation>>)

    private class Index(val entries: List<ItemStack>, val names: List<List<String>>, val tags: Tags)

    /** A query result with the tag membership its tooltips show (rule 38). */
    internal class Result(val revision: Any, val entries: List<ItemStack>, val visible: Map<ResourceLocation, List<RegistryItem>> = emptyMap())

    /** Builds run on the thread that changed an input, serialized; queries read the last published index. */
    @Volatile
    private var index = Index(emptyList(), emptyList(), Tags(emptyMap(), emptyMap()))
    private var entries: List<ItemStack> = emptyList()

    /** Tags matched by the last `#` search (rule 35). */
    @Volatile
    internal var visible: Map<ResourceLocation, List<RegistryItem>> = emptyMap()
        private set
    val visibleTags get() = visible.keys

    /** Changes whenever a rebuild publishes. */
    internal val revision: Any get() = index

    @Synchronized
    fun rebuild(entries: List<ItemStack>, session: PlaySession) {
        this.entries = java.util.List.copyOf(entries)
        index = Index(this.entries, names(session), tags(session))
    }

    /** Rule 37: a language or pack reload rebuilds both trees. */
    @Synchronized
    fun reload(session: PlaySession) {
        index = Index(entries, names(session), tags(session))
    }

    /** Rule 37: after a tag update. */
    @Synchronized
    fun rebuildTags(session: PlaySession) {
        val old = index
        index = Index(old.entries, old.names, tags(session))
    }

    private fun names(session: PlaySession) = entries.map { stack -> CreativeTooltip.base(stack, session).map { it.message.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() } }

    private fun tags(session: PlaySession): Tags {
        val list = session.tags[MinecraftTagTypes.ITEM] ?: return Tags(emptyMap(), emptyMap())
        val members = list.identifiers.associateWith { list[it]!!.values.toList() }
        val byItem = HashMap<RegistryItem, MutableList<ResourceLocation>>()
        for ((tag, items) in members) for (item in items) byItem.getOrPut(item) { ArrayList() } += tag
        return Tags(members, byItem)
    }

    /** Rule 31: [text] is the search field text. */
    fun search(text: String, connected: Boolean = true) = query(text, connected).entries

    internal fun query(text: String, connected: Boolean = true): Result {
        val index = index
        val term = text.lowercase(Locale.ROOT)
        visible = emptyMap()
        if (term.isEmpty()) return Result(index, index.entries)
        if (!connected) return Result(index, emptyList())
        if (term.startsWith('#')) {
            val tag = term.substring(1)
            val visible = index.tags.members.filterKeys { matchesTags(tag, listOf(it)) }
            this.visible = visible
            return Result(index, index.entries.filter { matchesTags(tag, index.tags.byItem[it.item].orEmpty()) }, visible)
        }
        return Result(index, index.entries.filterIndexed { i, stack -> matchesName(term, stack.item.identifier, index.names[i]) })
    }

    companion object {

        private fun split(term: String): Pair<String, String> {
            val index = term.indexOf(':')
            return Pair(term.substring(0, index).trim(), term.substring(index + 1).trim())
        }

        /** Rule 33. */
        fun matchesName(term: String, id: ResourceLocation, lines: List<String>): Boolean {
            if (':' !in term) return lines.any { term in it }
            val (namespace, path) = split(term)
            return namespace in id.namespace && (path in id.path || lines.any { path in it })
        }

        /** Rule 34: the parts may match different tags. */
        fun matchesTags(term: String, tags: List<ResourceLocation>): Boolean {
            if (':' !in term) return tags.any { term in it.path }
            val (namespace, path) = split(term)
            return tags.any { namespace in it.namespace } && tags.any { path in it.path }
        }
    }
}
