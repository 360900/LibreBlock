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

package org.libreblock.data.registries.effects.attributes.container

import java.util.EnumMap
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.effects.attributes.AttributeOperations

class AttributeContainer(
    var base: Double = 1.0,
) : Iterable<AttributeModifier> {
    private val modifier: MutableMap<ResourceLocation, AttributeModifier> = mutableMapOf()

    fun remove(modifier: ResourceLocation) {
        this.modifier -= modifier
    }

    operator fun minusAssign(modifier: ResourceLocation) = remove(modifier)
    operator fun minusAssign(modifier: AttributeModifier) = remove(modifier.id)

    fun add(modifier: AttributeModifier) {
        this.modifier[modifier.id] = modifier
    }

    operator fun plusAssign(modifier: AttributeModifier) = add(modifier)


    fun update(update: AttributeContainerUpdate) {
        this.base = update.base
        this.modifier.clear()
        for ((id, modifier) in update.modifier) {
            this.modifier[id] = modifier
        }
    }


    fun process(): Map<AttributeOperations, Set<AttributeModifier>> {
        // ToDo: Deduplicate ids?
        if (modifier.isEmpty()) return emptyMap()
        val result: MutableMap<AttributeOperations, MutableSet<AttributeModifier>> = EnumMap(AttributeOperations::class.java)

        for (modifier in this) {
            result.getOrPut(modifier.operation) { mutableSetOf() } += modifier
        }

        return result
    }

    operator fun contains(id: ResourceLocation) = id in modifier

    override fun iterator(): Iterator<AttributeModifier> {
        return modifier.values.iterator()
    }
}
