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

package org.libreblock.gui.rendering.chunk.transparency

import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.entities.model.code.ModelDrawFeature
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.system.base.PolygonModes
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** rendering/terrain rules 87 and 94 to 100, rendering/shaders-core test vectors of the OIT stages. */
class ImprovedTransparencyTest {

    private fun assertVec(expected: Vec4f, actual: Vec4f?) {
        actual!!
        for ((e, a) in listOf(expected.x to actual.x, expected.y to actual.y, expected.z to actual.z, expected.w to actual.w)) assertEquals(e, a, 1.0e-5f)
    }

    @Test
    fun `active only with the option on and wireframe terrain off`() {
        assertTrue(ImprovedTransparency.active(true, PolygonModes.FILL))
        assertFalse(ImprovedTransparency.active(true, PolygonModes.LINE))
        assertFalse(ImprovedTransparency.active(false, PolygonModes.FILL))
    }

    @Test
    fun `linear depth from device depth in both depth ranges`() {
        for (zeroToOne in listOf(true, false)) {
            val depth = ImprovedTransparency.depthTerms(0.05f, 512.0f, zeroToOne)
            assertEquals(0.05f, ImprovedTransparency.linear(1.0f, depth), 1.0e-4f)
            assertEquals(512.0f, ImprovedTransparency.linear(0.0f, depth), 0.5f)
        }
    }

    @Test
    fun `depth normalization in one and two zones`() {
        assertEquals(0.5f, ImprovedTransparency.normalized(10.0f, 5.0f, 15.0f), 1.0e-6f)
        assertEquals(0.375f, ImprovedTransparency.normalized(7.0f, 2.0f, 42.0f), 1.0e-6f)
        assertEquals(0.875f, ImprovedTransparency.normalized(27.0f, 2.0f, 42.0f), 1.0e-6f)
    }

    @Test
    fun `transmittance bins and the absorbance clamp`() {
        val bins = ImprovedTransparency.bins(0.5f, 0.5f)
        for (index in 0..2) assertEquals(0.0f, bins[index])
        assertEquals(0.346574f, bins[3], 1.0e-5f)
        for (index in 4..7) assertEquals(0.693147f, bins[index], 1.0e-5f)
        assertEquals(4.0f, ImprovedTransparency.absorbance(1.0f))
    }

    @Test
    fun `composite of a covered pixel and of an additive-only pixel`() {
        assertVec(Vec4f(0.6f, 0.4f, 0.2f, 1.0f), ImprovedTransparency.composite(4.0f, Vec4f(0.3f, 0.2f, 0.1f, 0.5f)))
        assertVec(Vec4f(0.4f, 0.2f, 0.0f, 0.0f), ImprovedTransparency.composite(0.0f, Vec4f(0.4f, 0.2f, 0.0f, 0.0f)))
        assertNull(ImprovedTransparency.composite(0.0f, Vec4f(0.0f, 0.0f, 0.0f, 0.0f)))
    }

    @Test
    fun `a single translucent fragment composites like alpha blending`() {
        val bins = ImprovedTransparency.bins(0.5f, 0.0f)
        val transmittance = ImprovedTransparency.transmittance(bins, ImprovedTransparency.absorbance(0.5f), 0.0f)
        assertEquals(1.0f, transmittance, 1.0e-5f)
        val accumulated = Vec4f(0.8f * 0.5f * transmittance, 0.4f * 0.5f * transmittance, 0.2f * 0.5f * transmittance, 0.5f * transmittance)
        assertVec(Vec4f(0.4f, 0.2f, 0.1f, 0.5f), ImprovedTransparency.composite(bins[7], accumulated))
    }

    @Test
    fun `a fragment behind another is dimmed by its transmittance`() {
        val front = ImprovedTransparency.bins(0.5f, 0.0f)
        val back = ImprovedTransparency.bins(0.5f, 1.0f)
        val sum = FloatArray(8) { front[it] + back[it] }
        assertEquals(0.5f, ImprovedTransparency.transmittance(sum, ImprovedTransparency.absorbance(0.5f), 1.0f), 1.0e-4f)
        assertEquals(1.0f, ImprovedTransparency.transmittance(sum, ImprovedTransparency.absorbance(0.5f), 0.0f), 1.0e-4f)
    }

    @Test
    fun `an additive surface adds light dimmed by what is in front of it, without coverage`() {
        val glass = Vec4f(0.8f, 0.2f, 0.2f, 0.5f)
        val border = Vec4f(0.2f, 0.4f, 1.0f, 0.5f)
        val behind = ImprovedTransparency.bins(glass.w, 0.0f)
        val light = ImprovedTransparency.accumulate(border, behind, 1.0f, true)
        assertVec(Vec4f(0.05f, 0.1f, 0.25f, 0.0f), light)
        val accumulated = ImprovedTransparency.accumulate(glass, behind, 0.0f) + light
        assertVec(Vec4f(0.45f, 0.2f, 0.35f, 0.5f), ImprovedTransparency.composite(behind[7], accumulated))

        val front = ImprovedTransparency.bins(glass.w, 1.0f)
        assertVec(Vec4f(0.1f, 0.2f, 0.5f, 0.0f), ImprovedTransparency.accumulate(border, front, 0.0f, true))
    }

    @Test
    fun `a translucent enchanted item keeps its inline glint through compositing`() {
        val lit = ItemGlint.inline(floatArrayOf(0.4f, 0.4f, 0.4f, 0.2f), floatArrayOf(0.5f, 0.25f, 0.8f, 1.0f), 0.75f)
        assertVec(Vec4f(0.540625f, 0.43515625f, 0.76f, 0.75f), Vec4f(lit[0], lit[1], lit[2], lit[3]))
        val bins = ImprovedTransparency.bins(lit[3], 0.0f)
        val accumulated = ImprovedTransparency.accumulate(Vec4f(lit[0], lit[1], lit[2], lit[3]), bins, 0.0f)
        assertVec(Vec4f(0.40546876f, 0.3263672f, 0.57f, 0.75f), ImprovedTransparency.composite(bins[7], accumulated))
        assertFalse(ModelDrawFeature.separate(ModelDrawFeature.Mode.DRAW, ItemGlint.ARMOR))
        assertTrue(ModelDrawFeature.separate(ModelDrawFeature.Mode.DRAW, ItemGlint.ARMOR or ItemGlint.OVERLAY))
    }

    @Test
    fun `the accumulation does not depend on the drawing order`() {
        val a = Vec4f(0.8f, 0.2f, 0.2f, 0.5f) to 0.2f
        val b = Vec4f(0.2f, 0.8f, 0.2f, 0.7f) to 0.6f
        val bins = FloatArray(8).also { sum -> for ((color, n) in listOf(a, b)) ImprovedTransparency.bins(color.w, n).forEachIndexed { index, value -> sum[index] += value } }
        val forward = ImprovedTransparency.accumulate(a.first, bins, a.second) + ImprovedTransparency.accumulate(b.first, bins, b.second)
        val backward = ImprovedTransparency.accumulate(b.first, bins, b.second) + ImprovedTransparency.accumulate(a.first, bins, a.second)
        assertVec(forward, backward)
        assertVec(Vec4f(0.8f * 0.5f + 0.2f * 0.7f * 0.5f, 0.2f * 0.5f + 0.8f * 0.7f * 0.5f, 0.2f * 0.5f + 0.2f * 0.7f * 0.5f, 0.5f + 0.7f * 0.5f), forward)
    }
}
