/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.registries.item.items.tool.shovel

import de.bixilon.kutil.cast.CollectionCast.toAnyMap
import de.bixilon.kutil.json.JsonObject
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.types.properties.LitBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.tool.InteractingToolItem
import org.libreblock.data.registries.registries.Registries
import org.libreblock.input.interaction.InteractionResults

abstract class ShovelItem(identifier: ResourceLocation, registries: Registries, data: JsonObject) : InteractingToolItem(identifier) {
    override val tag: ResourceLocation get() = TAG

    @Deprecated("Flattenables")
    protected val flattenables = data["flattenables_block_states"]?.toAnyMap()?.states(registries)


    override fun interactBlock(player: LocalPlayerEntity, target: BlockTarget, hand: Hands, stack: ItemStack): InteractionResults {
        if (target.state.block is LitBlock) {
            if (target.state.block.extinguish(player.session, target.blockPosition, target.state)) InteractionResults.SUCCESS else InteractionResults.FAILED
        }
        if (!player.session.profiles.controls.interaction.flattening) {
            return InteractionResults.INVALID
        }
        if (player.session.world[target.blockPosition + Directions.UP] != null) {
            return InteractionResults.IGNORED
        }


        return super.interact(player.session, target.blockPosition, flattenables?.get(target.state.block))
    }

    companion object {
        val TAG = minecraft("mineable/shovel")
    }
}
