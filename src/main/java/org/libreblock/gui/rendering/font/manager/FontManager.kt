/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.gui.rendering.font.manager

import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import de.bixilon.kutil.profiler.stack.StackedProfiler.Companion.invoke
import org.libreblock.assets.AssetsManager
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.loader.FontLoader
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.font.renderer.Obfuscator
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.GlyphRenderer.Companion.isSuspicious
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.renderer.code.ObjectCodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.GlyphSheet
import org.libreblock.gui.rendering.font.types.PostInitFontType
import org.libreblock.gui.rendering.font.types.font.EmptyFont
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.gui.rendering.font.types.font.FontOptions
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.ceil

/** Holds the observers it puts on the profiles, so profiles outliving a render context do not keep its fonts alive. */
class FontManager(default: FontType? = null) : ObserverOwner {
    override val heldObservers = ObserverOwner.holder()

    /** Read by every thread that lays out text, replaced on the render thread */
    @Volatile
    private var fonts: Map<ResourceLocation, FontType> = if (default == null) emptyMap() else mapOf(FontLoader.DEFAULT to default)

    @Volatile
    var default: FontType = default ?: EmptyFont
        private set
    var language: () -> Translator? = { null }

    @Volatile
    var missingGlyph: CodePointRenderer = MissingGlyph.create(null)
        private set

    /** The white glyph on the glyph pages, null before the first build */
    @Volatile
    var whiteGlyph: TextureGlyph? = null
        private set
    val obfuscator = Obfuscator()
    var objects: ((ObjectComponent.ObjectSprite) -> CodePointRenderer)? = null
    private val obfuscatedReaches = Collections.synchronizedMap(WeakHashMap<FontType, MutableMap<ReachKey, TextLayout.Reach>>())
    private data class ReachKey(val width: Int, val bold: Boolean, val shadow: Boolean)

    /** The vertical reach of all glyphs that can take the place of an obfuscated [glyph] */
    fun obfuscatedReach(font: FontType, glyph: CodePointRenderer, bold: Boolean, shadow: Boolean): TextLayout.Reach {
        if (glyph.isSprite) return TextLayout.reach(glyph, bold, shadow)
        val key = ReachKey(ceil(glyph.advance).toInt(), bold, shadow)
        val cache = synchronized(obfuscatedReaches) { obfuscatedReaches.getOrPut(font) { HashMap() } }
        synchronized(cache) {
            cache[key]?.let { return it }
            var top = Float.POSITIVE_INFINITY
            var bottom = Float.NEGATIVE_INFINITY
            fun add(candidate: CodePointRenderer) {
                val reach = TextLayout.reach(candidate, bold, shadow)
                top = minOf(top, reach.top)
                bottom = maxOf(bottom, reach.bottom)
            }
            add(missingGlyph)
            val bucket = obfuscator.buckets(font)[key.width]
            if (bucket != null) for (candidate in bucket) {
                val drawn = if (font is Font) font.getFiltered(candidate).takeUnless { it === font.missing }
                else font[candidate]?.takeUnless { it === font.missingGlyph || it.isSuspicious() }
                add(drawn ?: missingGlyph)
            }
            return TextLayout.Reach(top, bottom).also { cache[key] = it }
        }
    }

    /** Lets go of the textures of object sprites that no longer fit the session and the packs */
    var syncObjects: () -> Unit = {}

    fun getObject(sprite: ObjectComponent.ObjectSprite): CodePointRenderer = when (val glyph = objects?.invoke(sprite)) {
        null -> ObjectCodePointRenderer(emptyList())
        ObjectCodePointRenderer.MISSING -> missingGlyph
        else -> glyph
    }

    /** The font of [name]: the default font without a name, the missing font for unknown and failed fonts */
    fun resolve(name: ResourceLocation?): FontType = this[name] ?: default

    /** The glyph drawn for [codePoint] of [text]; object contents use their sprite font */
    fun glyph(text: TextComponent, codePoint: Int, font: FontType = resolve(text.font)): CodePointRenderer {
        if (text is ObjectComponent) return getObject(text.sprite)
        return glyph(font, codePoint)
    }

    fun glyph(font: FontType, codePoint: Int): CodePointRenderer = font[codePoint] ?: missingGlyph

    /** A random glyph of the same width for obfuscated text, from the random of [font], or [glyph] itself for objects, sprites and spaces */
    fun obfuscate(text: TextComponent, font: FontType, codePoint: Int, glyph: CodePointRenderer): CodePointRenderer = if (text is ObjectComponent) glyph else obfuscate(font, codePoint, glyph)

    fun obfuscate(font: FontType, codePoint: Int, glyph: CodePointRenderer): CodePointRenderer {
        if (glyph.isSprite) return glyph
        return obfuscator.replace(font, codePoint, glyph) ?: missingGlyph
    }

    /** Every code point maps to the missing glyph */
    @Volatile
    var missing: FontType = EmptyFont
        private set

    /** Whether the last load left no default font, as when it ran out of memory */
    val failed get() = default === missing

    /** The build of the current fonts, closed when they are replaced or by [close] */
    private var current: FontBuild? = null
    var options: Set<FontOptions> = emptySet()
        set(value) {
            field = value
            interrupted = false
            try {
                for (font in fonts.values) (font as? Font)?.update(value)
            } catch (error: Exception) {
                interrupted = true
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not update the fonts to $value: $error" }
            }
            current?.clear()
            obfuscatedReaches.clear()
        }

    /** Whether a glyph that failed to load ended the last options change: the fonts after it keep the old options and the GUI scale stays */
    @Volatile
    var interrupted = false
        private set

    /** The glyph pages of every font, those of all its providers, in creation order */
    fun sheets(): Map<ResourceLocation, List<GlyphSheet>> = fonts.mapValues { (_, font) -> (font as? Font)?.providers?.flatMap { it.type.sheets() }?.distinct()?.sortedBy { it.order } ?: emptyList() }

    /** The font of a text; unknown and failed fonts are the missing font */
    operator fun get(name: ResourceLocation?): FontType? = if (name == null) null else fonts[name] ?: missing

    /** Builds every font of [assets], decodes its glyph pages and assigns them their layers; needs no GL context */
    fun build(context: RenderContext, assets: AssetsManager, latch: AbstractLatch? = null): FontBuild {
        val build = FontBuild(assets, context.textures.font)
        try {
            val resolved = FontLoader.resolveFonts(FontLoader.definitions(assets), latch, options, build.missingGlyph) { it.factory.build(build, it.data) }
            if (FontLoader.DEFAULT !in resolved) throw IllegalStateException("The default font is missing or failed to load!")
            build.fonts = resolved
            context.textures.font.prepare(build.pages)
            (build.missingGlyph as? TextureGlyph)?.updateArray()
            build.whiteGlyph.updateArray()
            val postInit = SimpleLatch(0)
            for (font in build.fonts.values) (font as? PostInitFontType)?.postInit(postInit)
        } catch (error: Throwable) {
            build.close()
            throw error
        }
        return build
    }

    /**
     * Makes [build] current once [upload] put its pages on the texture array; closes the previous build afterwards.
     * When anything before that throws, [build] is closed and the previous build stays current.
     */
    private fun set(build: FontBuild, upload: () -> Unit) {
        val previous = current
        val default: FontType?
        try {
            // the options can change while a build runs
            for (font in build.fonts.values) (font as? Font)?.update(options)
            default = build.fonts[FontLoader.DEFAULT]
            upload()
        } catch (error: Throwable) {
            if (build !== previous) build.close()
            throw error
        }
        current = build
        missingGlyph = build.missingGlyph
        whiteGlyph = build.whiteGlyph
        missing = build.missing
        fonts = build.fonts
        this.default = default ?: build.missing
        obfuscatedReaches.clear()
        interrupted = false
        if (default == null) Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "The default font is missing or failed to load!" }
        if (previous !== build) previous?.close()
    }

    /** Frees the native resources of the current fonts, when the renderer shuts down; their glyphs draw as the missing glyph afterwards */
    fun close() {
        current?.close()
    }

    /** Uploads the glyph pages of [build] and makes its fonts the current ones, on the render thread; a build that fails to upload is closed and the current fonts stay */
    fun use(context: RenderContext, build: FontBuild) {
        set(build) { context.profiler("font upload") { context.textures.font.swap(build.pages) } }
        context.fontRevision++
    }

    companion object {

        fun options(uniform: Boolean, japanese: Boolean) = buildSet {
            if (uniform) add(FontOptions.UNIFORM)
            if (japanese) add(FontOptions.JAPANESE_VARIANTS)
        }

        fun create(context: RenderContext, latch: AbstractLatch): FontManager {
            val manager = FontManager()
            val objects = ObjectCodePointRenderer.Provider(context)
            manager.objects = objects::get
            manager.syncObjects = objects::sync
            manager.language = { context.session?.languageOrNull ?: context.environmentOrNull?.let { ScreenText.client(it.assets, it.profiles.eros.general.language) } }
            val profile = context.environment.profiles.gui
            manager.options = options(profile.forceUnicodeFont, profile.japaneseGlyphVariants)
            val build = manager.build(context, context.environment.assets, latch)
            manager.set(build) { context.textures.font.replace(build.pages) }
            profile::forceUnicodeFont.observe(manager) { manager.options = options(it, profile.japaneseGlyphVariants); context.fontRevision++ }
            profile::japaneseGlyphVariants.observe(manager) { manager.options = options(profile.forceUnicodeFont, it); context.fontRevision++ }

            return manager
        }
    }
}
