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
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.loader.FontLoader
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.font.renderer.Obfuscator
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.renderer.code.ObjectCodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.PostInitFontType
import org.libreblock.gui.rendering.font.types.font.EmptyFont
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.gui.rendering.font.types.font.FontOptions
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class FontManager(default: FontType? = null) {
    private var fonts: Map<ResourceLocation, FontType> = if (default == null) emptyMap() else mapOf(FontLoader.DEFAULT to default)
    var default: FontType = default ?: EmptyFont
        private set
    var language: () -> Translator? = { null }
    var missingGlyph: CodePointRenderer = MissingGlyph.create(null)
        private set
    val obfuscator = Obfuscator()
    var objects: ((ObjectComponent.ObjectSprite) -> CodePointRenderer)? = null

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

    /** A random glyph of the same width for obfuscated text, or [glyph] itself for sprites and spaces */
    fun obfuscate(font: FontType, codePoint: Int, glyph: CodePointRenderer): CodePointRenderer {
        if (glyph.isSprite) return glyph
        return obfuscator.replace(font, codePoint, glyph) ?: missingGlyph
    }

    /** Every code point maps to the missing glyph */
    var missing: FontType = EmptyFont
        private set

    /** Whether the last load left no default font, as when it ran out of memory */
    val failed get() = default === missing
    var options: Set<FontOptions> = emptySet()
        set(value) {
            field = value
            for (font in fonts.values) (font as? Font)?.update(value)
        }

    fun postInit(latch: AbstractLatch) {
        (missingGlyph as? TextureGlyph)?.updateArray()
        for (font in fonts.values) (font as? PostInitFontType)?.postInit(latch)
    }

    /** The font of a text; unknown and failed fonts are the missing font */
    operator fun get(name: ResourceLocation?): FontType? = if (name == null) null else fonts[name] ?: missing

    fun load(context: RenderContext, latch: AbstractLatch?) {
        missingGlyph = MissingGlyph.create(context.textures.font)
        missing = Font(emptyList(), missingGlyph)
        val definitions = FontLoader.definitions(context.environment.assets)
        val resolved = FontLoader.resolve(definitions, latch) { it.factory.build(context, this, it.data) }
        fonts = resolved.mapValues { (_, providers) -> Font(providers, missingGlyph, options) }
        default = fonts[FontLoader.DEFAULT] ?: missing.also { Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "The default font is missing or failed to load!" } }
    }

    /** Rebuilds every font and its glyph textures from the current assets, on the render thread */
    fun reload(context: RenderContext) {
        val latch = SimpleLatch(1)
        context.textures.font.clear()
        load(context, latch)
        context.textures.font.load(latch)
        context.textures.font.upload(latch)
        postInit(latch)
        latch.dec()
        latch.await()
        context.fontRevision++
    }

    companion object {

        fun options(uniform: Boolean, japanese: Boolean) = buildSet {
            if (uniform) add(FontOptions.UNIFORM)
            if (japanese) add(FontOptions.JAPANESE_VARIANTS)
        }

        fun create(context: RenderContext, latch: AbstractLatch): FontManager {
            val manager = FontManager()
            manager.objects = ObjectCodePointRenderer.Provider(context)::get
            manager.language = { context.session?.languageOrNull ?: context.environmentOrNull?.let { ScreenText.client(it.assets, it.profiles.eros.general.language) } }
            val profile = context.environment.profiles.gui
            manager.options = options(profile.forceUnicodeFont, profile.japaneseGlyphVariants)
            manager.load(context, latch)
            profile::forceUnicodeFont.observe(manager) { manager.options = options(it, profile.japaneseGlyphVariants); context.fontRevision++ }
            profile::japaneseGlyphVariants.observe(manager) { manager.options = options(profile.forceUnicodeFont, it); context.fontRevision++ }

            return manager
        }
    }
}
