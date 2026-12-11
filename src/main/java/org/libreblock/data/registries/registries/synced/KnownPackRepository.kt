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

import com.fasterxml.jackson.core.StreamReadFeature
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.json.JsonMapper
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.vanilla.VanillaRelease
import org.libreblock.protocol.packets.s2c.configuration.KnownPacksS2CP.KnownPack
import java.io.FileNotFoundException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.isDirectory
import kotlin.io.path.name

/** Data packs the client can read, by known-pack triple; each maps to its `data` directory. */
class KnownPackRepository(val packs: Map<KnownPack, Path>) {

    fun select(offered: List<KnownPack>) = offered.filter { it in packs }

    /** Reads `<entry namespace>/<registry path>/<entry path>.json` from the last selected pack that has it. */
    fun read(selected: List<KnownPack>, registry: ResourceLocation, entry: ResourceLocation): Map<String, Any?> {
        for (pack in selected.asReversed()) {
            val file = packs[pack]?.resolve("${entry.namespace}/${registry.path}/${entry.path}.json") ?: continue
            if (!Files.isRegularFile(file)) continue
            return Files.newInputStream(file).use { MAPPER.readValue(it, Map::class.java) }.cast()
        }
        throw FileNotFoundException("No known pack provides $entry of $registry")
    }

    @Suppress("UNCHECKED_CAST")
    private fun Map<*, *>.cast() = this as Map<String, Any?>

    companion object {
        val EMPTY = KnownPackRepository(emptyMap())
        private val MAPPER = JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build()
        private val CACHE = HashMap<String, KnownPackRepository>()

        /** The built-in data pack (`minecraft:core`) and every bundled feature pack of [version]. */
        fun of(version: String): KnownPackRepository = synchronized(CACHE) {
            CACHE.getOrPut(version) {
                val data = VanillaRelease(version).dir / "generated" / "data"
                if (!data.isDirectory()) return@getOrPut EMPTY
                val packs = linkedMapOf(KnownPack("minecraft", "core", version) to data)
                val features = data / "minecraft" / "datapacks"
                if (features.isDirectory()) Files.list(features).use { it.toList() }.sortedBy { it.name }.forEach { if ((it / "data").isDirectory()) packs[KnownPack("minecraft", it.name, version)] = it / "data" }
                KnownPackRepository(packs)
            }
        }
    }
}
