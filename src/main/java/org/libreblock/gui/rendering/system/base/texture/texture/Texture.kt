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

package org.libreblock.gui.rendering.system.base.texture.texture

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.cast.CastUtil.unsafeNull
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.system.base.texture.TextureSampler
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.animator.TextureAnimation
import org.libreblock.gui.rendering.system.base.texture.data.LevelTextureData
import org.libreblock.gui.rendering.system.base.texture.data.MipmapTextureData
import org.libreblock.gui.rendering.system.base.texture.data.TextureData
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.loader.SpriteTextureLoader
import org.libreblock.gui.rendering.system.base.texture.loader.TextureLoader
import org.libreblock.gui.rendering.system.base.texture.loader.TextureLoaderResult
import org.libreblock.gui.rendering.system.base.texture.loader.file.FileTextureLoader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.textures.atlas.AtlasSprite
import org.libreblock.gui.rendering.textures.atlas.MipmapGenerator
import org.libreblock.gui.rendering.textures.atlas.MipmapStrategy
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.SpriteLevels
import org.libreblock.gui.rendering.textures.atlas.SpriteTransparency
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.FileNotFoundException

class Texture(
    val loader: TextureLoader,
    val mipmaps: Int = 1,
    initialSampler: TextureSampler = TextureSampler.SPRITE,
) : ShaderTexture {
    @Volatile
    var state = TextureStates.DECLARED
    private var _size: Vec2i? = null
    val size: Vec2i get() = _size!!
    var sprite: AtlasSprite? = null
        private set
    var atlas: TextureAtlasType? = (loader as? SpriteTextureLoader)?.atlas
    var animation: TextureAnimation? = null
    var sampler = initialSampler
        private set
    override var transparency: TextureTransparencies = unsafeNull()

    var renderData: TextureRenderData = unsafeNull()

    var data: TextureData = unsafeNull()

    /** The texels of a standalone texture that show, known while [data] is dropped; null if not known */
    var visible: VisibleTexels? = null
        private set

    override val shaderId get() = renderData.shaderTextureId

    /** Whether its array let go of it, so that a load still running registers no animation and nobody draws the layer, which is given to others; changed under the lock of the array */
    @Volatile
    internal var removed = false

    /** The mipmap levels the texture has whatever the video option, 0 when it follows the option */
    val ownLevels: Int get() = if (border) ownLevels(size) else 0

    private val border get() = loader is FileTextureLoader && loader.file == WORLD_BORDER

    private fun ownLevels(size: Vec2i) = MipmapGenerator.level(size.x, size.y, 4)

    /** Whether the texture holds a layer of its array, so [shaderId] and the uv transforms can be used */
    val uploaded: Boolean
        get() {
            val data: TextureRenderData? = renderData
            return state == TextureStates.LOADED && data != null && !removed
        }


    @Synchronized
    fun load(context: RenderContext) {
        if (state == TextureStates.LOADED) return
        prepare(context)
        if (animation != null) context.textures.static.animate(this)
    }

    class Snapshot internal constructor(
        val state: TextureStates,
        val size: Vec2i?,
        val sprite: AtlasSprite?,
        val atlas: TextureAtlasType?,
        val animation: TextureAnimation?,
        val sampler: TextureSampler,
        val transparency: TextureTransparencies?,
        val data: TextureData?,
        val visible: VisibleTexels?,
    )

    fun restore(snapshot: Snapshot) {
        _size = snapshot.size
        sprite = snapshot.sprite
        atlas = snapshot.atlas
        animation = snapshot.animation
        sampler = snapshot.sampler
        transparency = snapshot.transparency ?: unsafeNull()
        data = snapshot.data ?: unsafeNull()
        visible = snapshot.visible
        state = snapshot.state // last: the render thread takes a loaded texture as complete
    }

    /** A reload can publish other atlases and mipmap levels while a worker reads the old ones */
    private fun readCurrent(context: RenderContext): Snapshot {
        if (loader !is SpriteTextureLoader) return read(context, false, null)
        val textures = context.textures
        while (true) {
            val atlases = textures.atlases
            val levels = textures.static.mipmaps
            val snapshot = read(context, false, atlases, levels)
            if (atlases === textures.atlases && levels == textures.static.mipmaps) return snapshot
        }
    }

    /** Loads the texture again, from the current atlases and with the array's current mipmap levels; registering the animation is up to the caller. */
    @Synchronized
    fun prepare(context: RenderContext) = restore(readCurrent(context))

    /** What the texture loads from [atlases] with [levels] mipmap levels (the current ones by default), for [restore]; on any thread, the texture itself stays as it is */
    fun read(context: RenderContext, strict: Boolean, atlases: TextureAtlasRegistry?, levels: Int? = null): Snapshot {
        val loader = loader
        if (loader is SpriteTextureLoader) {
            val levels = levels ?: context.textures.static.mipmaps
            val sprite = loader.sprite(context, atlases, levels)
            val atlas = loader.atlas ?: atlases?.spriteAtlas(sprite.id)
            return read(sprite, atlas, levels)
        }
        val result = tryRead(context, strict)
        val sampler = if (loader is FileTextureLoader) result?.let { TextureSampler.of(it.texture) } ?: TextureSampler.STANDALONE else sampler
        return read(result?.buffer ?: MissingTexture.createImage(), sampler)
    }

    /** Leaves the texture without layer, data or animation until it is prepared again; its animation has to be removed from the animator first. */
    @Synchronized
    fun drop() {
        state = TextureStates.UNLOADED
        animation = null
        renderData = unsafeNull()
        visible = null
        data = TextureData.NULL
    }

    private fun read(sprite: AtlasSprite, atlas: TextureAtlasType?, mipmaps: Int): Snapshot {
        val size = Vec2i(sprite.width, sprite.height)
        val levels = if (sprite.mipChain.size == 1) 0 else mipmaps
        val data: TextureData
        val animation: TextureAnimation?
        if (sprite.animation == null) {
            data = LevelTextureData(if (levels == 0) sprite.mipChain else SpriteLevels.fit(sprite.mipChain, levels))
            animation = null
        } else {
            val frames = SpriteLevels.sizes(size, if (levels == 0) sprite.mipChain.size - 1 else levels).map<Vec2i, TextureBuffer> { RGBA8Buffer(it) }.toTypedArray()
            data = LevelTextureData(frames)
            animation = TextureAnimation(this, sprite, frames)
        }
        return Snapshot(TextureStates.LOADED, size, sprite, atlas, animation, if (atlas == TextureAtlasType.GUI) TextureSampler.GUI else TextureSampler.SPRITE, sprite.transparency.toLegacy(), data, null)
    }

    /** Standalone textures (rules 52 to 55) and code generated ones. */
    private fun read(buffer: TextureBuffer, sampler: TextureSampler): Snapshot {
        val transparency = SpriteTransparency.classifyWholeSheet(buffer).toLegacy()
        if (loader !is FileTextureLoader) return Snapshot(TextureStates.LOADED, buffer.size, null, null, null, sampler, transparency, createData(mipmaps, buffer), null)
        val image = buffer as RGBA8Buffer
        val chain: Array<out TextureBuffer> = if (border) {
            MipmapGenerator.generate(loader.file, image, ownLevels(buffer.size), MipmapStrategy.AUTO)
        } else {
            arrayOf(image)
        }
        return Snapshot(TextureStates.LOADED, buffer.size, null, null, null, sampler, transparency, LevelTextureData(chain), VisibleTexels.of(buffer))
    }

    private fun tryRead(context: RenderContext, strict: Boolean): TextureLoaderResult? {
        try {
            return loader.load(context)
        } catch (error: Throwable) {
            if (strict && loader is FileTextureLoader && error !is FileNotFoundException) throw error
            if (error is FileNotFoundException && loader is FileTextureLoader && MissingTexture.standsIn(loader.file)) return null
            if (strict && error is FileNotFoundException) {
                // it left with its pack, like what used it
                Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Texture $loader is gone" }
                return null
            }
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not load texture ${loader}: $error" }
            if (error !is FileNotFoundException) {
                Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { error }
            }
            return null
        }
    }

    /** Transparency of the sprite pixels inside the uv rectangle (rendering/terrain rule 29), whole-texture for non-atlas textures */
    fun getTransparency(u0: Float, v0: Float, u1: Float, v1: Float): TextureTransparencies {
        val sprite = sprite ?: return transparency
        return sprite.transparency(minOf(u0, u1), minOf(v0, v1), maxOf(u0, u1), maxOf(v0, v1)).toLegacy()
    }

    override fun transformUV(uv: Vec2f) = renderData.transformUV(uv)
    override fun transformUV(u: Float, v: Float) = renderData.transformUV(u, v)
    override fun transformU(u: Float) = renderData.transformU(u)
    override fun transformV(v: Float) = renderData.transformV(v)
    override fun transformUV(uv: PackedUV) = renderData.transformUV(uv)

    override fun toString() = loader.toString()

    fun createData(mipmaps: Int = this.mipmaps, buffer: TextureBuffer): TextureData {
        if (mipmaps <= 0) return TextureData(buffer)
        return MipmapTextureData(buffer, mipmaps)
    }

    companion object {
        val WORLD_BORDER = minecraft("textures/misc/forcefield.png")
    }
}
