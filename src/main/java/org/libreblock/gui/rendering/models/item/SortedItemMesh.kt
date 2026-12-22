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

import de.bixilon.kmath.mat.mat4.f.Mat4f
import org.libreblock.gui.rendering.chunk.sorting.TranslucentSorting
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.MeshStates

/** An item mesh whose translucent quads are reordered back to front for the view of each draw. */
class SortedItemMesh(
    private val inner: Mesh,
    private val baseIndices: IntArray,
    centres: FloatArray,
    translucent: BooleanArray,
) : Mesh(inner.buffer) {
    private val count = translucent.size
    private val perQuad = baseIndices.size / count
    private val slots: IntArray
    private val centres: FloatArray
    private val indices = IntArray(baseIndices.size)
    private val order = IntArray(count) { it }
    private val uploadedOrder = IntArray(count) { it }
    private val lastView = FloatArray(16)
    private var hasView = false
    private var cameraX = 0.0f
    private var cameraY = 0.0f
    private var cameraZ = 0.0f

    init {
        require(count > 0) { "A sorted item mesh needs at least one quad" }
        require(centres.size == count * 3) { "Expected ${count * 3} centre floats, got ${centres.size}" }
        require(baseIndices.size % count == 0) { "${baseIndices.size} indices do not divide into $count quads" }
        var slotCount = 0
        for (index in 0 until count) if (translucent[index]) slotCount++
        slots = IntArray(slotCount)
        this.centres = FloatArray(slotCount * 3)
        var slot = 0
        for (index in 0 until count) {
            if (!translucent[index]) continue
            slots[slot] = index
            this.centres[slot * 3] = centres[index * 3]
            this.centres[slot * 3 + 1] = centres[index * 3 + 1]
            this.centres[slot * 3 + 2] = centres[index * 3 + 2]
            slot++
        }
    }

    /** Orders the translucent quads for [view] and draws the mesh; [view] maps item space into camera space. */
    fun draw(view: Mat4f) {
        check(state == MeshStates.LOADED) { "Invalid mesh state: $state" }
        if (slots.isNotEmpty() && (!hasView || !sameView(view))) {
            saveView(view)
            hasView = true
            if (cameraInItemSpace(view)) sort()
        }
        inner.draw()
    }

    private fun sameView(view: Mat4f): Boolean {
        var index = 0
        for (row in 0 until 4) {
            for (column in 0 until 4) {
                if (lastView[index++] != view[row, column]) return false
            }
        }
        return true
    }

    private fun saveView(view: Mat4f) {
        var index = 0
        for (row in 0 until 4) {
            for (column in 0 until 4) {
                lastView[index++] = view[row, column]
            }
        }
    }

    /** Solves the affine [view] for the camera origin in item space, returning false for a singular transform. */
    private fun cameraInItemSpace(view: Mat4f): Boolean {
        val a00 = view[0, 0]; val a01 = view[0, 1]; val a02 = view[0, 2]; val tx = view[0, 3]
        val a10 = view[1, 0]; val a11 = view[1, 1]; val a12 = view[1, 2]; val ty = view[1, 3]
        val a20 = view[2, 0]; val a21 = view[2, 1]; val a22 = view[2, 2]; val tz = view[2, 3]
        val determinant = a00 * (a11 * a22 - a12 * a21) - a01 * (a10 * a22 - a12 * a20) + a02 * (a10 * a21 - a11 * a20)
        if (determinant == 0.0f) return false
        val inverse = 1.0f / determinant
        val i00 = (a11 * a22 - a12 * a21) * inverse
        val i01 = (a02 * a21 - a01 * a22) * inverse
        val i02 = (a01 * a12 - a02 * a11) * inverse
        val i10 = (a12 * a20 - a10 * a22) * inverse
        val i11 = (a00 * a22 - a02 * a20) * inverse
        val i12 = (a02 * a10 - a00 * a12) * inverse
        val i20 = (a10 * a21 - a11 * a20) * inverse
        val i21 = (a01 * a20 - a00 * a21) * inverse
        val i22 = (a00 * a11 - a01 * a10) * inverse
        cameraX = -(i00 * tx + i01 * ty + i02 * tz)
        cameraY = -(i10 * tx + i11 * ty + i12 * tz)
        cameraZ = -(i20 * tx + i21 * ty + i22 * tz)
        return true
    }

    private fun sort() {
        val sorted = TranslucentSorting.order(centres, cameraX, cameraY, cameraZ)
        for (index in 0 until count) order[index] = index
        for (slot in slots.indices) order[slots[slot]] = slots[sorted[slot]]
        if (order.contentEquals(uploadedOrder)) return
        for (index in 0 until count) {
            val quad = order[index]
            baseIndices.copyInto(indices, index * perQuad, quad * perQuad, (quad + 1) * perQuad)
        }
        buffer.updateIndices(indices)
        order.copyInto(uploadedOrder)
    }

    override fun load() {
        inner.load()
        state = inner.state
    }

    override fun unload() {
        inner.unload()
        state = inner.state
    }

    override fun drop() {
        inner.drop()
        state = inner.state
    }

    override fun dispose() {
        inner.dispose()
        state = inner.state
    }

    override fun draw() = inner.draw()
}
