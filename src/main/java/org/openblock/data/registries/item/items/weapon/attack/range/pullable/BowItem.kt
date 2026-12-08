/*
 * OpenBlock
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

package org.openblock.data.registries.item.items.weapon.attack.range.pullable

import de.bixilon.kutil.json.JsonObject
import org.openblock.data.abilities.Gamemodes
import org.openblock.data.container.stack.ItemStack
import org.openblock.data.entities.entities.player.Hands
import org.openblock.data.entities.entities.player.local.LocalPlayerEntity
import org.openblock.data.registries.enchantment.tool.weapon.WeaponEnchantment
import org.openblock.data.registries.identified.Namespaces.minecraft
import org.openblock.data.registries.identified.ResourceLocation
import org.openblock.data.registries.item.factory.ItemFactory
import org.openblock.data.registries.item.handler.item.LongItemUseHandler
import org.openblock.data.registries.item.handler.item.LongUseResults
import org.openblock.data.registries.item.items.DurableItem
import org.openblock.data.registries.item.items.weapon.attack.range.RangeWeapon
import org.openblock.data.registries.registries.Registries

open class BowItem(identifier: ResourceLocation = this.identifier) : RangeWeapon(identifier), LongItemUseHandler, DurableItem {
    override val maxDurability get() = 384

    override fun startUse(player: LocalPlayerEntity, hand: Hands, stack: ItemStack): LongUseResults {
        if (player.gamemode == Gamemodes.CREATIVE) {
            // infinite arrows
            return LongUseResults.START
        }
        if (stack.enchanting.enchantments[WeaponEnchantment.Infinity] != null) {
            return LongUseResults.START
        }
        // TODO: check if player has arrows

        return LongUseResults.START
    }

    override fun finishUse(player: LocalPlayerEntity, hand: Hands, stack: ItemStack, ticks: Int) {
        // ToDO: check time, consume arrow, ...
    }

    companion object : ItemFactory<BowItem> {
        override val identifier = minecraft("bow")

        override fun build(registries: Registries, data: JsonObject) = BowItem()
    }
}
