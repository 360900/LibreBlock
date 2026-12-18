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

package org.libreblock.gui.rendering.entities.renderer.living.mount

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.SpriteSourceRunner
import org.libreblock.gui.rendering.textures.atlas.TextureAssetAccess
import org.libreblock.gui.rendering.textures.atlas.TextureMetadataParser

/**
 * Recoloured armor trim layers. A base image and a palette together make one texture, built the first time they are asked for and reused
 * afterwards; all of them go away with the session's textures.
 */
class TrimTextures(private val context: RenderContext) {
    private val textures = HashMap<Pair<ResourceLocation, ResourceLocation?>, Texture>()

    fun reload() = synchronized(textures) { textures.clear() }

    operator fun get(base: ResourceLocation, palette: ResourceLocation?): Texture = synchronized(textures) {
        textures.getOrPut(Pair(base, palette)) {
            val name = ResourceLocation(base.namespace, "paletted/${base.path}" + if (palette == null) "" else "/${palette.namespace}/${palette.path}")
            val static = context.textures.static
            static.create(name, mipmaps = false, loader = MemoryLoader { image(context.environment.assets, base, palette) }).also { context.queue += { static.load(null); static.upload(null) } }
        }
    }

    /** The trim texture in place of the [layer] texture its model was built with; null until both hold a layer. */
    fun override(trim: MountEquipment.TrimTexture): SkeletalInstance.TextureOverride? {
        val texture = this[trim.base, trim.palette].takeIf { it.uploaded } ?: return null
        val layer = context.textures.static[trim.layer]?.takeIf { it.uploaded } ?: return null
        val end = texture.transformUV(Vec2f(1.0f, 1.0f))
        val from = layer.transformUV(Vec2f(1.0f, 1.0f))
        return SkeletalInstance.TextureOverride(texture, Vec2f(end.x / from.x, end.y / from.y))
    }

    companion object {
        fun palette(id: ResourceLocation) = ResourceLocation(id.namespace, "textures/palettes/${id.path}.png")

        /**
         * The image of [base], recoloured from its base palette to [palette]. It stays as it is without a palette, without a `palette`
         * metadata section, with a palette file missing or with palettes of different sizes; a missing base image gives the missing texture.
         */
        fun image(assets: AssetsManager, base: ResourceLocation, palette: ResourceLocation?): RGBA8Buffer {
            val resource = TextureAssetAccess.getTopWithMeta(assets, base) ?: return MissingTexture.createImage()
            val image = TextureAssetAccess.decodePngRgba(resource.data)
            if (palette == null) return image
            val key = TextureMetadataParser.parsePaletteSection(resource.meta)?.basePalette ?: return image
            val from = TextureAssetAccess.getTopBytes(assets, palette(key))?.let(TextureAssetAccess::decodePngRgba) ?: return image
            val to = TextureAssetAccess.getTopBytes(assets, palette(palette))?.let(TextureAssetAccess::decodePngRgba) ?: return image
            return SpriteSourceRunner.applyPalette(image, from, to) ?: image
        }
    }
}
