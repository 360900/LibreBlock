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

package org.libreblock.gui.rendering.models.item

import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.mesh.GuiCacheCheck
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray

/**
 * The GUI quads of item resolutions, kept while the item models and [textures] stay the same: resolutions of equal identity draw identically.
 * An item can have thousands of quads, so they are limited by memory, too.
 */
class GuiItemQuads(limit: Int = LIMIT, weight: Int = minOf(Runtime.getRuntime().maxMemory() / HEAP_SHARE, BYTES).toInt(), private val textures: () -> Int = { 0 }) {
    private val entries = WeightedCache<List<Any?>, Entry>(limit, weight) { it.bytes }
    private var revision = 0

    val size get() = synchronized(entries) { entries.size }
    val bytes get() = synchronized(entries) { entries.total }

    /** One quad in unit cell space: x and y of each corner run from 0 to 1 over the cell. */
    class Quad(val positions: FloatArray, val uv: PackedUVArray, val texture: ShaderTexture, val tint: RGBAColor, val glint: Int, val glintUV: FloatArray?)

    private class Entry(val state: ItemRenderState, val quads: List<Quad>) {
        val bytes = ENTRY_BYTES + quads.sumOf { if (it.glintUV == null) QUAD_BYTES else QUAD_BYTES + GLINT_BYTES }

        /** The layers are the same drawing: a guard for states whose identity leaves something out. */
        fun draws(other: ItemRenderState): Boolean {
            if (state.oversizedInGui != other.oversizedInGui || state.context != other.context || state.layers.size != other.layers.size) return false
            for (index in state.layers.indices) {
                val a = state.layers[index]
                val b = other.layers[index]
                if (a.quads !== b.quads || a.special != b.special || a.specialModel != b.specialModel || a.glint != b.glint || a.guiLight != b.guiLight || !a.tints.contentEquals(b.tints)) return false
            }
            return true
        }
    }

    /** The quads of [state], made with [create] unless they are kept. */
    fun get(state: ItemRenderState, create: () -> List<Quad>): List<Quad> {
        if (GuiCacheCheck.bypass) return create()
        val revision = textures() // before the quads are made: textures that move meanwhile count for the next drawing
        // screens and HUD elements are prepared on several threads
        synchronized(entries) {
            if (this.revision != revision) {
                entries.clear()
                this.revision = revision
            }
            entries[state.identity]?.takeIf { it.draws(state) }?.let { return it.quads }
        }
        val quads = create()
        synchronized(entries) { if (this.revision == revision) entries[state.identity] = Entry(state, quads) }
        return quads
    }

    fun clear() = synchronized(entries) { entries.clear() }

    companion object {
        private const val LIMIT = 1024

        /** At most this part of the heap, and no more than [BYTES] */
        private const val HEAP_SHARE = 32
        private const val BYTES = 64L shl 20
        private const val ENTRY_BYTES = 256

        /** Positions, texture coordinates and the objects around them */
        private const val QUAD_BYTES = 144
        private const val GLINT_BYTES = 48

        /** Whether [state] names the model nodes it came from; a bare list of layers does not. */
        fun keyed(state: ItemRenderState) = state.identity.size > state.layers.size
    }
}
