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

package org.libreblock.gui.rendering.textures.atlas

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

enum class TextureAtlasType(
    val atlasId: ResourceLocation,
    val textureId: ResourceLocation,
    val mipmapped: Boolean,
    val readsGuiMeta: Boolean,
    val vanillaSources: List<SpriteSource>,
) {
    BANNER_PATTERNS(
        minecraft("banner_patterns"),
        minecraft("textures/atlas/banner_patterns.png"),
        mipmapped = false,
        readsGuiMeta = false,
        vanillaSources = listOf(SpriteSource.Directory("entity/banner", "entity/banner/")),
    ),
    BLOCKS(
        minecraft("blocks"),
        minecraft("textures/atlas/blocks.png"),
        mipmapped = true,
        readsGuiMeta = false,
        vanillaSources = listOf(
            SpriteSource.Directory("block", "block/"),
            SpriteSource.Directory("entity/conduit", "entity/conduit/"),
            SpriteSource.Single(minecraft("entity/bell/bell_body"), null),
            SpriteSource.Single(minecraft("entity/enchantment/enchanting_table_book"), null),
        ),
    ),
    ITEMS(
        minecraft("items"),
        minecraft("textures/atlas/items.png"),
        mipmapped = false,
        readsGuiMeta = false,
        vanillaSources = listOf(
            SpriteSource.Directory("item", "item/"),
            SpriteSource.PalettedPermutations(
                textures = listOf(
                    minecraft("trims/items/helmet_trim"),
                    minecraft("trims/items/chestplate_trim"),
                    minecraft("trims/items/leggings_trim"),
                    minecraft("trims/items/boots_trim"),
                ),
                paletteKey = minecraft("trim_base"),
                permutations = TRIM_PERMUTATIONS,
                separator = "_",
            ),
        ),
    ),
    CHESTS(
        minecraft("chests"),
        minecraft("textures/atlas/chest.png"),
        mipmapped = false,
        readsGuiMeta = false,
        vanillaSources = listOf(SpriteSource.Directory("entity/chest", "entity/chest/")),
    ),
    DECORATED_POT(
        minecraft("decorated_pot"),
        minecraft("textures/atlas/decorated_pot.png"),
        mipmapped = false,
        readsGuiMeta = false,
        vanillaSources = listOf(SpriteSource.Directory("entity/decorated_pot", "entity/decorated_pot/")),
    ),
    GUI(
        minecraft("gui"),
        minecraft("textures/atlas/gui.png"),
        mipmapped = false,
        readsGuiMeta = true,
        vanillaSources = listOf(
            SpriteSource.Directory("gui/sprites", ""),
            SpriteSource.Directory("mob_effect", "mob_effect/"),
        ),
    ),
    MAP_DECORATIONS(
        minecraft("map_decorations"),
        minecraft("textures/atlas/map_decorations.png"),
        mipmapped = false,
        readsGuiMeta = false,
        vanillaSources = listOf(SpriteSource.Directory("map/decorations", "")),
    ),
    PAINTINGS(
        minecraft("paintings"),
        minecraft("textures/atlas/paintings.png"),
        mipmapped = false,
        readsGuiMeta = false,
        vanillaSources = listOf(SpriteSource.Directory("painting", "")),
    ),
    PARTICLES(
        minecraft("particles"),
        minecraft("textures/atlas/particles.png"),
        mipmapped = false,
        readsGuiMeta = false,
        vanillaSources = listOf(SpriteSource.Directory("particle", "")),
    ),
    SHIELD_PATTERNS(
        minecraft("shield_patterns"),
        minecraft("textures/atlas/shield_patterns.png"),
        mipmapped = false,
        readsGuiMeta = false,
        vanillaSources = listOf(SpriteSource.Directory("entity/shield", "entity/shield/")),
    ),
    SHULKER_BOXES(
        minecraft("shulker_boxes"),
        minecraft("textures/atlas/shulker_boxes.png"),
        mipmapped = false,
        readsGuiMeta = false,
        vanillaSources = listOf(SpriteSource.Directory("entity/shulker", "entity/shulker/")),
    ),
    CELESTIALS(
        minecraft("celestials"),
        minecraft("textures/atlas/celestials.png"),
        mipmapped = false,
        readsGuiMeta = false,
        vanillaSources = listOf(SpriteSource.Directory("environment/celestial", "")),
    ),
    ;

    val definitionPath: ResourceLocation
        get() = ResourceLocation(atlasId.namespace, "atlases/${atlasId.path}.json")

    companion object {
        val ALL: List<TextureAtlasType> = entries
        private val BY_ATLAS_ID: Map<ResourceLocation, TextureAtlasType> = entries.associateBy { it.atlasId }
        private val BY_TEXTURE_ID: Map<ResourceLocation, TextureAtlasType> = entries.associateBy { it.textureId }

        fun byAtlasId(id: ResourceLocation): TextureAtlasType? = BY_ATLAS_ID[id]
        fun byTextureId(id: ResourceLocation): TextureAtlasType? = BY_TEXTURE_ID[id]
        fun isAtlasTexture(id: ResourceLocation): Boolean = id in BY_TEXTURE_ID
    }
}

private val TRIM_PERMUTATION_KEYS = listOf(
    "amethyst", "copper", "copper_darker", "diamond", "diamond_darker", "emerald",
    "gold", "gold_darker", "iron", "iron_darker", "lapis", "netherite", "netherite_darker",
    "quartz", "redstone", "resin",
)

private val TRIM_PERMUTATIONS: Map<String, ResourceLocation> = TRIM_PERMUTATION_KEYS.associateWith {
    minecraft("trim/$it")
}
