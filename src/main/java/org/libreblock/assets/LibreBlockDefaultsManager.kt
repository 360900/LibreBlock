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

package org.libreblock.assets

import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import java.io.FileNotFoundException
import java.io.InputStream

class LibreBlockDefaultsManager(private val assets: AssetsManager) : AssetsManager {
    override val loaded: Boolean get() = assets.loaded

    private fun ResourceLocation.isDefault() = namespace == Namespaces.MINECRAFT && (
        path.startsWith("lang/") ||
            path == "font/default.json" ||
            path.startsWith("textures/font/galmuri7")
        )

    override fun get(path: ResourceLocation): InputStream {
        return getOrNull(path) ?: throw FileNotFoundException("Can not find asset $path")
    }

    override fun getOrNull(path: ResourceLocation): InputStream? {
        return if (path.isDefault()) assets.getOrNull(path) else null
    }

    override fun getAll(path: ResourceLocation, list: MutableList<InputStream>) {
        if (path.isDefault()) assets.getAll(path, list)
    }

    override fun load(latch: AbstractLatch?) = Unit
    override fun unload() = Unit

    override fun getAssetsManager(path: ResourceLocation): AssetsManager? {
        return if (path.isDefault() && assets.getAssetsManager(path) != null) this else null
    }
}
