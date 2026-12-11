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

/** The options lists: [selected] (R) and accepted [incompatible] ids (I) */
class PackOptions(val selected: MutableList<String> = mutableListOf(), val incompatible: MutableList<String> = mutableListOf()) {

    /** Startup: cleans both lists and selects the resulting packs */
    fun apply(repository: PackRepository) {
        val ids = ArrayList<String>()
        for (entry in selected.toList()) {
            val pack = repository[entry] ?: if (!entry.startsWith(PackSources.FOLDER_PREFIX)) repository[PackSources.FOLDER_PREFIX + entry] else null
            val compatible = pack?.compatibility?.compatible == true
            when {
                pack == null -> selected.remove(entry)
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
        val ids = packs.map { it.id }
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

/** The two columns of the pack screen */
class PackSelectionModel(private val repository: PackRepository) {
    /** Top first */
    val selected: MutableList<Pack> = repository.selected.asReversed().toMutableList()
    val available: MutableList<Pack> = repository.available.values.filter { it !in selected }.toMutableList()

    private fun apply() = repository.select(selected.asReversed().map { it.id })

    fun select(pack: Pack) {
        if (pack in selected || !available.remove(pack)) return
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

    fun canMoveUp(pack: Pack): Boolean {
        val index = selected.indexOf(pack)
        return index > 0 && !selected[index - 1].fixed && !pack.fixed
    }

    fun canMoveDown(pack: Pack): Boolean {
        val index = selected.indexOf(pack)
        return index >= 0 && index < selected.lastIndex && !selected[index + 1].fixed && !pack.fixed
    }

    fun move(pack: Pack, up: Boolean) {
        if (if (up) !canMoveUp(pack) else !canMoveDown(pack)) return
        val index = selected.indexOf(pack)
        val target = if (up) index - 1 else index + 1
        selected[index] = selected[target]
        selected[target] = pack
        apply()
    }

    /** Fixed and required entries (server and world packs) expose no controls */
    fun interactive(pack: Pack) = !(pack.fixed && pack.required)

    val canFinish get() = selected.isNotEmpty()
}
