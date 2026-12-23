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

package org.libreblock.assets.resource

import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.ResourceLocation
import java.io.FileNotFoundException
import java.io.InputStream

/**
 * The default pack without its fonts, which are integrated assets.
 * Published packs still carry sheets named like the game's with letters in other cells: the definitions of all packs are joined, so the game's one would cut ours with its own grid.
 */
class FontlessAssets(private val pack: AssetsManager) : AssetsManager by pack {
    private val ResourceLocation.isFont get() = DIRECTORIES.any { path.startsWith(it) }

    override fun getOrNull(path: ResourceLocation) = if (path.isFont) null else pack.getOrNull(path)

    override fun get(path: ResourceLocation) = getOrNull(path) ?: throw FileNotFoundException("Can not find asset $path")

    override fun getAllOrNull(path: ResourceLocation) = if (path.isFont) null else pack.getAllOrNull(path)

    override fun getAll(path: ResourceLocation) = getAllOrNull(path) ?: throw FileNotFoundException("Can not find any assets matching $path!")

    override fun getAll(path: ResourceLocation, list: MutableList<InputStream>) {
        if (!path.isFont) pack.getAll(path, list)
    }

    override fun getMetadataOrNull(path: ResourceLocation) = if (path.isFont) null else pack.getMetadataOrNull(path)

    override fun getAssetsManager(path: ResourceLocation) = if (path.isFont) null else pack.getAssetsManager(path)

    override fun contains(path: ResourceLocation) = !path.isFont && path in pack

    override fun packs() = listOf(this)

    override fun list(directory: String) = pack.list(directory).filter { !it.isFont }

    override fun listAssets(prefix: String, suffix: String) = pack.listAssets(prefix, suffix).filterTo(linkedSetOf()) { !it.isFont }

    override fun <T> useLayers(action: (List<AssetsManager>) -> T): T = action(listOf(this))

    private companion object {
        val DIRECTORIES = listOf("font/", "textures/font/")
    }
}
