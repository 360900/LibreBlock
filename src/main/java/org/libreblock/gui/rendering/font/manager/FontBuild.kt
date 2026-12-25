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

package org.libreblock.gui.rendering.font.manager

import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.types.DynamicGlyphAtlas
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.gui.rendering.system.base.texture.array.font.FontTextureArray
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/**
 * Fonts built from [assets] and the glyph pages they draw from, before they are uploaded; glyphs rendered on their first draw go to [array].
 * [close] frees the native resources of its fonts, once they are replaced, the renderer shuts down or the build is not used.
 */
class FontBuild(val assets: AssetsManager, val array: FontTextureArray) : AutoCloseable {
    private val _pages = ArrayList<Texture>()
    val pages: List<Texture> get() = synchronized(_pages) { _pages.toList() }

    /** The atlas of the glyphs of `unihex` providers, rendered on their first draw; its providers drop their glyphs together, when the options change or [array] is uploaded again */
    val atlas = DynamicGlyphAtlas(array)

    /** Like [atlas], of the glyphs of `ttf` providers */
    val intensity = DynamicGlyphAtlas(array, intensity = true)

    /** Drops the rendered glyphs of all providers */
    fun clear() {
        atlas.clear()
        intensity.clear()
    }

    val missingGlyph: CodePointRenderer = MissingGlyph.create(this)
    val whiteGlyph = MissingGlyph.white(this)
    val missing: FontType = Font(emptyList(), missingGlyph)
    var fonts: Map<ResourceLocation, FontType> = emptyMap()
        internal set

    operator fun plusAssign(page: Texture) {
        synchronized(_pages) { _pages += page }
    }

    private val resources = ArrayList<AutoCloseable>()

    /** Frees [resource] with this build */
    fun register(resource: AutoCloseable) {
        synchronized(resources) { resources += resource }
    }

    /**
     * Frees the native resources of every font of this build, then the glyph pixels its atlas keeps; their glyphs draw as the missing glyph afterwards.
     * Closing a font waits for the glyph it is rasterizing, so the atlas is only cleared once no glyph can be added to it any more.
     */
    override fun close() {
        val resources = synchronized(resources) { resources.toList().also { resources.clear() } }
        for (resource in resources) {
            try {
                resource.close()
            } catch (error: Throwable) {
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not close $resource: $error" }
            }
        }
        clear()
    }
}
