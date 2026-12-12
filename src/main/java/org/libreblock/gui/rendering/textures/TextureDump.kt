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

/** The F3 + S dump of the sprite atlases and their sprite lists (spec other/gaps-9 Part 4). */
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

    /** Mip level 0 of [atlas], each sprite at its first frame. */
    fun compose(atlas: BuiltTextureAtlas): RGBA8Buffer {
        val level = AtlasBlitter.createAtlasLevels(atlas.width, atlas.height, 0)
        for (sprite in atlas.sprites.values.toSet()) AtlasBlitter.blitCell(level, sprite.mipChain, sprite.x, sprite.y, sprite.width, sprite.height, sprite.padding)
        return level[0]
    }

    /** Writes the sprite lists now and the images in the background; [created] is false when the folder could not be made. */
    fun dump(atlases: TextureAtlasRegistry, folder: File, created: Boolean) {
        for (type in TextureAtlasType.ALL) {
            val atlas = atlases[type] ?: continue
            try {
                File(folder, "${name(type.textureId)}.txt").writeText(spriteList(atlas.sprites.values.toSet()), StandardCharsets.UTF_8)
            } catch (error: Exception) {
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not write the sprite list of ${type.textureId}: $error" }
            }
        }
        if (!created) return
        DefaultIOPool += ThreadPoolRunnable(forcePool = true) {
            for (type in TextureAtlasType.ALL) {
                val atlas = atlases[type] ?: continue
                try {
                    TextureUtil.dump(File(folder, "${name(type.textureId)}_0.png"), compose(atlas), alpha = true, flipY = false)
                } catch (error: Exception) {
                    Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not write ${type.textureId}: $error" }
                }
            }
        }
    }
}
