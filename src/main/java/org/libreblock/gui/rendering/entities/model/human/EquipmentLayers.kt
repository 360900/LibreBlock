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

package org.libreblock.gui.rendering.entities.model.human

import org.libreblock.assets.AssetsManager
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.armor.extra.ElytraItem
import org.libreblock.data.registries.item.items.armor.slots.ChestplateItem
import java.util.concurrent.ConcurrentHashMap

/** The layer types (`humanoid`, `wings`, ...) of an item's equipment asset. */
object EquipmentLayers {
    const val HUMANOID = "humanoid"
    const val WINGS = "wings"
    private val EQUIPPABLE = minecraft("equippable")
    private val cache = ConcurrentHashMap<ResourceLocation, Set<String>>()

    fun reload() = cache.clear()

    fun of(stack: ItemStack?, assets: AssetsManager): Set<String> {
        if (stack == null) return emptySet()
        val asset = ((stack.components[EQUIPPABLE] as? Map<*, *>)?.get("asset_id") as? ResourceLocation)
        if (asset != null) return cache.getOrPut(asset) { load(asset, assets) }
        // default components are not known on the client
        return when (stack.item) {
            is ElytraItem -> setOf(WINGS)
            is ChestplateItem -> setOf(HUMANOID)
            else -> emptySet()
        }
    }

    private fun load(asset: ResourceLocation, assets: AssetsManager): Set<String> {
        val json = assets.getOrNull(ResourceLocation(asset.namespace, "equipment/${asset.path}.json"))?.readJsonObject() ?: return emptySet()
        return (json["layers"] as? Map<*, *>)?.filterValues { (it as? List<*>)?.isNotEmpty() == true }?.keys?.map { it.toString() }?.toSet() ?: emptySet()
    }
}
