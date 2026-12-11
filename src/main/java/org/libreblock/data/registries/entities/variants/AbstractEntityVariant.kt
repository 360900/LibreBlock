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

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.util.KUtil.toResourceLocation

/** A synced entity variant (data/synced-registries 5.7): adult and baby texture ids (below textures/, no extension) and the model type. */
abstract class AbstractEntityVariant(
    override val identifier: ResourceLocation,
    data: JsonObject,
) : RegistryItem() {
    val asset = (data["asset_id"] ?: data["texture"])?.toResourceLocation()
    val babyAsset = data["baby_asset_id"]?.toResourceLocation() ?: asset
    val model = data["model"]?.toString() ?: "normal"
    val texture = asset?.texture()
}
