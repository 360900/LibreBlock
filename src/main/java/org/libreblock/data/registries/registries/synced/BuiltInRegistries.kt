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

package org.libreblock.data.registries.registries.synced

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.vanilla.VanillaRelease
import kotlin.io.path.div
import kotlin.io.path.exists

/** Identifiers of a release's built-in (static) registries, from its data generator's registry report. */
object BuiltInRegistries {
    private val CACHE = HashMap<String, Set<ResourceLocation>>()

    fun of(version: String): Set<ResourceLocation> = synchronized(CACHE) {
        CACHE.getOrPut(version) {
            val release = VanillaRelease(version)
            if (!(release.dir / "generated").exists()) return@getOrPut emptySet()
            release.data.registries.keys.mapTo(HashSet()) { ResourceLocation.of(it) }
        }
    }
}
