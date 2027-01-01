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

package org.libreblock.singleplayer.runtime

import org.libreblock.data.language.OwnText
import org.libreblock.singleplayer.runtime.RuntimeTasks.async
import org.libreblock.singleplayer.runtime.RuntimeTasks.await
import java.net.URI

class RuntimeResolver(
    private val http: RuntimeHttp = RuntimeHttp(),
    private val projects: List<String> = MODS,
    private val versionManifest: String = GameServerSource.MANIFEST,
    private val fabricMeta: String = FabricSource.META,
    private val modrinth: String = ModrinthSource.API,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    /** The server, Fabric and mod sources are asked at once. */
    fun resolve(gameVersion: String): RuntimeManifest {
        val release = async {
            val version = GameServerSource.version(http.text(URI.create(versionManifest)), gameVersion)
            GameServerSource.release(http.text(URI.create(version.url), version.hash))
        }
        val fabric = async {
            val loader = FabricSource.newestLoader(http.text(FabricSource.loaders(fabricMeta, gameVersion)))
                ?: throw RuntimeDownloadException(OwnText("singleplayer.error.metadata.no_loader", gameVersion))
            FabricSource.profile(http.text(FabricSource.profile(fabricMeta, gameVersion, loader)), loader)
        }
        val resolved = async { mods(gameVersion, projects) }
        RuntimeTasks.settle(listOf(release, fabric, resolved))
        val server = release.await()
        val profile = fabric.await()
        val (mods, missing) = resolved.await()

        return RuntimeManifest(
            gameVersion = gameVersion,
            java = server.java,
            server = server.server,
            fabric = profile,
            mods = mods,
            missing = missing,
            checked = clock(),
        )
    }

    /** The newest release of each project with its required dependencies, and the projects that have none for [gameVersion]. */
    fun mods(gameVersion: String, projects: List<String>, known: Collection<RuntimeManifest.Mod> = emptyList()): Pair<List<RuntimeManifest.Mod>, List<String>> {
        val mods = LinkedHashMap<String, RuntimeManifest.Mod>()
        known.forEach { mods[it.id] = it }
        val missing = mutableListOf<String>()
        for (project in projects) {
            val root = ModrinthSource.select(http.text(ModrinthSource.versions(modrinth, project, gameVersion)), gameVersion)
            val closure = root?.let { closure(it, gameVersion) }
            if (closure == null) {
                missing += project
                continue
            }
            for ((index, mod) in closure.withIndex()) {
                mods.getOrPut(mod.project) { RuntimeManifest.Mod(if (index == 0) project else mod.project, mod.number, mod.file, mod.project) }
            }
        }
        return mods.values.toList() to missing
    }

    private fun closure(root: ModrinthVersion, game: String): List<ModrinthVersion>? {
        val result = LinkedHashMap<String, ModrinthVersion>()
        val queue = ArrayDeque(listOf(root))
        while (queue.isNotEmpty()) {
            val version = queue.removeFirst()
            if (result.putIfAbsent(version.project, version) != null) continue
            for (dependency in version.dependencies) {
                if (dependency.project != null && dependency.project in result) continue
                queue += dependency(dependency, game) ?: return null
            }
        }
        return result.values.toList()
    }

    private fun dependency(dependency: ModrinthVersion.Dependency, game: String): ModrinthVersion? = when {
        dependency.version != null -> ModrinthSource.parse(http.text(ModrinthSource.version(modrinth, dependency.version)))
        dependency.project != null -> ModrinthSource.select(http.text(ModrinthSource.versions(modrinth, dependency.project, game)), game)
        else -> null
    }

    companion object {
        val MODS = listOf("lithium", "ferrite-core")
    }
}
