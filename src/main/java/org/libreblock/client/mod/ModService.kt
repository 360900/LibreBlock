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

package org.libreblock.client.mod

import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.modding.loader.ModList
import org.libreblock.modding.loader.ModLoader
import org.libreblock.modding.loader.mod.LibreBlockMod

object ModService {

    fun installed(mods: ModList = ModLoader.mods): List<LibreBlockMod> {
        return mods.mods.values.sortedBy { it.manifest?.name?.lowercase() ?: it.source.toString() }
    }

    fun info(mod: LibreBlockMod): List<Pair<ResourceLocation, Any?>> {
        val manifest = mod.manifest ?: return emptyList()
        val result = mutableListOf<Pair<ResourceLocation, Any?>>()
        result += libreblock("mod.name") to manifest.name
        result += libreblock("mod.version") to manifest.version
        result += libreblock("mod.authors") to manifest.authors?.joinToString()
        result += libreblock("mod.description") to manifest.description
        result += libreblock("mod.website") to manifest.website
        result += libreblock("mod.main") to manifest.main
        result += libreblock("mod.source") to mod.source
        result += libreblock("mod.phase") to mod.phase.name
        result += libreblock("mod.load.phases") to manifest.load?.phases
        result += libreblock("mod.load.depends") to manifest.packages?.depends?.takeIf { it.isNotEmpty() }
        result += libreblock("mod.load.provides") to manifest.packages?.provides?.takeIf { it.isNotEmpty() }
        return result
    }
}
