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

    override fun iterator(): Iterator<LibreBlockMod> {
        return mods.values.iterator()
    }
}
