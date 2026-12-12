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

package org.libreblock.data.builtin

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

/** The 26.4 entity types in protocol id order (spec `entity/types`, type table). The session's entity type registry is built from it, so [BuiltinRegistries] keeps `entity_type` without a table. */
object EntityTypeTable {
    val entries: List<ResourceLocation> by lazy { BuiltinData.read<Map<String, Map<String, List<String>>>>("entity_types")["entity_type"]!!["entries"]!!.map { minecraft(it) } }
}
