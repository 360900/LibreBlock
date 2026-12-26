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

package org.libreblock.data.registries.item.items.pixlyzer

import de.bixilon.kutil.primitive.BooleanUtil.toBoolean
import de.bixilon.kutil.primitive.IntUtil.toInt
import org.libreblock.data.Rarities
import org.libreblock.data.registries.blocks.flags.BlockFlags
import org.libreblock.data.registries.factory.clazz.MultiClassFactory
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.factory.PixLyzerItemFactories
import org.libreblock.data.registries.item.factory.PixLyzerItemFactory
import org.libreblock.data.registries.item.items.DurableItem
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.items.block.legacy.PixLyzerBlockItem
import org.libreblock.data.registries.item.stack.StackableItem
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.codec.IdentifierCodec
import org.libreblock.gui.rendering.tint.TintProvider
import org.libreblock.gui.rendering.tint.TintedBlock
import org.libreblock.protocol.protocol.ProtocolVersions
import org.libreblock.util.KUtil.toResourceLocation

open class PixLyzerItem(identifier: ResourceLocation, registries: Registries, data: Map<String, Any>) : Item(identifier), DurableItem, StackableItem, TintedBlock {
    override val rarity: Rarities = data["rarity"]?.toInt()?.let { Rarities[it] } ?: Rarities.COMMON
    override val maxStackSize: Int = data["max_stack_size"]?.toInt() ?: 64
    override val maxDurability: Int = data["max_damage"]?.toInt() ?: 0
    val isFireResistant: Boolean = data["is_fire_resistant"]?.toBoolean() ?: false
    override val translationKey = data["translation_key"]?.toResourceLocation() ?: super.translationKey
    override var tintProvider: TintProvider? = null


    companion object : IdentifierCodec<Item>, PixLyzerItemFactory<Item>, MultiClassFactory<Item> {
        override val ALIASES = setOf("Item", "AirBlockItem")

        override fun deserialize(registries: Registries?, identifier: ResourceLocation, data: Map<String, Any>): Item {
            check(registries != null) { "Registries is null!" }

            val className = data["class"]?.toString()
            var factory = PixLyzerItemFactories[className]
            if (factory == null) {
                val placing = BlockFlags.placing(identifier)?.takeIf { registries.block[it] != null }
                val registeredItem = if (registries.version >= ProtocolVersions.V_26_4) BlockFlags[identifier]?.item else null
                factory = when {
                    "food_properties" in data -> PixLyzerFoodItem
                    registries.block[identifier] != null && (registeredItem == null || registeredItem == identifier) -> PixLyzerBlockItem
                    placing != null -> return PixLyzerBlockItem(identifier, registries, data + ("block" to placing))
                    else -> PixLyzerItem
                }
            }
            return factory.build(identifier, registries, data)
        }

        override fun build(identifier: ResourceLocation, registries: Registries, data: Map<String, Any>): Item {
            return PixLyzerItem(identifier, registries, data)
        }
    }
}
