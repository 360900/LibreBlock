/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.modding.loader

import org.libreblock.modding.loader.error.NoManifestError
import org.libreblock.modding.loader.mod.LibreBlockMod
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class ModList(
    val mods: MutableMap<String, LibreBlockMod> = mutableMapOf(),
    val virtual: MutableMap<String, LibreBlockMod> = mutableMapOf(),
) : Iterable<LibreBlockMod> {

    inline operator fun minusAssign(mods: Collection<LibreBlockMod>) = remove(mods)
    inline operator fun minusAssign(mod: LibreBlockMod) = remove(mod)

    fun remove(mods: Collection<LibreBlockMod>) {
        for (mod in mods) {
            remove(mod)
        }
    }

    @Synchronized
    fun remove(mod: LibreBlockMod) {
        val manifest = mod.manifest ?: throw NoManifestError(mod.source)
        this.mods -= manifest.name
        this.virtual -= manifest.name

        manifest.packages?.provides?.let { this.virtual -= it }

        try {
            mod.unload()
        } catch (error: Throwable) {
            error.printStackTrace()
        }
    }

    inline operator fun plusAssign(mod: LibreBlockMod) = add(mod)

    @Synchronized
    fun add(mod: LibreBlockMod) {
        val manifest = mod.manifest ?: throw NoManifestError(mod.source)

        this.mods[manifest.name] = mod
        this.virtual[manifest.name] = mod

        manifest.packages?.provides?.let {
            for (name in it) {
                this.virtual[name] = mod
            }
        }
    }

    operator fun contains(name: String): Boolean = get(name) != null

    @Synchronized
    operator fun get(name: String): LibreBlockMod? {
        return mods[name] ?: virtual[name]
    }

    @Synchronized
    operator fun plusAssign(list: ModList) {
        this.mods += list.mods
        this.virtual += list.virtual
    }

    @Synchronized
    fun clear() {
        this.mods.clear()
        this.virtual.clear()
    }

    /** The order to load in: each mod after those it needs or wants first, otherwise as added. Mods that wait for each other have no such order: [circle] gets them, and one of them loads too early. */
    fun sorted(circle: (List<LibreBlockMod>) -> Unit = ::warn): List<LibreBlockMod> {
        val result: LinkedHashSet<LibreBlockMod> = linkedSetOf()
        val visited: MutableSet<LibreBlockMod> = mutableSetOf()
        val path: MutableList<LibreBlockMod> = mutableListOf()
        fun visit(mod: LibreBlockMod) {
            if (!visited.add(mod)) {
                val start = path.indexOf(mod)
                if (start >= 0) circle(path.subList(start, path.size).toList())
                return
            }
            path += mod
            for (other in mods.values) if (mod.loadsAfter(other)) visit(other)
            path.removeLast()
            result += mod
        }
        for (mod in mods.values) visit(mod)
        return result.toList()
    }

    private fun warn(circle: List<LibreBlockMod>) {
        Log.log(LogMessageType.MOD_LOADING, LogLevels.WARN) { "Mods that depend on each other can not all load after what they need: ${(circle + circle.first()).joinToString(" -> ") { it.manifest!!.name }}" }
    }

    override fun iterator(): Iterator<LibreBlockMod> {
        return mods.values.iterator()
    }
}
