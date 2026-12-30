/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.system.base.texture.dynamic

import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import java.util.Collections
import java.util.IdentityHashMap

/** The dynamic textures whose layers are written into vertices: the array gives the layer of a texture that nobody holds to another one. */
class HeldTextures {
    private var textures: MutableSet<DynamicTexture>? = null
    private var last: DynamicTexture? = null

    fun add(texture: ShaderTexture) {
        val dynamic = texture.dynamic ?: return
        if (dynamic !== last) add(dynamic)
    }

    private fun add(texture: DynamicTexture) {
        last = texture
        val textures = textures ?: Collections.newSetFromMap(IdentityHashMap<DynamicTexture, Boolean>()).also { textures = it }
        textures += texture
    }

    fun add(other: HeldTextures) {
        for (texture in other.textures ?: return) add(texture)
    }

    fun toList(): List<DynamicTexture> = textures?.toList() ?: emptyList()

    fun clear() {
        textures = null
        last = null
    }
}
