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

package org.libreblock.data.registries.effects.attributes

import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.ResourceLocation

data class AttributeType(
    val name: ResourceLocation,
    val fallback: Double,
    val min: Double = 0.0,
    val max: Double = 1024.0,
) : Identified {
    override val identifier get() = name

    /** Looked up several times per entity and tick, so without the numbers. */
    override fun hashCode() = name.hashCode()

    override fun toString(): String {
        return name.toString()
    }
}
