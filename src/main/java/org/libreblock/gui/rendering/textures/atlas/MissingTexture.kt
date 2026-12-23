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

package org.libreblock.gui.rendering.textures.atlas

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.synced.SyncedSchemas
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer

object MissingTexture {
    val ID = minecraft("missingno")
    val TEXTURE = minecraft("textures/missingno.png")
    private val UNREADABLE = ResourceLocation.of(SyncedSchemas.UNREADABLE)
    const val SIZE = 16
    const val MAGENTA_ARGB = 0xFFF800F8.toInt()
    const val BLACK_ARGB = 0xFF000000.toInt()

    /** Whether [file] belongs to an identifier that stands in for one the client could not read: that was logged when it was read. */
    fun standsIn(file: ResourceLocation) = file.namespace == UNREADABLE.namespace && file.path.endsWith("/${UNREADABLE.path}.png")

    /** The missing sprite of a mipmapped atlas of level [levels] (rules 40 and 44). */
    fun sprite(levels: Int): AtlasSprite {
        val image = createImage()
        val chain = MipmapGenerator.generate(ID, image, minOf(levels, 4), MipmapStrategy.MEAN)
        return AtlasSprite(ID, TextureAtlasRegistry.file(ID), 0, 0, SIZE, SIZE, 0, SIZE, SIZE, SpriteMetadata.DEFAULT, SpriteTransparency.OPAQUE, null, chain)
    }

    fun createImage(): RGBA8Buffer {
        val buffer = RGBA8Buffer(Vec2i(SIZE, SIZE))
        for (y in 0 until SIZE) {
            for (x in 0 until SIZE) {
                if ((y < 8) xor (x < 8)) {
                    buffer.setRGBA(x, y, 0xF8, 0x00, 0xF8, 0xFF)
                } else {
                    buffer.setRGBA(x, y, 0x00, 0x00, 0x00, 0xFF)
                }
            }
        }
        return buffer
    }
}
