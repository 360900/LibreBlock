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

package org.libreblock.gui.rendering.textures

import de.bixilon.kutil.concurrent.pool.io.DefaultIOPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.textures.atlas.AtlasBlitter
import org.libreblock.gui.rendering.textures.atlas.AtlasSprite
import org.libreblock.gui.rendering.textures.atlas.BuiltTextureAtlas
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.File
import java.nio.charset.StandardCharsets

/** The F3 + S dump of the sprite atlases, their sprite lists and the palette sheets. */
object TextureDump {
    const val FOLDER = "screenshots/debug"

    fun name(id: ResourceLocation) = id.toString().replace(':', '_').replace('/', '_')

    /** Statement 29: one line per sprite, sorted by path, then namespace. */
    fun spriteList(sprites: Collection<AtlasSprite>, separator: String = System.lineSeparator()) = buildString {
        for (sprite in sprites.sortedWith(compareBy<AtlasSprite> { it.id.path }.thenBy { it.id.namespace })) {
            append(sprite.id).append("\tx=").append(sprite.x + sprite.padding).append("\ty=").append(sprite.y + sprite.padding)
            append("\tw=").append(sprite.width).append("\th=").append(sprite.height).append(separator)
        }
    }

    /** Mip level 0 of [atlas] as drawn now, each animated sprite at its current frame. */
    fun compose(atlas: BuiltTextureAtlas): RGBA8Buffer {
        val level = AtlasBlitter.createAtlasLevels(atlas.width, atlas.height, 0)
        for (sprite in atlas.sprites.values.toSet()) {
            val state = sprite.animationState
            if (state != null) BuiltTextureAtlas.AnimatedAtlasEntry(sprite, state).redraw(level) else AtlasBlitter.blitCell(level, sprite.mipChain, sprite.x, sprite.y, sprite.width, sprite.height, sprite.padding)
        }
        return level[0]
    }

    /** A palette sheet's image: every texel of alpha 0 becomes opaque black. */
    fun opaque(sheet: RGBA8Buffer): RGBA8Buffer {
        val image = sheet.copy()
        for (y in 0 until image.size.y) for (x in 0 until image.size.x) {
            if (image.getA(x, y) == 0) image.setRGBA(x, y, 0, 0, 0, 0xFF)
        }
        return image
    }

    /** Writes the sprite lists now and the images of the atlases as shown now and of the palette [sheets] in the background; [created] is false when the folder could not be made. */
    fun dump(atlases: TextureAtlasRegistry, sheets: Map<ResourceLocation, RGBA8Buffer>, folder: File, created: Boolean) {
        for (type in TextureAtlasType.ALL) {
            val atlas = atlases[type] ?: continue
            try {
                File(folder, "${name(type.textureId)}.txt").writeText(spriteList(atlas.sprites.values.toSet()), StandardCharsets.UTF_8)
            } catch (error: Exception) {
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not write the sprite list of ${type.textureId}: $error" }
            }
        }
        if (!created) return
        val images = LinkedHashMap<ResourceLocation, RGBA8Buffer>()
        for (type in TextureAtlasType.ALL) {
            val atlas = atlases[type] ?: continue
            try {
                images[type.textureId] = compose(atlas)
            } catch (error: Exception) {
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not write ${type.textureId}: $error" }
            }
        }
        DefaultIOPool += ThreadPoolRunnable(forcePool = true) {
            for ((id, sheet) in sheets) images[id] = opaque(sheet)
            for ((id, image) in images) {
                try {
                    TextureUtil.dump(File(folder, "${name(id)}_0.png"), image, alpha = true, flipY = false)
                } catch (error: Exception) {
                    Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not write $id: $error" }
                }
            }
        }
    }
}
