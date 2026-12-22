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

package org.libreblock.gui.rendering.models.item.special

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.block.DecoratedPotBlockEntity
import org.libreblock.data.registries.blocks.properties.ChestTypes
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.synced.SyncedData
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.EndCubeEffect
import org.libreblock.gui.rendering.chunk.entities.model.SpecialModel
import org.libreblock.gui.rendering.models.item.ItemModelEnvironment

/** Builds the item forms of special models from item model data and the stack's components. */
object SpecialItemModels {
    private val BANNER_PATTERNS = ResourceLocation.of("minecraft:banner_patterns")
    private val BASE_COLOR = ResourceLocation.of("minecraft:base_color")
    private val POT_DECORATIONS = ResourceLocation.of("minecraft:pot_decorations")
    private val PROFILE = ResourceLocation.of("minecraft:profile")

    fun create(type: String, data: JsonObject, stack: ItemStack, registries: Registries?): SpecialModel? = create(type, data, stack.components, registries)

    fun arguments(type: ResourceLocation, model: SpecialModel, stack: ItemStack, environment: ItemModelEnvironment): Any {
        if (type.path != "player_head") return model
        val profile = stack.components[PROFILE]
        return Triple(model, profile, environment.playerHeadSkin(profile))
    }

    /** The special model of item model data [type] and [data]; null for types outside the block entity models or missing required data. */
    fun create(type: String, data: JsonObject, components: ItemComponents, registries: Registries?): SpecialModel? = when (type) {
        "chest" -> SpecialModel.Chest(chestType(data["chest_type"]), BlockEntityRenderLogic.chestItemSprite(data["texture"]?.toString() ?: return null), float(data["openness"]))
        "shulker_box" -> SpecialModel.Shulker(BlockEntityRenderLogic.shulkerItemSprite(data["texture"]?.toString() ?: return null), float(data["openness"]))
        "head" -> SpecialModel.Head(data["kind"]?.toString() ?: return null, data["texture"]?.let { ResourceLocation.of(BlockEntityRenderLogic.headItemTexture(it.toString())) }, float(data["animation"]))
        "player_head" -> SpecialModel.PlayerHead(playerHeadTexture(components[PROFILE]))
        "banner" -> SpecialModel.Banner(data["attachment"]?.toString() == "wall", DyeColors.NAME_MAP[data["color"]?.toString()] ?: return null, patterns(components, registries))
        "bell" -> SpecialModel.Bell
        "book" -> SpecialModel.Book(Math.toRadians((data["open_angle"] as? Number ?: return null).toDouble()).toFloat(), (data["page1"] as? Number ?: return null).toFloat(), (data["page2"] as? Number ?: return null).toFloat())
        "conduit" -> SpecialModel.Conduit
        "decorated_pot" -> SpecialModel.Pot(potSides(components, registries))
        "copper_golem_statue" -> SpecialModel.Golem(data["pose"]?.toString() ?: return null, ResourceLocation.of(data["texture"]?.toString() ?: return null))
        "shield" -> SpecialModel.Shield((components[BASE_COLOR] as? Int)?.let { DyeColors.entries.getOrNull(it) }, patterns(components, registries))
        "trident" -> SpecialModel.Trident
        "end_cube" -> EndCubeEffect.parse(data["effect"]?.toString())?.let { SpecialModel.EndCube(it) }
        else -> null
    }

    private val HEAD_KINDS = setOf("skeleton", "wither_skeleton", "player", "zombie", "creeper", "dragon", "piglin")

    /** Whether item model data [type] and [data] bakes (rendering/items rule 14); false sends the node to the missing model. */
    fun valid(type: ResourceLocation, data: JsonObject): Boolean = type.namespace == "minecraft" && when (type.path) {
        "end_cube" -> data["effect"]?.toString() in setOf("portal", "gateway")
        "head" -> data["kind"]?.toString() in HEAD_KINDS
        else -> create(type.path, data, ItemComponents(), null) != null
    }

    /** The texture files item model data needs besides the registered block entity models. */
    fun textures(type: String, data: JsonObject): List<ResourceLocation> = when (type) {
        "chest" -> listOfNotNull(data["texture"]?.let { SpecialModel.sprite(BlockEntityRenderLogic.chestItemSprite(it.toString())) })
        "shulker_box" -> listOfNotNull(data["texture"]?.let { SpecialModel.sprite(BlockEntityRenderLogic.shulkerItemSprite(it.toString())) })
        "head" -> listOfNotNull(data["texture"]?.let { ResourceLocation.of(BlockEntityRenderLogic.headItemTexture(it.toString())) })
        "copper_golem_statue" -> listOfNotNull(data["texture"]?.let { ResourceLocation.of(it.toString()) })
        "end_cube" -> listOf(SpecialModel.END_SKY, SpecialModel.END_PORTAL)
        else -> emptyList()
    }

    fun playerHeadTexture(profile: Any?): ResourceLocation {
        if (profile == null) return ResourceLocation.of(BlockEntityRenderLogic.skullTexture("player"))
        BlockEntityRenderLogic.profileOverride(profile)?.let { return ResourceLocation.of(it) }
        return ResourceLocation.of("minecraft:" + BlockEntityRenderLogic.playerSkin(BlockEntityRenderLogic.profileSkinIndex(profile)))
    }

    private fun float(value: Any?) = (value as? Number)?.toFloat() ?: 0.0f

    private fun chestType(value: Any?) = when (value?.toString()) {
        "left" -> ChestTypes.LEFT
        "right" -> ChestTypes.RIGHT
        else -> ChestTypes.SINGLE
    }

    /** The banner pattern layers of [components] as asset ids with their dye colours. */
    fun patterns(components: ItemComponents, registries: Registries?): List<Pair<String, DyeColors>> {
        val layers = components[BANNER_PATTERNS] as? List<*> ?: return emptyList()
        return layers.mapNotNull { layer ->
            val layer = layer as? Map<*, *> ?: return@mapNotNull null
            val color = DyeColors.entries.getOrNull(layer["color"] as? Int ?: return@mapNotNull null) ?: return@mapNotNull null
            val pattern = SyncedData.bannerPatternAsset(registries, layer["pattern"]) ?: return@mapNotNull null
            Pair(pattern, color)
        }
    }

    private fun potSides(components: ItemComponents, registries: Registries?): List<String?> {
        val decorations = components[POT_DECORATIONS] as? Map<*, *> ?: return listOf(null, null, null, null)
        return listOf("back", "left", "right", "front").map { side ->
            val stack = ItemData.template(decorations[side])?.resolve(registries ?: return@map null) ?: return@map null
            DecoratedPotBlockEntity.pattern(registries, stack)
        }
    }
}
