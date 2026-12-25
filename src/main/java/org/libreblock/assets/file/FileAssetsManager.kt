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

package org.libreblock.assets.file

import org.libreblock.assets.AssetsManager
import org.libreblock.assets.pack.ListedPaths
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.data.registries.identified.ResourceLocation
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.InputStream

abstract class FileAssetsManager(private val canUnload: Boolean = true, name: String = "assets") : AssetsManager {
    private val listed = ListedPaths(name)
    @Volatile
    override var loaded: Boolean = false
        @Deprecated("?") set
    override var image: ByteArray? = null
        protected set
    override var properties: AssetsManagerProperties? = null
        protected set
    protected val assets: MutableMap<ResourceLocation, ByteArray> = mutableMapOf()
    override val namespaces: Set<String> get() = assets.keys.mapTo(HashSet()) { it.namespace }


    override fun get(path: ResourceLocation): InputStream {
        return ByteArrayInputStream(assets[path] ?: throw FileNotFoundException("Can not find asset $path"))
    }

    override fun getOrNull(path: ResourceLocation): InputStream? {
        return ByteArrayInputStream(assets[path] ?: return null)
    }

    override fun list(directory: String) = assets.keys.filter { it.path.startsWith("$directory/") && listed.valid(it.path) }

    @Synchronized
    override fun unload() {
        if (!canUnload) {
            return
        }
        assets.clear()
        loaded = false
    }

    override fun listAssets(prefix: String, suffix: String): Set<ResourceLocation> {
        return assets.keys.filterTo(linkedSetOf()) { it.path.startsWith(prefix) && it.path.endsWith(suffix) && listed.valid(it.path) }
    }
}
