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

import org.libreblock.data.container.stack.ItemStack
import java.util.IdentityHashMap
import java.util.Locale

/** The recipe search index (rule 23), with exact substring matching. */
class RecipeSearchIndex(collections: List<RecipeCollection>, results: (RecipeBookEntry) -> List<ItemStack?>, tooltip: (ItemStack) -> List<String>) {
    private val data = IdentityHashMap<RecipeCollection, Indexed>()

    init {
        for (collection in collections) {
            val lines = LinkedHashSet<String>()
            val ids = LinkedHashSet<Pair<String, String>>()
            for (entry in collection.entries) {
                for (stack in results(entry).filterNotNull()) {
                    for (line in tooltip(stack)) {
                        val clean = strip(line).trim().lowercase(Locale.ROOT)
                        if (clean.isNotEmpty()) lines += clean
                    }
                    val identifier = stack.item.identifier
                    ids += Pair(identifier.namespace.lowercase(Locale.ROOT), identifier.path.lowercase(Locale.ROOT))
                }
            }
            data[collection] = Indexed(lines, ids)
        }
    }

    fun matches(collection: RecipeCollection, text: String): Boolean {
        val indexed = data[collection] ?: return false
        val term = text.lowercase(Locale.ROOT)
        val colon = term.indexOf(':')
        if (colon < 0) return indexed.lines.any { term in it }
        val namespace = term.substring(0, colon).trim()
        val path = term.substring(colon + 1).trim()
        if (indexed.ids.none { namespace in it.first }) return false
        return indexed.ids.any { path in it.second } || indexed.lines.any { path in it }
    }

    private class Indexed(val lines: Set<String>, val ids: Set<Pair<String, String>>)

    companion object {
        private val FORMATTING = Regex("§.?")

        fun strip(line: String) = FORMATTING.replace(line, "")
    }
}
