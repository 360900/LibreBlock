/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.registries.blocks.state.manager

import org.libreblock.data.registries.blocks.properties.BlockProperty
import org.libreblock.data.registries.blocks.state.BlockState

/** [properties] values are in declared order (index 0 first) when the data declares it; [names] are their serialized names. */
class PropertyStateManager(
    val properties: Map<BlockProperty<*>, Array<Any>>,
    val states: Set<BlockState>,
    override val default: BlockState,
    private val names: Map<BlockProperty<*>, Array<String>> = emptyMap(),
) : BlockStateManager {

    override fun iterator(): Iterator<BlockState> {
        return states.iterator()
    }

    /** The serialized name of a value of [property], e.g. `top` for the `half` of stairs. */
    fun name(property: BlockProperty<*>, value: Any): String {
        val index = properties[property]?.indexOf(value) ?: -1
        return names[property]?.getOrNull(index) ?: value.toString().lowercase()
    }

    /** The value of [property] that is serialized as [name]. */
    fun value(property: BlockProperty<*>, name: String): Any? = properties[property]?.firstOrNull { name(property, it) == name }
}
