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

package org.libreblock.assets

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import java.io.FileNotFoundException
import java.io.InputStream

/**
 * The integrated sign and bed block models sample the entity textures of versions that drew signs and beds as block entities.
 * 26.4 ships its own sign and bed block models with textures under textures/block/, so they apply only while [vanilla] has the old textures.
 */
class LegacyOverrideAssets(private val override: AssetsManager, private val vanilla: AssetsManager) : AssetsManager by override {
    private var checked: Boolean? = null

    /** Decided once the vanilla assets are loaded; until then the override applies, as before. */
    private val enabled: Boolean
        get() {
            checked?.let { return it }
            if (!vanilla.loaded) return true
            return (LEGACY in vanilla).also { checked = it }
        }

    override fun getOrNull(path: ResourceLocation) = if (enabled) override.getOrNull(path) else null

    override fun get(path: ResourceLocation) = getOrNull(path) ?: throw FileNotFoundException("Can not find asset $path")

    override fun getAll(path: ResourceLocation, list: MutableList<InputStream>) {
        if (enabled) override.getAll(path, list)
    }

    override fun packs() = listOf(this)

    override fun list(directory: String) = if (enabled) override.list(directory) else emptyList()

    override fun getAssetsManager(path: ResourceLocation) = if (enabled) override.getAssetsManager(path) else null
    override val namespaces: Set<String> get() = if (enabled) override.namespaces else emptySet()

    override fun listAssets(prefix: String, suffix: String) = if (enabled) override.listAssets(prefix, suffix) else emptySet()

    override fun layers() = if (enabled) override.layers() else emptyList()

    override fun <T> useLayers(action: (List<AssetsManager>) -> T): T = if (enabled) override.useLayers(action) else action(emptyList())

    private companion object {
        val LEGACY = minecraft("textures/entity/signs/oak.png")
    }
}
