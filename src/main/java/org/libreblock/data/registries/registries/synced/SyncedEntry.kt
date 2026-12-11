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

package org.libreblock.data.registries.registries.synced

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.registries.registry.codec.IdentifierCodec

/** An entry of a synchronized registry the client keeps as its decoded data. */
class SyncedEntry(
    override val identifier: ResourceLocation,
    val data: Any?,
) : RegistryItem() {
    override val injectable get() = false

    override fun toString() = identifier.toString()

    companion object : IdentifierCodec<SyncedEntry> {
        override fun deserialize(registries: Registries?, identifier: ResourceLocation, data: JsonObject) = SyncedEntry(identifier, data)
    }
}
