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

package org.libreblock.assets.pack.server

import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackPosition
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSourceProvider
import org.libreblock.assets.pack.PackText
import org.libreblock.assets.pack.PackSources

/** Offers the packs activated by the server pack manager */
class ServerPackSource(var serial: Int = 0) : PackSourceProvider {
    var world = false

    @Volatile
    var packs: List<Pack> = emptyList()

    override fun discover(consumer: (Pack) -> Unit) = packs.forEach(consumer)

    /** Walks [load] last to first, giving each pack the next serial; null if any metadata can not be read */
    @Synchronized
    fun build(load: List<ServerPackEntry>): List<Pack>? {
        val result = ArrayList<Pack>()
        var failed = false
        for (entry in load.asReversed()) {
            val id = PackSources.serverId(serial++, entry.id)
            val path = entry.path
            val pack = path?.let { PackSources.filePack(id, PackText("resourcePack.server.name"), it, if (world) PackSource.WORLD else PackSource.SERVER, true, PackPosition.TOP, true, null) }
            if (pack == null) failed = true else result += pack
        }
        return if (failed) null else result
    }
}

/** Activation through a client reload: [reload] must eventually report to the manager */
class ServerPackReloads(private val source: ServerPackSource, private val reload: () -> Unit) : ServerPackActivator {

    override fun activate(manager: ServerPackManager, load: List<ServerPackEntry>) {
        source.packs = source.build(load) ?: source.build(manager.activationFailed()) ?: emptyList()
    }

    override fun reload() = reload.invoke()

    override fun rebuild(load: List<ServerPackEntry>) {
        source.packs = source.build(load) ?: emptyList()
    }
}
