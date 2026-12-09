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

package org.libreblock.data.registries.blocks.properties.primitives

import org.libreblock.data.registries.blocks.properties.BlockProperty

/** A property known only by its values, e.g. one a newer release added. */
class NamedProperty(name: String, val values: List<String>) : BlockProperty<String>(name) {

    override fun parse(value: Any): String {
        val value = value.toString()
        if (value !in values) throw IllegalArgumentException("Invalid value $value (expected=$values)")
        return value
    }

    override fun equals(other: Any?) = other is NamedProperty && other.name == name && other.values == values

    override fun hashCode() = super.hashCode()

    override fun iterator() = values.iterator()
}
