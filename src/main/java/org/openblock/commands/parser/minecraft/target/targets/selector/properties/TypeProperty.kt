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

package org.openblock.commands.parser.minecraft.target.targets.selector.properties

import org.openblock.commands.errors.ExpectedArgumentError
import org.openblock.commands.parser.minecraft.target.targets.selector.EntitySelectorProperties
import org.openblock.commands.util.CommandReader
import org.openblock.data.entities.entities.Entity
import org.openblock.data.registries.identified.ResourceLocation

data class TypeProperty(
    val type: ResourceLocation,
    val negated: Boolean,
) : EntityTargetProperty {

    override fun passes(properties: EntitySelectorProperties, entity: Entity): Boolean {
        if (negated) {
            return entity.type.identifier != type
        }
        return entity.type.identifier == type
    }


    companion object : EntityTargetPropertyFactory<TypeProperty> {
        override val name: String = "type"

        override fun read(reader: CommandReader): TypeProperty {
            val (identifier, negated) = reader.readNegateable { readResourceLocation() ?: throw ExpectedArgumentError(reader) } ?: throw ExpectedArgumentError(reader)
            return TypeProperty(identifier, negated)
        }
    }
}
