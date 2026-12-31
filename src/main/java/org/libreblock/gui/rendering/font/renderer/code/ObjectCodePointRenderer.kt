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
package org.libreblock.gui.rendering.font.renderer.code

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.assets.session.packRevision
import org.libreblock.data.entities.entities.player.properties.ResolvableProfile
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.renderer.properties.FormattingProperties.LAYER_MAIN
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.loader.SpriteTextureLoader
import org.libreblock.gui.rendering.system.base.texture.skin.ExpiringCache
import org.libreblock.gui.rendering.system.base.texture.skin.PlayerSkin
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.atlas.BuiltTextureAtlas
import org.libreblock.gui.rendering.textures.atlas.EarlyAtlases
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.textures.atlas.TextureLookups
import org.libreblock.gui.rendering.font.types.empty.EmptyCodeRenderer
import java.lang.ref.WeakReference
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Future
import kotlin.time.Duration.Companion.minutes

/** One 8 × 8 sprite glyph of an `object` text component, made of texture layers drawn over each other. */
class ObjectCodePointRenderer(
    private val layers: List<Layer>,
    private val loading: Boolean = false,
    /** What it is [loading], after which another glyph takes its place */
    private val source: Future<*>? = null,
) : CodePointRenderer {
    override val advance get() = SIZE
    override val isSprite get() = true
    override val topOffset get() = -1.0f
    override val quadWidth get() = SIZE
    override val quadHeight get() = SIZE

    override fun render(position: Vec2f, properties: TextRenderProperties, color: RGBAColor, shadow: RGBAColor?, bold: Boolean, italic: Boolean, scale: Float, consumer: CharVertexConsumer, options: GUIVertexOptions?) {
        val y = position.y + properties.charSpacing.top * scale
        if (shadow != null) {
            consumer.layer(0.0f)
            render(position.x + shadowOffset * scale, y + shadowOffset * scale, shadow, scale, consumer, options)
        }
        consumer.layer(if (shadow != null) LAYER_MAIN else 0.0f)
        render(position.x, y, color, scale, consumer, options)
    }

    /** Whether anything shows yet */
    val drawn get() = layers.any { it.ready }

    /** Whether a layer or skin still waits for its texture; such a glyph has to be drawn again later. */
    val pending get() = loading && source?.isDone != true || layers.any { !it.ready }

    private fun render(x: Float, y: Float, color: RGBAColor, scale: Float, consumer: CharVertexConsumer, options: GUIVertexOptions?) {
        val start = Vec2f(x, y + topOffset * scale)
        val end = Vec2f(x + SIZE * scale, y + (topOffset + SIZE) * scale)
        for (layer in layers) {
            if (!layer.ready) continue
            consumer.addChar(start, end, layer.texture, layer.uvStart, layer.uvEnd, 0.0f, 0.0f, color, options)
        }
    }

    /** A region of a texture, in fractions of the image; a static texture maps them into its array layer. */
    class Layer(val texture: ShaderTexture, private val start: Vec2f, private val end: Vec2f) {
        val ready
            get() = when (texture) {
                is DynamicTexture -> texture.state == DynamicTextureState.LOADED
                is Texture -> texture.uploaded
                else -> true
            }
        val uvStart get() = if (texture is Texture) texture.transformUV(start) else start
        val uvEnd get() = if (texture is Texture) texture.transformUV(end) else end
    }

    /**
     * Resolves object sprites against the client's atlases and skin cache, for any thread; unknown atlases give the missing glyph.
     * Those of a session are shared with everything else drawn from its atlases. On the menus and while joining they are textures of their own,
     * which are freed once the packs, the atlases or the session change.
     */
    class Provider(private val context: RenderContext) {
        private val players = ExpiringCache<PlayerKey, PlayerEntry>(5.minutes, PLAYER_CACHE_SIZE)

        /** By what they resolve to: servers can name any number of sprites that are missing. Those of a session are kept by its atlases. */
        private val cache: MutableMap<Pair<TextureAtlasType, ResourceLocation>, CodePointRenderer> = HashMap()

        /** Whether any glyph was made from [source] */
        private var given = false
        private var source: Source? = null

        /** The textures [cache] owns */
        private var owned: MutableSet<Texture> = HashSet()

        /** The atlases of the next join that glyphs of [cache] were made with, empty when there were none; null as long as no glyph asked for them */
        private var used: WeakReference<TextureAtlasRegistry>? = null

        private data class PlayerKey(val profile: ResolvableProfile, val hat: Boolean)
        private class PlayerEntry(var future: CompletableFuture<PlayerSkin?>? = null, var done: Boolean = false, var glyph: CodePointRenderer = EMPTY)

        /** What the cached glyphs were made from; [shared] when the [atlases] are those of the session */
        private data class Source(val shared: Boolean, val atlases: TextureAtlasRegistry?, val gui: BuiltTextureAtlas?, val packs: Any?, val generation: Int)

        private fun source(): Source {
            val textures = context.textures
            val atlases = textures.atlases
            val generation = textures.static.sessionGeneration
            val assets = context.environmentOrNull?.assets
            val current = atlases != null && (atlases.assets == null || atlases.assets === assets)
            if (current && context.sessionOrPreparing != null) return Source(true, atlases, null, null, generation)
            return Source(false, atlases.takeIf { current }, textures.gui, assets?.packRevision, generation)
        }

        /** Whether the atlases made for the next join are others than the [used] ones; those stay in use until there are new ones. */
        private fun renewed(early: Lazy<Future<EarlyAtlases>?>): Boolean {
            val used = used ?: return false
            val prepared = prepared(early.value) ?: return false
            return prepared !== used.get()
        }

        private fun coming(early: Future<EarlyAtlases>?) = early != null && (!early.isDone || early.isCancelled)

        private fun prepared(early: Future<EarlyAtlases>?) = if (early == null || coming(early)) null else runCatching { early.get() }.getOrNull()?.registry

        /**
         * Drops the glyphs made from what is not current any more, in every frame and before a join uploads its textures. Those of them that wait for their upload do not get one,
         * the layers of the others are freed in the next frame, which draws the cached GUI again.
         */
        @Synchronized
        fun sync() = sync(early())

        /** One look at the atlases of the next join, which can change at any time */
        private fun early() = lazy(LazyThreadSafetyMode.NONE) { context.textures.early() }

        private fun sync(early: Lazy<Future<EarlyAtlases>?>) {
            val source = source()
            if (source == this.source && !renewed(early)) return
            this.source = source
            used = null
            if (!given) return
            given = false
            cache.clear()
            val owned = owned
            this.owned = HashSet()
            val static = context.textures.static
            static.withdraw(owned)
            context.queue += { if (owned.isEmpty()) static.redraw() else static.remove(owned) }
        }

        @Synchronized // the atlases change while a join lays out its HUD and the menu is drawn
        operator fun get(sprite: ObjectComponent.ObjectSprite): CodePointRenderer {
            val early = early()
            sync(early)
            if (sprite is ObjectComponent.AtlasSprite) {
                val source = source!!
                val glyph = (if (source.shared) shared(sprite, source.atlases!!) else own(sprite, source, early)) ?: return LOADING
                given = true
                return glyph
            }
            sprite as ObjectComponent.PlayerSprite
            val skins = context.textures.skinsOrNull ?: return EMPTY
            val profile = sprite.profile()
            val entry = players.getOrPut(PlayerKey(profile, sprite.hat)) { PlayerEntry() }
            val future = skins.lookup(profile, context.session?.tabList)
            val done = future.isDone
            if (entry.future === future && entry.done == done) return entry.glyph
            val resolved = if (done && !future.isCompletedExceptionally && !future.isCancelled) future.getNow(null) else null
            val texture = (resolved ?: skins.getDefault(profile))?.texture
            val layers = if (texture == null) emptyList() else listOfNotNull(
                Layer(texture, FACE_START, FACE_END),
                if (sprite.hat) Layer(texture, HAT_START, HAT_END) else null,
            )
            entry.glyph = ObjectCodePointRenderer(layers, !done, future)
            entry.future = future
            entry.done = done
            return entry.glyph
        }

        private fun shared(sprite: ObjectComponent.AtlasSprite, atlases: TextureAtlasRegistry): CodePointRenderer {
            val resolved = TextureLookups.resolveTextSprite(atlases.atlases, sprite.atlas, sprite.sprite)
            if (resolved !is TextureLookups.TextSpriteResolution.Sprite) return MISSING
            val glyphs = atlases.kept(this) { HashMap<Pair<TextureAtlasType, ResourceLocation>, CodePointRenderer>() }
            return glyphs.getOrPut(resolved.atlas to resolved.sprite.id) {
                if (resolved.atlas == TextureAtlasType.BLOCKS && resolved.sprite.id == MissingTexture.ID) return@getOrPut glyph(context.textures.debugTexture)
                glyph { context.textures.static.sprite(resolved.atlas, resolved.sprite.id) }
            }
        }

        /** [sprite] without the atlases of a session: from the GUI atlas of the menus or the atlases made for the next join; null while those are built. */
        private fun own(sprite: ObjectComponent.AtlasSprite, source: Source, early: Lazy<Future<EarlyAtlases>?>): CodePointRenderer? {
            val type = TextureAtlasType.byAtlasId(sprite.atlas) ?: return MISSING
            cache[type to sprite.sprite]?.let { return it } // stays while the atlases are only gone
            val atlas = source.gui?.takeIf { type == TextureAtlasType.GUI } ?: source.atlases?.get(type) ?: run {
                if (coming(early.value)) return null
                val prepared = prepared(early.value)
                used = WeakReference(prepared)
                prepared?.get(type)
            }
            val resolved = atlas?.get(sprite.sprite)
            val static = context.textures.static
            return cache.getOrPut(type to (resolved?.id ?: MissingTexture.ID)) {
                if (resolved == null || resolved.id == MissingTexture.ID) return@getOrPut glyph(context.textures.debugTexture) // one layer for every unknown id
                glyph { Texture(SpriteTextureLoader(type, resolved.id, resolved), static.mipmaps).also { owned += it; static.push(it) } }
            }
        }

        /** The glyph of an atlas sprite, whose texture is uploaded with the next frame when it is new. */
        private fun glyph(create: () -> Texture): CodePointRenderer {
            val texture = create()
            if (!texture.uploaded) context.queue += { context.textures.static.uploadLate() }
            return glyph(texture)
        }

        private fun glyph(texture: Texture) = ObjectCodePointRenderer(listOf(Layer(texture, START, END)))
    }

    companion object {
        private const val PLAYER_CACHE_SIZE = 256
        const val SIZE = 8.0f
        val MISSING = EmptyCodeRenderer(MissingGlyph.ADVANCE)
        private val EMPTY = ObjectCodePointRenderer(emptyList())
        private val LOADING = ObjectCodePointRenderer(emptyList(), loading = true)
        private val START = Vec2f(0.0f, 0.0f)
        private val END = Vec2f(1.0f, 1.0f)
        private val FACE_START = Vec2f(8.0f / 64, 8.0f / 64)
        private val FACE_END = Vec2f(16.0f / 64, 16.0f / 64)
        private val HAT_START = Vec2f(40.0f / 64, 8.0f / 64)
        private val HAT_END = Vec2f(48.0f / 64, 16.0f / 64)
    }
}
