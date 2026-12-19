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
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.system.base.texture.data.TextureData
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.PalettedSheets
import org.libreblock.gui.rendering.textures.atlas.SpriteSourceRunner
import org.libreblock.gui.rendering.textures.atlas.TextureAssetAccess
import org.libreblock.gui.rendering.textures.atlas.TextureMetadataParser

/**
 * Recoloured armor trim layers. A base image and a palette together make one image, built the first time they are asked for and placed into a
 * shared sheet, or its own overflow texture when larger than a sheet; a resource reload discards and frees all of them, a session unload frees
 * them and the next request builds them again.
 *
 * Sheets are only written, pushed, loaded and uploaded on the render thread, in the order the images were placed: a sheet is loaded and
 * uploaded before the next image goes into it, and nothing queued for the textures of an earlier session touches them after it was unloaded.
 */
class TrimTextures(private val context: RenderContext) {
    private val trims = HashMap<Pair<ResourceLocation, ResourceLocation?>, Trim>()
    private val sheets = HashMap<ResourceLocation, Sheet>()
    private var placer = PalettedSheets()
    private var missing: Texture? = null

    /** The session generation of the static textures the cached trims were made for; none before the first request */
    private var generation = -1

    /** The texture of a trim image and its place in it; no [slot] for the standalone missing texture. */
    class Trim(val texture: Texture, val slot: PalettedSheets.Slot?)

    private class Sheet(val texture: Texture, val buffer: RGBA8Buffer)

    /** Forgets every trim and frees its textures on the render thread, after the updates already queued for them. */
    fun reload() = synchronized(trims) {
        val freed = sheets.values.mapTo(HashSet()) { it.texture }
        missing?.let { freed += it }
        forget()
        if (freed.isNotEmpty()) context.queue += { context.textures.static.remove(freed) }
    }

    private fun forget() {
        trims.clear()
        sheets.clear()
        placer = PalettedSheets()
        missing = null
    }

    /** Forgets the trims of an earlier session, whose textures its unload already freed. */
    private fun validate() {
        val current = context.textures.static.sessionGeneration
        if (current == generation) return
        forget()
        generation = current
    }

    /** Runs [action] on the render thread unless the session it was queued in has been unloaded since. */
    private fun queue(action: () -> Unit) {
        val generation = generation
        val static = context.textures.static
        context.queue += { if (static.sessionGeneration == generation) action() }
    }

    /** Pushes [texture] on the render thread and gives it its layer at once. */
    private fun upload(texture: Texture, prepare: () -> Unit = {}) = queue {
        prepare()
        val static = context.textures.static
        static.push(texture)
        static.load(null)
        static.upload(null)
    }

    private fun missing() = missing ?: Texture(MemoryLoader { MissingTexture.createImage() }, 0).also {
        missing = it
        upload(it)
    }

    operator fun get(base: ResourceLocation, palette: ResourceLocation?): Trim = synchronized(trims) {
        validate()
        trims.getOrPut(Pair(base, palette)) {
            val image = image(context.environment.assets, base, palette) ?: return@getOrPut Trim(missing(), null)
            val slot = placer.place(image.size.x, image.size.y)
            val existing = sheets[slot.texture]
            if (existing != null) {
                queue {
                    existing.buffer.put(image, Vec2i(0, 0), Vec2i(slot.x, slot.y), image.size)
                    if (existing.texture.uploaded) {
                        // the upload let go of the data
                        existing.texture.data = TextureData(existing.buffer)
                        context.textures.static.update(existing.texture)
                    }
                }
                return@getOrPut Trim(existing.texture, slot)
            }
            val buffer = RGBA8Buffer(Vec2i(slot.textureWidth, slot.textureHeight))
            val texture = Texture(MemoryLoader { buffer }, 0)
            sheets[slot.texture] = Sheet(texture, buffer)
            upload(texture) { buffer.put(image, Vec2i(0, 0), Vec2i(slot.x, slot.y), image.size) }
            Trim(texture, slot)
        }
    }

    /**
     * Copies of the shared sheets as they were last written, by id; overflow textures are left out. The lock guards the map, which [get] and
     * [reload] also change from other threads; call this on the render thread, the only one writing the sheets' pixels, so a copy is never torn.
     */
    fun sheets(): Map<ResourceLocation, RGBA8Buffer> = synchronized(trims) { sheets.filterKeys { it.path.startsWith("paletted/atlas_") }.mapValues { it.value.buffer.copy() } }

    /** The trim texture in place of the [layer] texture its model was built with; null until both hold a layer. */
    fun override(trim: MountEquipment.TrimTexture): SkeletalInstance.TextureOverride? {
        val prepared = this[trim.base, trim.palette]
        val texture = prepared.texture.takeIf { it.uploaded } ?: return null
        val layer = context.textures.static[trim.layer]?.takeIf { it.uploaded } ?: return null
        return override(texture, prepared.slot, texture.transformUV(Vec2f(1.0f, 1.0f)), layer.transformUV(Vec2f(1.0f, 1.0f)))
    }

    companion object {
        /** Maps the uv of a mesh drawn with a layer whose (1, 1) is [from] into [slot] of [texture], whose (1, 1) is [end]; without a slot the uv keeps its fraction. */
        fun override(texture: ShaderTexture, slot: PalettedSheets.Slot?, end: Vec2f, from: Vec2f): SkeletalInstance.TextureOverride {
            if (slot == null) return SkeletalInstance.TextureOverride(texture, Vec2f(end.x / from.x, end.y / from.y))
            val start = Vec2f(slot.u(0.0f), slot.v(0.0f))
            return SkeletalInstance.TextureOverride(texture, Vec2f(end.x * (slot.u(1.0f) - start.x) / from.x, end.y * (slot.v(1.0f) - start.y) / from.y), Vec2f(end.x * start.x, end.y * start.y))
        }

        fun palette(id: ResourceLocation) = ResourceLocation(id.namespace, "textures/palettes/${id.path}.png")

        /**
         * The image of [base], recoloured from its base palette to [palette]. It stays as it is without a palette, without a `palette`
         * metadata section, with a palette file missing or with palettes of different sizes. Null when the base image is missing or any of the
         * files cannot be read or decoded, so the caller caches the missing texture once instead of failing on every request.
         */
        fun image(assets: AssetsManager, base: ResourceLocation, palette: ResourceLocation?): RGBA8Buffer? = try {
            recolour(assets, base, palette)
        } catch (error: Exception) {
            null
        }

        private fun recolour(assets: AssetsManager, base: ResourceLocation, palette: ResourceLocation?): RGBA8Buffer? {
            val resource = TextureAssetAccess.getTopWithMeta(assets, base) ?: return null
            val image = TextureAssetAccess.decodePngRgba(resource.data)
            if (palette == null) return image
            val key = TextureMetadataParser.parsePaletteSection(resource.meta)?.basePalette ?: return image
            val from = TextureAssetAccess.getTopBytes(assets, palette(key))?.let(TextureAssetAccess::decodePngRgba) ?: return image
            val to = TextureAssetAccess.getTopBytes(assets, palette(palette))?.let(TextureAssetAccess::decodePngRgba) ?: return image
            return SpriteSourceRunner.applyPalette(image, from, to) ?: image
        }
    }
}
