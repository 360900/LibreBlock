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

package org.libreblock.data.registries.entities.variants

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.registries.registry.codec.IdentifierCodec
import org.libreblock.util.KUtil.toResourceLocation

/** A wolf variant (data/synced-registries 5.7): wild, tame and angry texture ids for the adult and the baby. */
class WolfVariant(
    override val identifier: ResourceLocation,
    data: JsonObject,
) : RegistryItem() {
    val assets = Assets(data["assets"]?.unsafeCast())
    val babyAssets = Assets(data["baby_assets"]?.unsafeCast())

    class Assets(data: Map<String, Any>?) {
        val wild = data?.get("wild")?.toResourceLocation()
        val tame = data?.get("tame")?.toResourceLocation()
        val angry = data?.get("angry")?.toResourceLocation()
    }

    companion object : IdentifierCodec<WolfVariant> {

        override fun deserialize(registries: Registries?, identifier: ResourceLocation, data: Map<String, Any>): WolfVariant {
            return WolfVariant(identifier, data)
        }
    }
}
