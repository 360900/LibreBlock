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

import de.bixilon.kutil.cast.CastUtil.unsafeNull
import de.bixilon.kutil.primitive.IntUtil.toInt
import de.bixilon.kutil.reflection.ReflectionUtil.field
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.factory.PixLyzerItemFactory
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb

open class SpawnEggItem(
    identifier: ResourceLocation,
    registries: Registries,
    data: Map<String, Any>,
) : PixLyzerItem(identifier, registries, data) {
    val color1 = data["spawn_egg_color_1"]?.toInt()?.rgb()
    val color2 = data["spawn_egg_color_2"]?.toInt()?.rgb()
    var entityType: EntityType = ENTITY_TYPE.inject(data["spawn_egg_entity_type"])
        private set

    companion object : PixLyzerItemFactory<SpawnEggItem> {
        private val ENTITY_TYPE = SpawnEggItem::entityType.field

        override fun build(identifier: ResourceLocation, registries: Registries, data: Map<String, Any>): SpawnEggItem {
            return SpawnEggItem(identifier, registries, data)
        }
    }
}
