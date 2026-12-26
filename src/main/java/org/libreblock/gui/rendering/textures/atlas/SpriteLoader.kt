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
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

data class SpriteAnimationSpec(
    val entries: List<AnimationFrameEntry>,
    val columns: Int,
    val rows: Int,
    val interpolate: Boolean,
) {
    val cellCount: Int get() = columns * rows

    fun cellOrigin(cell: Int, frameWidth: Int, frameHeight: Int): Vec2i =
        Vec2i((cell % columns) * frameWidth, (cell / columns) * frameHeight)

    val distinctCells: IntArray by lazy {
        entries.map { it.index }.distinct().toIntArray()
    }
}

data class LoadedSprite(
    override val id: ResourceLocation,
    val file: ResourceLocation,
    val sheet: RGBA8Buffer,
    val frameWidth: Int,
    val frameHeight: Int,
    val metadata: SpriteMetadata,
    val animation: SpriteAnimationSpec?,
) : Stitchable {
    override val width: Int get() = frameWidth
    override val height: Int get() = frameHeight
    val isAnimated: Boolean get() = animation != null

    /** Edge case: static sprite with animation section whose sheet holds more than one cell. */
    val hasMismatchedStaticSheet: Boolean
        get() = animation == null && (sheet.size.x != frameWidth || sheet.size.y != frameHeight)
}

object SpriteLoader {

    fun createMissingSprite(): LoadedSprite {
        val img = MissingTexture.createImage()
        return LoadedSprite(
            id = MissingTexture.ID,
            file = TextureAtlasRegistry.file(MissingTexture.ID),
            sheet = img,
            frameWidth = img.size.x,
            frameHeight = img.size.y,
            metadata = SpriteMetadata.DEFAULT,
            animation = null,
        )
    }

    /** Computes frame size for an image with optional [animation] metadata (rule 16). */
    fun resolveFrameSize(imageWidth: Int, imageHeight: Int, animation: AnimationSectionMeta?): Vec2i {
        if (animation == null) return Vec2i(imageWidth, imageHeight)
        val w = animation.width
        val h = animation.height
        return when {
            w != null && h != null -> Vec2i(w, h)
            w != null -> Vec2i(w, imageHeight)
            h != null -> Vec2i(imageWidth, h)
            else -> {
                val side = minOf(imageWidth, imageHeight)
                Vec2i(side, side)
            }
        }
    }

    /** Resolves animation sequence per rules 17-20. Returns null when static (<= 1 final entry). */
    fun resolveAnimation(
        id: ResourceLocation,
        imageWidth: Int,
        imageHeight: Int,
        frameWidth: Int,
        frameHeight: Int,
        meta: AnimationSectionMeta,
    ): SpriteAnimationSpec? {
        val columns = imageWidth / frameWidth
        val rows = imageHeight / frameHeight
        val cellCount = columns * rows
        val entries = mutableListOf<AnimationFrameEntry>()
        if (meta.frames == null) {
            for (i in 0 until cellCount) {
                entries += AnimationFrameEntry(i, meta.frameTime)
            }
        } else {
            val used = BooleanArray(cellCount)
            for (raw in meta.frames) {
                val time = raw.time ?: meta.frameTime
                if (raw.index < 0 || raw.index >= cellCount || time <= 0) {
                    Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Dropped invalid animation frame (index=${raw.index}, time=$time) in $id" }
                    continue
                }
                used[raw.index] = true
                entries += AnimationFrameEntry(raw.index, time)
            }
            for (i in 0 until cellCount) {
                if (!used[i]) {
                    Log.log(LogMessageType.LOADING, LogLevels.VERBOSE) { "Unused animation frame $i in $id" }
                }
            }
        }
        if (entries.size <= 1) return null
        return SpriteAnimationSpec(entries, columns, rows, meta.interpolate)
    }

    fun loadSprite(pending: PendingSprite, assets: AssetsManager, readsGuiMeta: Boolean, memory: TextureMemory = TextureMemory()): LoadedSprite? = when (pending) {
        is PendingSprite.File -> loadFileSprite(pending, assets, readsGuiMeta, memory)
        is PendingSprite.UnstitchRegion -> loadUnstitchSprite(pending, assets, memory)
        is PendingSprite.Paletted -> loadPalettedSprite(pending, assets, memory)
    }

    internal fun loadAll(pending: Collection<PendingSprite>, assets: AssetsManager, readsGuiMeta: Boolean, memory: TextureMemory = TextureMemory()): List<LoadedSprite> {
        val result = ArrayList<LoadedSprite>(pending.size + 1)
        result += createMissingSprite()
        ParallelLoad.map(pending, { "Can not load texture ${it.id}" }) { loadSprite(it, assets, readsGuiMeta, memory) }.filterNotNullTo(result)
        return result
    }

    private fun loadFileSprite(pending: PendingSprite.File, assets: AssetsManager, readsGuiMeta: Boolean, memory: TextureMemory): LoadedSprite? {
        val res = TextureAssetAccess.getTopWithMeta(assets, pending.file) ?: return null
        val metadata = try {
            TextureMetadataParser.parseForSprite(res.meta, readsGuiMeta)
        } catch (error: Exception) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Invalid metadata for ${pending.id}: $error" }
            return null
        }
        val sheet = try {
            TextureAssetAccess.decodePngRgba(res.data, memory)
        } catch (error: Exception) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Failed to decode PNG for ${pending.id}: $error" }
            return null
        }
        val animMeta = metadata.animation
        val frameSize = resolveFrameSize(sheet.size.x, sheet.size.y, animMeta)
        if (animMeta != null) {
            if (sheet.size.x % frameSize.x != 0 || sheet.size.y % frameSize.y != 0) {
                Log.log(LogMessageType.LOADING, LogLevels.WARN) {
                    "Image size ${sheet.size.x}x${sheet.size.y} is not a multiple of frame size ${frameSize.x}x${frameSize.y} for ${pending.id}"
                }
                return null
            }
        }
        val animSpec = animMeta?.let { resolveAnimation(pending.id, sheet.size.x, sheet.size.y, frameSize.x, frameSize.y, it) }
        return LoadedSprite(pending.id, pending.file, sheet, frameSize.x, frameSize.y, metadata, animSpec)
    }

    private fun loadUnstitchSprite(pending: PendingSprite.UnstitchRegion, assets: AssetsManager, memory: TextureMemory): LoadedSprite {
        val copied = try {
            val bytes = TextureAssetAccess.getTopBytes(assets, pending.file) ?: throw IllegalStateException("Missing image ${pending.file}")
            val source = TextureAssetAccess.decodePngRgba(bytes, memory)
            SpriteSourceRunner.copyUnstitched(source, pending.region, pending.divisorX, pending.divisorY)
        } catch (error: Exception) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Unstitch failed for ${pending.id}: $error" }
            null
        }
        if (copied == null) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Unstitch region invalid for ${pending.id}, substituting missingno" }
            return createMissingSprite() // rule 10: fresh copy named minecraft:missingno
        }
        return LoadedSprite(
            id = pending.id,
            file = TextureAtlasRegistry.file(pending.id),
            sheet = copied,
            frameWidth = copied.size.x,
            frameHeight = copied.size.y,
            metadata = SpriteMetadata.DEFAULT,
            animation = null,
        )
    }

    private fun loadPalettedSprite(pending: PendingSprite.Paletted, assets: AssetsManager, memory: TextureMemory): LoadedSprite? {
        return try {
            val baseBytes = TextureAssetAccess.getTopBytes(assets, pending.baseFile) ?: run {
                Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Missing paletted base texture: ${pending.baseFile}" }
                return null
            }
            val keyBytes = TextureAssetAccess.getTopBytes(assets, pending.keyPaletteFile) ?: run {
                Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Missing paletted key palette: ${pending.keyPaletteFile}" }
                return null
            }
            val targetBytes = TextureAssetAccess.getTopBytes(assets, pending.targetPaletteFile) ?: run {
                Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Missing paletted target palette: ${pending.targetPaletteFile}" }
                return null
            }
            val base = TextureAssetAccess.decodePngRgba(baseBytes, memory)
            val key = TextureAssetAccess.decodePngRgba(keyBytes, memory)
            val target = TextureAssetAccess.decodePngRgba(targetBytes, memory)
            val remapped = SpriteSourceRunner.applyPalette(base, key, target) ?: run {
                Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Palette size mismatch for ${pending.id}" }
                return null
            }
            LoadedSprite(pending.id, TextureAtlasRegistry.file(pending.id), remapped, remapped.size.x, remapped.size.y, SpriteMetadata.DEFAULT, null)
        } catch (error: Exception) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Failed to load paletted sprite ${pending.id}: $error" }
            null
        }
    }
}
