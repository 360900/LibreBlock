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

package org.libreblock.gui.rendering.system.base.texture.skin.vanilla

import org.libreblock.assets.AssetsManager
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureArray
import org.libreblock.gui.rendering.system.base.texture.skin.PlayerSkin
import org.libreblock.gui.rendering.textures.TextureUtil.readTexture
import java.util.*

class DefaultSkinProvider(
    private val array: DynamicTextureArray,
    val assets: AssetsManager,
) {
    private val skins = arrayOfNulls<PlayerSkin>(DefaultSkins.SIZE)

    fun initialize() {
        for (index in 0 until DefaultSkins.SIZE) {
            skins[index] = load(index)
        }
    }

    private fun load(index: Int): PlayerSkin? {
        val path = DefaultSkins.texture(index)
        val data = assets.getOrNull(path)?.readTexture() ?: return null
        return PlayerSkin(array.pushSingle(path, false) { data }, null, null, DefaultSkins.model(index), true)
    }

    operator fun get(index: Int): PlayerSkin? = skins[index] ?: skins[DefaultSkins.NO_PROFILE] ?: skins.firstNotNullOfOrNull { it }

    operator fun get(uuid: UUID?): PlayerSkin? = this[if (uuid == null) DefaultSkins.NO_PROFILE else DefaultSkins.index(uuid)]
}
