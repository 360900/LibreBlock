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
import org.libreblock.gui.rendering.font.types.GlyphSheet
import org.libreblock.gui.rendering.system.base.texture.array.font.FontTextureArray
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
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
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

/** The F3 + S dump of the sprite atlases, their sprite lists, the colour glyph sheets and the palette sheets. */
object TextureDump {
    const val FOLDER = "screenshots/debug"

    fun name(id: ResourceLocation) = id.toString().replace(':', '_').replace('/', '_')

    /** One line per sprite, sorted by path, then namespace. */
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

    /** A glyph or palette sheet's image: every texel of alpha 0 becomes opaque black. */
    fun opaque(sheet: RGBA8Buffer): RGBA8Buffer {
        val image = sheet.copy()
        for (y in 0 until image.size.y) for (x in 0 until image.size.x) {
            if (image.getA(x, y) == 0) image.setRGBA(x, y, 0, 0, 0, 0xFF)
        }
        return image
    }

    /**
     * The colour glyph sheets of [fonts] as `<font id>/<n>`, n counting every sheet of the font in creation order, their pixels read back by [read].
     * Grayscale sheets and sheets that can not be read back are skipped, counted in one log line per font.
     */
    fun glyphSheets(fonts: Map<ResourceLocation, List<GlyphSheet>>, read: (Texture) -> RGBA8Buffer?): Map<ResourceLocation, RGBA8Buffer> {
        val sheets = LinkedHashMap<ResourceLocation, RGBA8Buffer>()
        for ((font, list) in fonts) {
            var grayscale = 0
            var unread = 0
            for ((index, sheet) in list.withIndex()) {
                if (!sheet.colored) {
                    grayscale++; continue
                }
                val pixels = try {
                    read(sheet.texture)
                } catch (error: Exception) {
                    null
                }
                if (pixels == null) unread++ else sheets[ResourceLocation(font.namespace, "${font.path}/$index")] = pixels
            }
            if (grayscale > 0) Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not write the $grayscale grayscale glyph sheets of font $font" }
            if (unread > 0) Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not read back the $unread colour glyph sheets of font $font" }
        }
        return sheets
    }

    /** The colour glyph sheets of [fonts] read back from [array], each of its arrays pulled back once for the whole dump; on the render thread */
    fun glyphSheets(fonts: Map<ResourceLocation, List<GlyphSheet>>, array: FontTextureArray): Map<ResourceLocation, RGBA8Buffer> {
        val pages = fonts.values.flatMap { list -> list.filter { it.colored }.map { it.texture } }
        val pixels = if (pages.isEmpty()) emptyMap() else try {
            array.read(pages)
        } catch (error: Exception) {
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not read back the font texture array: $error" }
            emptyMap()
        }
        return glyphSheets(fonts) { pixels[it] }
    }

    /** The background writer of the images, one task after another */
    private val IO = Executor { task -> DefaultIOPool += ThreadPoolRunnable(forcePool = true) { task.run() } }

    /** The images of the last request; the images of the next one are written after them, so a later request overwrites the files of an earlier one */
    private var writes: CompletableFuture<Unit> = CompletableFuture.completedFuture(Unit)

    /** Writes the sprite lists now and the images of the atlases as shown now and of the glyph and palette [sheets] in the background; [created] is false when the folder could not be made. */
    fun dump(atlases: TextureAtlasRegistry?, sheets: Map<ResourceLocation, RGBA8Buffer>, folder: File, created: Boolean, executor: Executor = IO): CompletableFuture<Unit> {
        for (type in TextureAtlasType.ALL) {
            val atlas = atlases?.get(type) ?: continue
            try {
                File(folder, "${name(type.textureId)}.txt").writeText(spriteList(atlas.sprites.values.toSet()), StandardCharsets.UTF_8)
            } catch (error: Exception) {
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not write the sprite list of ${type.textureId}: $error" }
            }
        }
        if (!created) return CompletableFuture.completedFuture(Unit)
        val images = LinkedHashMap<ResourceLocation, RGBA8Buffer>()
        for (type in TextureAtlasType.ALL) {
            val atlas = atlases?.get(type) ?: continue
            try {
                images[type.textureId] = compose(atlas)
            } catch (error: Exception) {
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not write ${type.textureId}: $error" }
            }
        }
        val write = {
            for ((id, sheet) in sheets) images[id] = opaque(sheet)
            for ((id, image) in images) {
                try {
                    TextureUtil.dump(File(folder, "${name(id)}_0.png"), image, alpha = true, flipY = false)
                } catch (error: Exception) {
                    Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not write $id: $error" }
                }
            }
        }
        return synchronized(this) {
            writes = writes.handle { _, _ -> }.thenApplyAsync({ write() }, executor)
            writes
        }
    }
}
