/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.assets.pack

import java.util.Locale

/** The options lists: [selected] (R) and accepted [incompatible] ids (I) */
class PackOptions(val selected: MutableList<String> = mutableListOf(), val incompatible: MutableList<String> = mutableListOf()) {

    /** Startup: cleans both lists and selects the resulting packs; [missing] gets each selected id no pack has */
    fun apply(repository: PackRepository, missing: (String) -> Unit = {}) {
        val ids = ArrayList<String>()
        for (entry in selected.toList()) {
            val pack = repository[entry] ?: if (!entry.startsWith(PackSources.FOLDER_PREFIX)) repository[PackSources.FOLDER_PREFIX + entry] else null
            val compatible = pack?.compatibility?.compatible == true
            when {
                pack == null -> {
                    selected.remove(entry)
                    missing(entry)
                }
                !compatible && entry !in incompatible -> selected.remove(entry)
                compatible && entry in incompatible -> incompatible.remove(entry)
                else -> ids += pack.id
            }
        }
        repository.select(ids)
    }

    /** Rewrites both lists from the selection; returns whether [selected] changed */
    fun commit(repository: PackRepository): Boolean {
        val packs = repository.selected.filter { !it.fixed }
        val ids = repository.optionIds
        val changed = ids != selected
        selected.clear()
        selected += ids
        incompatible.clear()
        incompatible += packs.filter { !it.compatibility.compatible }.map { it.id }
        return changed
    }

    /** High contrast toggle: true when the selection changed and [selected] with it (a reload is due) */
    fun setHighContrast(repository: PackRepository, enabled: Boolean): Boolean {
        val changed = if (enabled) repository.addTop(PackSources.HIGH_CONTRAST) else repository.remove(PackSources.HIGH_CONTRAST)
        return changed && commit(repository)
    }
}

/** The two unfiltered columns of the pack screen (spec ui/pack-selection statements 17, 21, 22 and 37) */
class PackSelectionModel(private val repository: PackRepository) {
    /** Top first */
    val selected: MutableList<Pack> = repository.selected.asReversed().toMutableList()
    val available: MutableList<Pack> = repository.available.values.filter { it !in selected }.toMutableList()

    /** The selected column, bottom first, becomes the repository selection */
    fun apply() = repository.select(selected.asReversed().map { it.id })

    private fun column(pack: Pack) = if (pack in selected) selected else available

    fun select(pack: Pack) {
        available.remove(pack)
        if (pack in selected) return
        var index = 0
        while (index < selected.size && selected[index].fixed && selected[index].position == PackPosition.TOP) index++
        selected.add(index, pack)
        apply()
    }

    fun canUnselect(pack: Pack) = pack in selected && !pack.required

    fun unselect(pack: Pack) {
        if (!canUnselect(pack)) return
        selected.remove(pack)
        available.add(0, pack)
        apply()
    }

    /** The pack's own fixed flag is not tested */
    fun canMoveUp(pack: Pack): Boolean {
        val column = column(pack)
        val index = column.indexOf(pack)
        return index > 0 && !column[index - 1].fixed
    }

    fun canMoveDown(pack: Pack): Boolean {
        val column = column(pack)
        val index = column.indexOf(pack)
        return index >= 0 && index < column.lastIndex && !column[index + 1].fixed
    }

    fun move(pack: Pack, up: Boolean) {
        if (if (up) !canMoveUp(pack) else !canMoveDown(pack)) return
        val column = column(pack)
        val index = column.indexOf(pack)
        val target = if (up) index - 1 else index + 1
        column[index] = column[target]
        column[target] = pack
        if (column === selected) apply()
    }

    /** Fixed and required entries (server and world packs) expose no controls */
    fun interactive(pack: Pack) = !(pack.fixed && pack.required)

    /** Rereads the folder: selected rows keep their earlier pack data, the available column takes the newly read packs */
    fun refresh() {
        repository.refresh()
        val packs = repository.available.values
        selected.retainAll { old -> packs.any { same(it, old) } }
        available.clear()
        available += packs.filter { pack -> selected.none { same(it, pack) } }
    }

    companion object {

        fun same(a: Pack, b: Pack) = a.id == b.id && a.title == b.title && a.source == b.source && a.known == b.known

        /** The search filter over a pack's id, title and undecorated description as plain texts */
        fun matches(search: String, id: String, title: String, description: String): Boolean {
            if (search.isBlank()) return true
            val needle = search.lowercase(Locale.ROOT)
            return needle in id.lowercase(Locale.ROOT) || needle in title.lowercase(Locale.ROOT) || needle in description.lowercase(Locale.ROOT)
        }
    }
}
