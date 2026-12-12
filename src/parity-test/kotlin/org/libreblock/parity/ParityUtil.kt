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

package org.libreblock.parity

import de.bixilon.kutil.file.PathUtil.div
import java.nio.file.Files
import java.nio.file.Path
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.vanilla.VanillaRelease
import org.libreblock.terminal.RunConfiguration

object ParityUtil {
    /** Newest version the client supports natively. */
    const val VERSION = "1.20.4"

    /** Server jars, generated data and the client's runtime downloads, kept outside the repository. */
    val CACHE: Path = RunConfiguration.xdg("XDG_CACHE_HOME", ".cache") / "libreblock" / "parity"

    fun release(name: String = VERSION) = VanillaRelease(name, CACHE / name)

    fun reports(name: String = VERSION) = VanillaReports(release(name).data)

    fun await(timeout: Long, message: () -> String, condition: () -> Boolean) {
        val end = System.nanoTime() + timeout * 1_000_000
        while (!condition()) {
            if (System.nanoTime() > end) throw AssertionError("Timed out after ${timeout}ms: ${message()}")
            Thread.sleep(50)
        }
    }

    /** Vanilla block state syntax, e.g. `minecraft:oak_stairs[facing=east,half=top]`. */
    fun format(id: String, properties: Map<String, String>) = if (properties.isEmpty()) id else properties.toSortedMap().entries.joinToString(",", "$id[", "]")

    /** Client state in vanilla syntax: each value named by the vanilla value that the client parses to it, `<value>` if none does. */
    fun BlockState?.format(blocks: Map<String, VanillaReports.Block>): String {
        if (this == null) return "minecraft:air"
        val id = block.identifier.toString()
        return format(id, vanillaProperties(blocks[id]))
    }

    fun BlockState.vanillaProperties(block: VanillaReports.Block?) = properties.entries.associate { (property, value) ->
        property.name to (block?.properties?.get(property.name)?.firstOrNull { runCatching { property.parse(it) }.getOrNull() == value } ?: "<$value>")
    }

    fun Path.deleteRecursively() {
        if (!Files.exists(this)) return
        Files.walk(this).use { it.sorted(Comparator.reverseOrder()).forEach(Files::delete) }
    }
}
