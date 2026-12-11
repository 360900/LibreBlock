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
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.MinecraftTagTypes
import java.util.Locale

/** The name and tag search trees of the search tab (ui/creative-inventory rules 31 to 37), with exact substring matching. */
class CreativeSearch {
    private var entries: List<ItemStack> = emptyList()
    private var names: List<List<String>> = emptyList()
    private var tags: List<List<ResourceLocation>> = emptyList()
    private var itemTags: Set<ResourceLocation> = emptySet()
    private var session: PlaySession? = null
    private var language: Translator? = null

    /** Tags shown as tooltip lines, refilled by every `#` search (rule 35). */
    var visibleTags: Set<ResourceLocation> = emptySet()
        private set

    @Synchronized
    fun rebuild(entries: List<ItemStack>, session: PlaySession) {
        this.entries = entries
        rebuildNames(session)
        rebuildTags(session)
    }

    @Synchronized
    fun rebuildNames(session: PlaySession) {
        this.session = session
        language = session.language
        names = entries.map { stack -> CreativeTooltip.base(stack, session).map { it.message.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() } }
    }

    @Synchronized
    fun rebuildTags(session: PlaySession) {
        val list = session.tags[MinecraftTagTypes.ITEM]
        val identifiers = list?.identifiers ?: emptySet()
        itemTags = identifiers
        tags = entries.map { stack -> identifiers.filter { list!!.isIn(it, stack.item) } }
    }

    /** Rule 31: [text] is the search field text; names rebuild when the language was reloaded (rule 37). */
    @Synchronized
    fun search(text: String, connected: Boolean = true): List<ItemStack> {
        val term = text.lowercase(Locale.ROOT)
        visibleTags = emptySet()
        if (term.isEmpty()) return entries
        if (!connected) return emptyList()
        session?.let { if (it.language !== language) rebuildNames(it) }
        if (term.startsWith("#")) {
            val tag = term.substring(1)
            visibleTags = itemTags.filterTo(LinkedHashSet()) { matchesTags(tag, listOf(it)) }
            return entries.filterIndexed { index, _ -> matchesTags(tag, tags[index]) }
        }
        return entries.filterIndexed { index, stack -> matchesName(term, stack.item.identifier, names[index]) }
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
