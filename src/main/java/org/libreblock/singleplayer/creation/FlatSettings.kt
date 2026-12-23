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

import org.libreblock.data.builtin.BlockStateTable
import org.libreblock.data.builtin.CorePackTable
import org.libreblock.data.registries.FeatureFlags
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.json.Jackson
import kotlin.math.max
import kotlin.math.min

data class FlatLayer(val block: ResourceLocation, val height: Int)

/**
 * A superflat generator; [layers] are bottom to top and edited in place.
 * [structureSets] holds structure set ids or one `#` tag, null when the settings name none.
 */
class FlatSettings(
    val layers: MutableList<FlatLayer>,
    var biome: ResourceLocation = PLAINS,
    val structureSets: List<String>? = emptyList(),
    val features: Boolean = false,
    val lakes: Boolean = false,
) {

    fun copy(layers: List<FlatLayer> = this.layers, biome: ResourceLocation = this.biome) = FlatSettings(layers.toMutableList(), biome, structureSets, features, lakes)

    /** Statement 43. */
    fun write() = layers.joinToString(",") { if (it.height == 1) it.block.toString() else "${it.height}*${it.block}" } + ";" + biome

    /** The flat generator settings data of a world dimension. */
    fun data(): Map<String, Any?> = linkedMapOf<String, Any?>(
        "layers" to layers.map { linkedMapOf("block" to it.block.toString(), "height" to it.height) },
        "biome" to biome.toString(),
        "features" to features,
        "lakes" to lakes,
    ).apply {
        val sets = structureSets?.map(::structureSet) ?: return@apply
        this["structure_overrides"] = sets.singleOrNull()?.takeIf { it.startsWith('#') } ?: sets
    }

    /** The `generator-settings` JSON of the dedicated server for a flat world. */
    fun json(): String = Jackson.MAPPER.writeValueAsString(data())

    override fun toString() = write()

    class Preset(val id: ResourceLocation, val display: ResourceLocation, val settings: FlatSettings) {
        val key get() = "flat_world_preset.${id.namespace}.${id.path}"
    }

    companion object {
        const val MAX_HEIGHT = 4064
        val PLAINS = minecraft("plains")
        private val BLOCK = minecraft("block")
        private val IDENTIFIER = Regex("(?:([a-z0-9_.-]*):)?([a-z0-9_./-]*)")

        /** Statement 34. */
        fun default() = FlatSettings(mutableListOf(FlatLayer(minecraft("bedrock"), 1), FlatLayer(minecraft("dirt"), 2), FlatLayer(minecraft("grass_block"), 1)), PLAINS, listOf("strongholds", "villages"))

        fun identifier(text: String): ResourceLocation? {
            val match = IDENTIFIER.matchEntire(text) ?: return null
            return ResourceLocation(match.groupValues[1].ifEmpty { "minecraft" }, match.groupValues[2])
        }

        /** The identifier in a data file's [value], null when it is none or has no path. */
        fun readIdentifier(value: Any?) = (value as? String)?.let(::identifier)?.takeIf { it.path.isNotEmpty() }

        /** Whether the block exists and is enabled by [features]. */
        fun block(id: ResourceLocation, features: Set<ResourceLocation> = setOf(FeatureFlags.VANILLA)) = BlockStateTable[id] != null && FeatureFlags.visible(BLOCK, id, features)

        /** The full id of a structure set or `#` tag. */
        fun structureSet(id: String) = if (id.startsWith('#')) "#${ResourceLocation.of(id.substring(1))}" else ResourceLocation.of(id).toString()

        val biomes: List<ResourceLocation> by lazy { CorePackTable.entries("worldgen/biome").keys.map { minecraft(it) } }

        /** Statement 46; [blocks] tells whether a block exists and is enabled, [biomes] whether a biome exists. */
        fun parse(text: String, base: FlatSettings, blocks: (ResourceLocation) -> Boolean = { block(it) }, biomes: (ResourceLocation) -> Boolean = { it in this.biomes }): FlatSettings {
            val parts = text.split(';')
            val layers = layers(parts[0], blocks) ?: return default()
            if (layers.isEmpty()) return default()
            val biome = parts.getOrNull(1)?.let { identifier(it) }?.takeIf { it.path.isNotEmpty() && biomes(it) } ?: PLAINS
            return FlatSettings(layers, biome, base.structureSets, base.features, base.lakes)
        }

        private fun layers(text: String, blocks: (ResourceLocation) -> Boolean): MutableList<FlatLayer>? {
            val items = text.split(',').toMutableList()
            while (items.size > 1 && items.last().isEmpty()) items.removeLast()
            val layers = ArrayList<FlatLayer>()
            var total = 0
            for (item in items) {
                val star = item.indexOf('*')
                val height = if (star < 0) 1 else max(item.substring(0, star).toIntOrNull() ?: return null, 0)
                val block = identifier(if (star < 0) item else item.substring(star + 1))?.takeIf { it.path.isNotEmpty() && blocks(it) } ?: return null
                val actual = min(total + height, MAX_HEIGHT) - total
                if (total < MAX_HEIGHT) layers += FlatLayer(block, actual)
                total += actual
            }
            return layers
        }

        private fun preset(path: String, display: String, structures: List<String>, features: Boolean, lakes: Boolean, string: String): Preset {
            val parsed = parse(string, FlatSettings(mutableListOf(), PLAINS, structures, features, lakes), { true }, { true })
            return Preset(minecraft(path), minecraft(display), parsed)
        }

        /** The flat presets of `#minecraft:visible` in tag order (Data and identifiers). */
        val PRESETS = listOf(
            preset("classic_flat", "grass_block", listOf("villages"), false, false, "minecraft:bedrock,2*minecraft:dirt,minecraft:grass_block;minecraft:plains"),
            preset("tunnelers_dream", "stone", listOf("mineshafts", "strongholds"), true, false, "minecraft:bedrock,230*minecraft:stone,5*minecraft:dirt,minecraft:grass_block;minecraft:windswept_hills"),
            preset("water_world", "water_bucket", listOf("ocean_ruins", "shipwrecks", "ocean_monuments"), false, false, "minecraft:bedrock,64*minecraft:deepslate,5*minecraft:stone,5*minecraft:dirt,5*minecraft:gravel,90*minecraft:water;minecraft:deep_ocean"),
            preset("overworld", "short_grass", listOf("villages", "mineshafts", "pillager_outposts", "ruined_portals", "strongholds"), true, true, "minecraft:bedrock,59*minecraft:stone,3*minecraft:dirt,minecraft:grass_block;minecraft:plains"),
            preset("snowy_kingdom", "snow", listOf("villages", "igloos"), false, false, "minecraft:bedrock,59*minecraft:stone,3*minecraft:dirt,minecraft:grass_block,minecraft:snow;minecraft:snowy_plains"),
            preset("bottomless_pit", "feather", listOf("villages"), false, false, "2*minecraft:cobblestone,3*minecraft:dirt,minecraft:grass_block;minecraft:plains"),
            preset("desert", "sand", listOf("villages", "desert_pyramids", "mineshafts", "strongholds"), true, false, "minecraft:bedrock,3*minecraft:stone,52*minecraft:sandstone,8*minecraft:sand;minecraft:desert"),
            preset("redstone_ready", "redstone", emptyList(), false, false, "minecraft:bedrock,3*minecraft:stone,116*minecraft:sandstone;minecraft:desert"),
            preset("the_void", "barrier", emptyList(), true, false, "minecraft:air;minecraft:the_void"),
        )
    }
}
