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


package org.libreblock.gui.rendering.font.types.font

import de.bixilon.kutil.latch.AbstractLatch
import it.unimi.dsi.fastutil.ints.Int2ObjectMap
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import it.unimi.dsi.fastutil.ints.IntArrayList
import it.unimi.dsi.fastutil.ints.IntList
import it.unimi.dsi.fastutil.ints.IntOpenHashSet
import it.unimi.dsi.fastutil.ints.IntSet
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.GlyphRenderer.Companion.isSuspicious
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.PostInitFontType
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import kotlin.math.ceil

/**
 * A resolved font: its providers in priority order, followed by the missing glyph
 */
class Font(
    val providers: List<FontProvider>,
    val missing: CodePointRenderer,
    options: Set<FontOptions> = emptySet(),
    selection: Selection? = null,
) : PostInitFontType {
    /** The providers left after pruning and the first glyph of every code point */
    class Selection internal constructor(
        internal val active: List<FontType>,
        internal val glyphs: Int2ObjectMap<CodePointRenderer>,
    )

    @Volatile
    private var glyphs: Int2ObjectMap<CodePointRenderer> = Int2ObjectOpenHashMap()

    @Volatile
    private var filtered: Int2ObjectMap<CodePointRenderer> = Int2ObjectOpenHashMap()
    private var prepared: Set<FontOptions>? = null

    /** The providers that are active and first for at least one code point */
    var active: List<FontType> = emptyList()
        private set

    /** Code points by the ceiled advance of their glyph, without missing glyphs */
    @Volatile
    var widths: Int2ObjectMap<IntList> = Int2ObjectOpenHashMap()
        private set

    init {
        apply(options, selection)
        if (selection != null) prepared = options.toSet()
    }

    /** Selects the glyphs for [options] again; when loading one fails, every code point is the missing glyph until the next update. */
    @Synchronized
    fun update(options: Set<FontOptions>) {
        if (options == prepared) return
        prepared = null
        apply(options, null)
    }

    private fun apply(options: Set<FontOptions>, selection: Selection?) {
        glyphs = Int2ObjectOpenHashMap()
        filtered = Int2ObjectOpenHashMap()
        widths = Int2ObjectOpenHashMap()
        active = emptyList()
        val selected = selection ?: select(providers, options)
        val glyphs = selected.glyphs
        val active = selected.active
        val widths = Int2ObjectOpenHashMap<IntList>()
        for (entry in glyphs.int2ObjectEntrySet()) {
            val glyph = entry.value
            if (glyph !== missing) widths.computeIfAbsent(ceil(glyph.advance).toInt()) { IntArrayList() }.add(entry.intKey)
        }

        val filtered = Int2ObjectOpenHashMap<CodePointRenderer>()
        for (entry in glyphs.int2ObjectEntrySet()) {
            if (!entry.value.isSuspicious()) continue
            filtered[entry.intKey] = active.firstNotNullOfOrNull { provider -> glyph(provider, entry.intKey)?.takeUnless { it.isSuspicious() } } ?: missing
        }

        this.glyphs = glyphs
        this.filtered = filtered
        this.widths = widths
        this.active = active
    }

    private fun glyph(provider: FontType, codePoint: Int): CodePointRenderer? = try {
        provider[codePoint]
    } catch (error: Exception) {
        Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not load glyph U+${codePoint.toString(16).uppercase()} of $provider: $error" }
        null
    }

    override fun postInit(latch: AbstractLatch) {
        for (provider in providers) (provider.type as? PostInitFontType)?.postInit(latch)
    }

    override fun get(codePoint: Int): CodePointRenderer = glyphs[codePoint] ?: missing

    override val codePoints: IntSet get() = glyphs.keys
    override val missingGlyph: CodePointRenderer get() = missing

    /** The first glyph that has an advance that is not suspicious */
    fun getFiltered(codePoint: Int): CodePointRenderer = filtered[codePoint] ?: get(codePoint)

    companion object {
        /** Loads the glyph of the first provider that has it for every code point but the space, whatever the filters say. */
        fun load(providers: List<FontProvider>) {
            val loaded = IntOpenHashSet()
            loaded.add(' '.code)
            for (provider in providers) {
                val iterator = provider.type.codePoints.iterator()
                while (iterator.hasNext()) {
                    val codePoint = iterator.nextInt()
                    if (codePoint !in loaded && provider.type[codePoint] != null) loaded.add(codePoint)
                }
            }
        }

        /** Selects the glyphs of the active providers for [options]; throws when a glyph fails to load. */
        fun select(providers: List<FontProvider>, options: Set<FontOptions>): Selection {
            val selected = providers.filter { it.isActive(options) }.map { it.type }
            val codePoints = IntOpenHashSet()
            for (provider in selected) codePoints.addAll(provider.codePoints)

            val used = BooleanArray(selected.size)
            val glyphs = Int2ObjectOpenHashMap<CodePointRenderer>(codePoints.size)
            val iterator = codePoints.iterator()
            while (iterator.hasNext()) {
                val codePoint = iterator.nextInt()
                for ((index, provider) in selected.withIndex()) {
                    val glyph = provider[codePoint] ?: continue
                    used[index] = true
                    glyphs[codePoint] = glyph
                    break
                }
            }
            return Selection(selected.filterIndexed { index, _ -> used[index] }, glyphs)
        }
    }
}
