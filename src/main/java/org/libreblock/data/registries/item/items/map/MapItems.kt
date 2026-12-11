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

package org.libreblock.data.registries.item.items.map

import de.bixilon.kutil.json.JsonObject
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.factory.ItemFactory
import org.libreblock.data.registries.item.handler.ItemInteractBlockHandler
import org.libreblock.data.registries.item.handler.item.ItemUseHandler
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.stack.StackableItem
import org.libreblock.data.registries.registries.Registries
import org.libreblock.input.interaction.InteractionResults
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.MinecraftTagTypes

class EmptyMapItem(identifier: ResourceLocation = this.identifier) : Item(identifier), ItemUseHandler, StackableItem {

    override fun useItem(player: LocalPlayerEntity, hand: Hands, stack: ItemStack) = InteractionResults.SUCCESS

    companion object : ItemFactory<EmptyMapItem> {
        override val identifier = minecraft("map")

        override fun build(registries: Registries, data: JsonObject) = EmptyMapItem()
    }
}

class MapItem(identifier: ResourceLocation) : Item(identifier), ItemInteractBlockHandler, StackableItem {

    override fun interactBlock(player: LocalPlayerEntity, target: BlockTarget, hand: Hands, stack: ItemStack): InteractionResults {
        return if (isBanner(player.session, target.state.block)) InteractionResults.SUCCESS else InteractionResults.IGNORED
    }

    class Factory(override val identifier: ResourceLocation) : ItemFactory<MapItem> {
        override fun build(registries: Registries, data: JsonObject) = MapItem(identifier)
    }

    companion object {
        val BANNERS = minecraft("banners")
        val FACTORIES = arrayOf(
            "filled_map", "ocean_monument_map", "woodland_mansion_map", "buried_trial_chambers_map", "jungle_pyramid_map", "swamp_hut_map",
            "desert_village_map", "plains_village_map", "savanna_village_map", "snowy_village_map", "taiga_village_map", "buried_treasure_map",
            "buried_ancient_city_map", "buried_mineshaft_map", "desert_pyramid_map", "abandoned_camp_map", "warm_ocean_ruins_map",
        ).map { Factory(minecraft(it)) }.toTypedArray()

        fun isBanner(session: PlaySession, block: Block): Boolean {
            val tag = session.tags[MinecraftTagTypes.BLOCK]?.get(BANNERS) ?: return false
            return block in tag
        }
    }
}
