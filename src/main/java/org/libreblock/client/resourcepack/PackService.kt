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

package org.libreblock.client.resourcepack

import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.config.profile.profiles.resources.assets.packs.ResourcePack
import org.libreblock.config.profile.profiles.resources.assets.packs.ResourcePackType
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.system.SystemUtil
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.div

object PackService {
    var folder: Path = RunConfiguration.home / "resourcepacks"

    data class Pack(
        val resourcePack: ResourcePack?,
        val name: String,
    ) {
        val builtIn get() = resourcePack == null
    }

    private val DEFAULT = Pack(null, "")

    /** Selected packs, highest priority first */
    fun selected(profile: ResourcesProfile): List<Pack> {
        val packs = profile.assets.resourcePacks.asReversed().map { Pack(it, name(it.path)) }
        if (!profile.assets.defaultResourcePack) return packs
        return packs + DEFAULT
    }

    fun available(profile: ResourcesProfile): List<Pack> {
        val chosen = profile.assets.resourcePacks.mapTo(mutableSetOf()) { key(it) }
        val packs = mutableListOf<Pack>()
        if (!profile.assets.defaultResourcePack) packs += DEFAULT
        for ((type, path) in scan()) {
            val pack = ResourcePack(type, path.toString())
            if (chosen.add(key(pack))) packs += Pack(pack, name(path.toString()))
        }
        return packs
    }

    fun select(profile: ResourcesProfile, pack: Pack) {
        if (pack.builtIn) {
            profile.assets.defaultResourcePack = true
            return
        }
        profile.assets.resourcePacks += pack.resourcePack!!
    }

    fun unselect(profile: ResourcesProfile, pack: Pack) {
        if (pack.builtIn) {
            profile.assets.defaultResourcePack = false
            return
        }
        profile.assets.resourcePacks.removeIf { same(it, pack.resourcePack!!) }
    }

    /** Moves a pack towards the front of the selected list (higher priority) or back */
    fun move(profile: ResourcesProfile, pack: Pack, up: Boolean) {
        if (pack.builtIn) return
        val packs = profile.assets.resourcePacks
        val index = packs.indexOfFirst { same(it, pack.resourcePack!!) }
        val target = if (up) index + 1 else index - 1
        if (index < 0 || target !in packs.indices) return
        val other = packs[target]
        packs[target] = packs[index]
        packs[index] = other
    }

    fun openFolder() {
        Files.createDirectories(folder)
        SystemUtil.api?.openFile(folder.toFile())
    }

    private fun scan(): List<Pair<ResourcePackType, Path>> {
        if (!Files.isDirectory(folder)) return emptyList()
        val packs = mutableListOf<Pair<ResourcePackType, Path>>()
        Files.newDirectoryStream(folder).use { stream ->
            for (path in stream) {
                when {
                    Files.isDirectory(path) && Files.isRegularFile(path / "pack.mcmeta") -> packs += Pair(ResourcePackType.DIRECTORY, path)
                    Files.isRegularFile(path) && path.fileName.toString().endsWith(".zip", ignoreCase = true) -> packs += Pair(ResourcePackType.ZIP, path)
                }
            }
        }
        return packs.sortedBy { it.second.fileName.toString().lowercase() }
    }

    private fun name(path: String): String {
        val name = Path.of(path).fileName?.toString() ?: return path
        return if (name.endsWith(".zip", ignoreCase = true)) name.dropLast(4) else name
    }

    private fun key(pack: ResourcePack): String = "${pack.type}:${Path.of(pack.path).toAbsolutePath().normalize()}"

    private fun same(first: ResourcePack, second: ResourcePack): Boolean = first.type == second.type && key(first) == key(second)
}
