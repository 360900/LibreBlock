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

package org.libreblock.gui.rendering.map

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.data.world.map.MapColors
import org.libreblock.data.world.map.MapRecord
import org.libreblock.data.world.map.MapTextureBackend
import org.libreblock.data.world.map.MapTextureEntry
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureArray

class GpuMapTextureBackend(
    private val array: DynamicTextureArray,
) : MapTextureBackend {

    override fun upload(entry: MapTextureEntry, record: MapRecord) {
        val buffer = RGBA8Buffer(SIZE)
        MapColors.fillRgba(record.colors, buffer.data)
        entry.handle = array.pushOrUpdate(entry.textureId, buffer)
    }

    override fun freeAll() {
        array.clear()
    }

    companion object {
        private val SIZE = Vec2i(MapRecord.SIZE, MapRecord.SIZE)

        fun textureOf(entry: MapTextureEntry): DynamicTexture? = entry.handle as? DynamicTexture
    }
}
