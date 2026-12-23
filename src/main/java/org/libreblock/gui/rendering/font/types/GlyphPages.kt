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

package org.libreblock.gui.rendering.font.types

import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import java.util.Collections
import java.util.IdentityHashMap

/** The pages of [atlas] one font rendered glyphs into since the atlas was last rebuilt, at [epoch] */
class GlyphPages(val atlas: DynamicGlyphAtlas) {
    private val pages: MutableSet<Texture> = Collections.newSetFromMap(IdentityHashMap())
    private var epoch = 0

    fun sheets(): List<GlyphSheet> {
        val epoch = atlas.epoch()
        val current = synchronized(this) {
            rebuilt(epoch)
            if (pages.isEmpty()) return emptyList()
            Collections.newSetFromMap(IdentityHashMap<Texture, Boolean>()).apply { addAll(pages) }
        }
        return atlas.sheets().filter { it.texture in current }
    }

    /** Forgets the pages of earlier builds once the atlas was rebuilt at [epoch]: its glyphs are rendered again, maybe into other pages; under the lock of this */
    private fun rebuilt(epoch: Int) {
        if (epoch <= this.epoch) return
        pages.clear()
        this.epoch = epoch
    }

    /** Notes the page of [glyph], added to the atlas at [epoch]; a glyph of a build that is gone already is not noted */
    fun track(glyph: CodePointRenderer, epoch: Int): CodePointRenderer {
        if (glyph !is TextureGlyph) return glyph
        synchronized(this) {
            rebuilt(epoch)
            if (epoch == this.epoch) pages += glyph.texture
        }
        return glyph
    }
}
