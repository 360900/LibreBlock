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

import org.libreblock.data.container.Container
import java.util.EnumMap
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * The known-recipe store of one login (spec ui/recipe-book, rules 1 to 10).
 *
 * The store is a [java.util.HashMap] keyed by display id, whose iteration order is the one rule 9 describes.
 */
class ClientRecipeBook {
    private val entries = java.util.HashMap<Int, RecipeBookEntry>()
    private val highlighted = HashSet<Int>()
    private val open = BooleanArray(RecipeBookTypes.entries.size)
    private val filtering = BooleanArray(RecipeBookTypes.entries.size)

    /** Collections per category in rule 8 order; replaced by every refresh. */
    @Volatile
    var collections: Map<RecipeBookCategories, List<RecipeCollection>> = emptyMap()
        private set

    /** The last place-ghost-recipe reply (rules 38 to 40). */
    @Volatile
    var ghost: GhostRecipe? = null

    /** The menu of the recipe-book screen that is the current screen, if any. */
    @Volatile
    var screen: Container? = null

    /** Entries flagged for the recipe toast, waiting for the toast layer (rule 31). */
    val toasts = ConcurrentLinkedQueue<RecipeBookEntry>()

    /** Grows on every refresh (rule 5). */
    @Volatile
    var revision = 0
        private set

    val ids: List<Int> get() = synchronized(this) { entries.keys.toList() }

    operator fun get(id: Int) = synchronized(this) { entries[id] }

    fun isOpen(type: RecipeBookTypes) = open[type.ordinal]
    fun isFiltering(type: RecipeBookTypes) = filtering[type.ordinal]

    fun setOpen(type: RecipeBookTypes, open: Boolean) {
        this.open[type.ordinal] = open
    }

    fun setFiltering(type: RecipeBookTypes, filtering: Boolean) {
        this.filtering[type.ordinal] = filtering
    }

    fun isHighlighted(id: Int) = synchronized(this) { id in highlighted }

    /** Removes the highlight and returns whether there was one (rule 26). */
    fun unhighlight(id: Int) = synchronized(this) { highlighted.remove(id) }

    /** Recipe book settings: open and filtering per book type, in type order (rule 2). */
    fun settings(values: BooleanArray) {
        for (type in RecipeBookTypes.entries) {
            open[type.ordinal] = values[type.ordinal * 2]
            filtering[type.ordinal] = values[type.ordinal * 2 + 1]
        }
        refresh()
    }

    /** Recipe book add (rule 3); returns the entries flagged for the recipe toast, in packet order. */
    fun add(added: List<Pair<RecipeBookEntry, Int>>, replace: Boolean): List<RecipeBookEntry> {
        val notify = ArrayList<RecipeBookEntry>()
        synchronized(this) {
            if (replace) {
                entries.clear()
                highlighted.clear()
            }
            for ((entry, flags) in added) {
                entries[entry.id] = entry
                if (flags and FLAG_HIGHLIGHT != 0) highlighted += entry.id
                if (flags and FLAG_NOTIFICATION != 0) notify += entry
            }
        }
        toasts += notify
        refresh()
        return notify
    }

    /** Recipe book remove (rule 4). */
    fun remove(ids: Collection<Int>) {
        synchronized(this) {
            for (id in ids) {
                entries -= id
                highlighted -= id
            }
        }
        refresh()
    }

    fun refresh() {
        val collections = EnumMap<RecipeBookCategories, MutableList<RecipeCollection>>(RecipeBookCategories::class.java)
        synchronized(this) {
            val grouped = LinkedHashMap<Any, MutableList<RecipeBookEntry>>()
            for (entry in entries.values) {
                val category = entry.category ?: continue
                val key: Any = if (entry.group == null) entry else Pair(category, entry.group)
                grouped.getOrPut(key) { ArrayList() } += entry
            }
            for (group in grouped.values) {
                collections.getOrPut(group.first().category!!) { ArrayList() } += RecipeCollection(group)
            }
        }
        this.collections = collections
        revision++
    }

    /** The collections of one tab: a category, or the all tab of [type] when [category] is null (rule 10). */
    fun collections(type: RecipeBookTypes, category: RecipeBookCategories?): List<RecipeCollection> {
        val collections = this.collections
        if (category != null) return collections[category] ?: emptyList()
        return type.categories.flatMap { collections[it] ?: emptyList() }
    }

    /** Every collection of the store, all categories (rule 23). */
    val all: List<RecipeCollection> get() = collections.values.flatten()

    companion object {
        const val FLAG_NOTIFICATION = 1
        const val FLAG_HIGHLIGHT = 2
    }
}
