/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.data.registries

import de.bixilon.kutil.primitive.IntUtil.toInt
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.registries.registry.codec.IdentifierCodec
import org.libreblock.util.KUtil.toResourceLocation

data class Motif(
    override val identifier: ResourceLocation,
    val width: Int,
    val height: Int,
    /** The sprite of the paintings atlas (data/synced-registries 5.9). */
    val asset: ResourceLocation = identifier,
) : RegistryItem() {

    override fun toString() = identifier.toString()

    companion object : IdentifierCodec<Motif> {
        const val DEFAULT_SIZE = 16

        override fun deserialize(registries: Registries?, identifier: ResourceLocation, data: Map<String, Any>): Motif {
            return Motif(
                identifier = identifier,
                width = data["width"]?.toInt() ?: DEFAULT_SIZE,
                height = data["height"]?.toInt() ?: DEFAULT_SIZE,
                asset = data["asset_id"]?.toResourceLocation() ?: identifier,
            )
        }
    }
}
