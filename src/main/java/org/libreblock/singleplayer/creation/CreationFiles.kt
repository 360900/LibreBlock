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

package org.libreblock.singleplayer.creation

import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackType
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.json.Jackson
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** The files world creation writes into the new world's folder (spec ui/world-create statement 79). */
object CreationFiles {
    const val BIOME_PACK = "libreblock_single_biome"

    /** Copies the temporary pack folder into the world's `datapacks` folder, folders before their content. */
    fun copy(source: Path, target: Path) {
        Files.walk(source).use { files ->
            for (file in files) {
                val copy = target.resolve(source.relativize(file).toString())
                if (Files.isDirectory(file)) Files.createDirectories(copy) else Files.copy(file, copy, StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }

    private fun noise(type: String, settings: String, source: Map<String, Any>) = mapOf("type" to type, "generator" to mapOf("type" to "minecraft:noise", "settings" to settings, "biome_source" to source))

    /** The dimensions of `minecraft:single_biome_surface` with [biome] as the overworld's fixed biome (statement 51). */
    fun singleBiomePreset(biome: ResourceLocation) = mapOf("dimensions" to linkedMapOf(
        "minecraft:overworld" to noise("minecraft:overworld", "minecraft:overworld", mapOf("type" to "minecraft:fixed", "biome" to biome.toString())),
        "minecraft:the_nether" to noise("minecraft:the_nether", "minecraft:nether", mapOf("type" to "minecraft:multi_noise", "preset" to "minecraft:nether")),
        "minecraft:the_end" to noise("minecraft:the_end", "minecraft:end", mapOf("type" to "minecraft:the_end")),
    ))

    /**
     * The dedicated server takes no biome for a single biome world, so LibreBlock writes a data pack replacing the
     * `minecraft:single_biome_surface` preset with the chosen biome into [datapacks]; returns its pack id.
     */
    fun biomePack(datapacks: Path, biome: ResourceLocation): String {
        val root = datapacks.resolve(BIOME_PACK)
        val format = PackType.DATA.game.major
        val preset = root.resolve("data/minecraft/worldgen/world_preset/single_biome_surface.json")
        Files.createDirectories(preset.parent)
        Files.writeString(root.resolve("pack.mcmeta"), Jackson.MAPPER.writeValueAsString(mapOf("pack" to mapOf("description" to "LibreBlock single biome world", "min_format" to format, "max_format" to format))))
        Files.writeString(preset, Jackson.MAPPER.writeValueAsString(singleBiomePreset(biome)))
        return PackSources.FOLDER_PREFIX + BIOME_PACK
    }
}
