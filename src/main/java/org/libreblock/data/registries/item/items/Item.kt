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
package org.libreblock.data.registries.item.items

import org.libreblock.data.Rarities
import org.libreblock.data.language.LanguageUtil.translation
import org.libreblock.data.language.translate.Translatable
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.gui.rendering.models.item.ItemRender

abstract class Item(
    override val identifier: ResourceLocation,
) : RegistryItem(), Translatable {
    @Deprecated("interface")
    open val rarity: Rarities
        get() = when (val value = defaults["minecraft:rarity"]) {
            is String -> runCatching { Rarities.valueOf(value.removePrefix("minecraft:").uppercase()) }.getOrDefault(Rarities.COMMON)
            is Number -> Rarities.VALUES.getOrElse(value.toInt()) { Rarities.COMMON }
            else -> Rarities.COMMON
        }

    override val translationKey = identifier.translation("item")

    open var model: ItemRender? = null

    /** Default data components in their data form, by component id (empty when the version's data has none). */
    var defaults: Map<String, Any?> = emptyMap()
}
