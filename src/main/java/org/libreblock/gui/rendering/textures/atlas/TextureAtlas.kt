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

import org.libreblock.assets.AssetsManager
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer

data class AtlasSprite(
    val id: ResourceLocation,
    val file: ResourceLocation,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val padding: Int,
    val atlasWidth: Int,
    val atlasHeight: Int,
    val metadata: SpriteMetadata,
    val transparency: SpriteTransparency,
    val animation: SpriteAnimationSpec?,
    @Volatile private var texels: Array<RGBA8Buffer>,
    val animationState: SpriteAnimationState? = animation?.let(::SpriteAnimationState),
) {
    val u0: Float = (x + padding).toFloat() / atlasWidth.toFloat()
    val u1: Float = (x + padding + width).toFloat() / atlasWidth.toFloat()
    val v0: Float = (y + padding).toFloat() / atlasHeight.toFloat()
    val v1: Float = (y + padding + height).toFloat() / atlasHeight.toFloat()

    private val levels = texels.size

    /** Coarse ones, made for every call, once they were [released][release] */
    val mipChain: Array<RGBA8Buffer>
        get() = texels.let { if (released(it)) SpriteLevels.enlarge(it[0], width, height, levels) else it }

    private fun released(texels: Array<RGBA8Buffer>) = texels[0].size.let { it.x < width || it.y < height }

    /** Gives up the texels of a large sprite that is about to be loaded again: a small image stays for what still reads them. The frames of an animated one are needed as long as it is drawn. */
    fun release() {
        if (released(texels) || animation != null || maxOf(width, height) <= SpriteLevels.RELEASED) return
        texels = arrayOf(SpriteLevels.reduce(texels))
    }

    fun u(t: Float): Float = u0 + (u1 - u0) * t
    fun v(t: Float): Float = v0 + (v1 - v0) * t

    fun transparency(u0: Float, v0: Float, u1: Float, v1: Float): SpriteTransparency =
        texels.let { if (released(it)) transparency else SpriteTransparency.classifySubRect(it[0], width, height, transparency, animation, u0, v0, u1, v1) }
}

class BuiltTextureAtlas(
    val type: TextureAtlasType,
    val width: Int,
    val height: Int,
    val mipLevel: Int,
    val padding: Int,
    val levels: Array<RGBA8Buffer>,
    val sprites: Map<ResourceLocation, AtlasSprite>,
    val animatedSprites: List<AnimatedAtlasEntry>,
) {
    val missingSprite: AtlasSprite = sprites.getValue(MissingTexture.ID)

    operator fun contains(id: ResourceLocation): Boolean = id in sprites

    /** Rule 41: unknown id returns this atlas's missing sprite. */
    operator fun get(id: ResourceLocation): AtlasSprite = sprites[id] ?: missingSprite

    /** Advances all animated sprites by one step and redraws changed rectangles (rules 35-37). */
    fun stepAnimations(): Int {
        var redrawn = 0
        for (entry in animatedSprites) {
            if (entry.state.step()) {
                if (levels.isNotEmpty()) entry.redraw(levels)
                redrawn++
            }
        }
        return redrawn
    }

    class AnimatedAtlasEntry(
        val sprite: AtlasSprite,
        val state: SpriteAnimationState,
    ) {
        fun redraw(atlasLevels: Array<RGBA8Buffer>) {
            val anim = state.spec
            val cur = state.currentCell
            val curCol = cur % anim.columns
            val curRow = cur / anim.columns
            val q = state.interpolationFactor
            if (q == 0.0f) {
                AtlasBlitter.blitCell(atlasLevels, sprite.mipChain, sprite.x, sprite.y, sprite.width, sprite.height, sprite.padding, curCol, curRow)
            } else {
                val next = state.nextCell
                val nextCol = next % anim.columns
                val nextRow = next / anim.columns
                AtlasBlitter.blitInterpolated(atlasLevels, sprite.mipChain, sprite.x, sprite.y, sprite.width, sprite.height, sprite.padding, curCol, curRow, nextCol, nextRow, q)
            }
        }
    }

    companion object {
        fun build(
            type: TextureAtlasType,
            assets: AssetsManager,
            requestedMipLevel: Int = 4,
            filtering: TextureFiltering = TextureFiltering.NONE,
            anisotropy: Int = 2,
            maxSide: Int = 16384,
            base: List<SpriteSource> = emptyList(),
            composite: Boolean = true,
            memory: TextureMemory = TextureMemory(),
        ): BuiltTextureAtlas {
            val sources = AtlasDefinitionParser.collectSources(assets, type, base)
            val pending = SpriteSourceRunner.run(sources, assets)
            val loaded = SpriteLoader.loadAll(pending.values, assets, type.readsGuiMeta, memory)
            return buildFromLoaded(type, loaded, requestedMipLevel, filtering, anisotropy, maxSide, composite, memory, owned = true)
        }

        /** The sheets of [owned] sprites may be changed instead of copied */
        fun buildFromLoaded(
            type: TextureAtlasType,
            loaded: List<LoadedSprite>,
            requestedMipLevel: Int = 4,
            filtering: TextureFiltering = TextureFiltering.NONE,
            anisotropy: Int = 2,
            maxSide: Int = 16384,
            composite: Boolean = true,
            memory: TextureMemory = TextureMemory(),
            owned: Boolean = false,
        ): BuiltTextureAtlas {
            val mipLevel = AtlasStitcher.computeMipLevel(type.mipmapped, requestedMipLevel, loaded)
            val padding = AtlasStitcher.computePadding(mipLevel, filtering, anisotropy)
            val stitch = AtlasStitcher.stitch(loaded, mipLevel, padding, maxSide)
            val atlasLevels = if (composite) AtlasBlitter.createAtlasLevels(stitch.width, stitch.height, mipLevel) else emptyArray()

            val placedToSprite = IdentityHashMap<StitchedSprite<LoadedSprite>, AtlasSprite>(stitch.placements.size)
            val animated = mutableListOf<AnimatedAtlasEntry>()

            for (placed in stitch.placements) {
                val s = placed.sprite
                if (s.hasMismatchedStaticSheet) {
                    throw IllegalStateException("Static animated sprite ${s.id} sheet ${s.sheet.size} does not match frame ${s.frameWidth}x${s.frameHeight}")
                }
            }
            val chains = IdentityHashMap<LoadedSprite, Array<RGBA8Buffer>>(stitch.placements.size)
            ParallelLoad.map(stitch.placements.map { it.sprite }, { "Can not generate the mipmaps of texture ${it.id}" }) {
                memory.require(it.sheet.size.x, it.sheet.size.y) // more than its smaller levels, or its copy
                it to MipmapGenerator.generate(it.id, it.sheet, mipLevel, it.metadata.texture.mipmapStrategy, it.metadata.texture.alphaCutoffBias, owned)
            }
                .forEach { (sprite, chain) -> chains[sprite] = chain }

            for (placed in stitch.placements) {
                val s = placed.sprite
                val mipChain = chains.getValue(s)
                val transparency = SpriteTransparency.classifyWholeSheet(s.sheet)
                val atlasSprite = AtlasSprite(
                    id = s.id,
                    file = s.file,
                    x = placed.x,
                    y = placed.y,
                    width = s.frameWidth,
                    height = s.frameHeight,
                    padding = padding,
                    atlasWidth = stitch.width,
                    atlasHeight = stitch.height,
                    metadata = s.metadata,
                    transparency = transparency,
                    animation = s.animation,
                    texels = mipChain,
                )
                placedToSprite[placed] = atlasSprite
                if (s.animation != null) {
                    val entry = AnimatedAtlasEntry(atlasSprite, atlasSprite.animationState!!)
                    if (composite) entry.redraw(atlasLevels)
                    animated += entry
                } else if (composite) {
                    AtlasBlitter.blitCell(atlasLevels, mipChain, placed.x, placed.y, s.frameWidth, s.frameHeight, padding)
                }
            }

            val finalMap = linkedMapOf<ResourceLocation, AtlasSprite>()
            for ((id, placed) in stitch.sprites) {
                finalMap[id] = placedToSprite.getValue(placed)
            }
            return BuiltTextureAtlas(type, stitch.width, stitch.height, mipLevel, padding, atlasLevels, finalMap, animated)
        }
    }
}

private typealias IdentityHashMap<K, V> = java.util.IdentityHashMap<K, V>

/** Rule 42: block and item model texture lookup across items then blocks atlas. */
data class ResolvedModelTexture(
    val atlas: TextureAtlasType,
    val sprite: AtlasSprite,
    val forcedTranslucent: Boolean,
)

object TextureLookups {
    fun resolveModelTexture(
        itemsAtlas: BuiltTextureAtlas,
        blocksAtlas: BuiltTextureAtlas,
        id: ResourceLocation?,
        unresolvedSlot: Boolean = false,
        forcedTranslucent: Boolean = false,
    ): ResolvedModelTexture {
        if (unresolvedSlot) {
            return ResolvedModelTexture(TextureAtlasType.BLOCKS, blocksAtlas.missingSprite, forcedTranslucent = false)
        }
        if (id == null || id == MissingTexture.ID) {
            return ResolvedModelTexture(TextureAtlasType.BLOCKS, blocksAtlas.missingSprite, forcedTranslucent)
        }
        if (id in itemsAtlas) {
            return ResolvedModelTexture(TextureAtlasType.ITEMS, itemsAtlas[id], forcedTranslucent)
        }
        if (id in blocksAtlas) {
            return ResolvedModelTexture(TextureAtlasType.BLOCKS, blocksAtlas[id], forcedTranslucent)
        }
        return ResolvedModelTexture(TextureAtlasType.BLOCKS, blocksAtlas.missingSprite, forcedTranslucent)
    }

    sealed interface TextSpriteResolution {
        data object MissingGlyph : TextSpriteResolution
        data class Sprite(val atlas: TextureAtlasType, val sprite: AtlasSprite) : TextSpriteResolution
    }

    /** Rule 43: text sprite object lookup (default atlas minecraft:blocks). */
    fun resolveTextSprite(
        atlases: Map<TextureAtlasType, BuiltTextureAtlas>,
        atlasId: ResourceLocation = minecraft("blocks"),
        spriteId: ResourceLocation,
    ): TextSpriteResolution {
        val type = TextureAtlasType.byAtlasId(atlasId) ?: return TextSpriteResolution.MissingGlyph
        val atlas = atlases[type] ?: return TextSpriteResolution.MissingGlyph
        return TextSpriteResolution.Sprite(type, atlas[spriteId])
    }
}
