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

package org.libreblock.gui.rendering.skeletal.instance

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.DepthFunctions

/** Entity translucent draws, such as the elder guardian particle (rendering/particles rule 126), blend with the translucent function of rendering/shaders-core; the energy swirl adds (rule 27). */
class SkeletalInstanceSettingsTest {

    private fun factor(function: BlendingFunctions, alpha: Float) = when (function) {
        BlendingFunctions.ONE -> 1.0f
        BlendingFunctions.ZERO -> 0.0f
        BlendingFunctions.SOURCE_ALPHA -> alpha
        BlendingFunctions.ONE_MINUS_SOURCE_ALPHA -> 1.0f - alpha
        else -> throw IllegalArgumentException(function.name)
    }

    @Test
    fun `entity translucent uses the translucent blend`() {
        val settings = SkeletalInstance.settings(true)
        assertTrue(settings.blending)
        assertFalse(settings.faceCulling)
        assertEquals(BlendingFunctions.SOURCE_ALPHA, settings.sourceRGB)
        assertEquals(BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, settings.destinationRGB)
        assertEquals(BlendingFunctions.ONE, settings.sourceAlpha)
        assertEquals(BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, settings.destinationAlpha)
    }

    @Test
    fun `half transparent white over black is not saturated`() {
        val settings = SkeletalInstance.settings(true)
        val alpha = 0.55f
        val color = 1.0f * factor(settings.sourceRGB, alpha) + 0.0f * factor(settings.destinationRGB, alpha)
        assertEquals(0.55f, color, 1.0E-6f)
    }

    @Test
    fun `unblended draws keep the opaque state`() {
        val settings = SkeletalInstance.settings(false)
        assertFalse(settings.blending)
        assertFalse(settings.faceCulling)
        assertTrue(settings.depthMask)
    }

    @Test
    fun `culled draws cull back faces, blended or not`() {
        assertSame(SkeletalInstance.TRANSLUCENT_CULLED, SkeletalInstance.settings(true, culled = true))
        assertTrue(SkeletalInstance.settings(true, culled = true).faceCulling)
        assertTrue(SkeletalInstance.settings(true, culled = true).blending)
        assertTrue(SkeletalInstance.settings(false, culled = true).faceCulling)
        assertFalse(SkeletalInstance.settings(false, culled = true).blending)
    }

    @Test
    fun `eyes and emissive layers test depth without writing it`() {
        val emissive = SkeletalInstance.settings(true, emissive = true)
        assertFalse(emissive.faceCulling)
        assertTrue(SkeletalInstance.EYES.faceCulling)
        for (settings in listOf(SkeletalInstance.EYES, emissive)) {
            assertTrue(settings.blending)
            assertTrue(settings.depthTest)
            assertFalse(settings.depthMask)
        }
        assertTrue(SkeletalInstance.settings(true).depthMask)
    }

    @Test
    fun `energy swirl adds its colour and its alpha`() {
        val settings = SkeletalInstance.ADDITIVE
        assertTrue(settings.blending)
        assertFalse(settings.faceCulling)
        assertTrue(settings.depthMask)
        assertTrue(settings.depthTest)
        assertEquals(DepthFunctions.GREATER_OR_EQUAL, settings.depth)
        assertEquals(BlendingFunctions.ONE, settings.sourceRGB)
        assertEquals(BlendingFunctions.ONE, settings.destinationRGB)
        assertEquals(BlendingFunctions.ONE, settings.sourceAlpha)
        assertEquals(BlendingFunctions.ONE, settings.destinationAlpha)
    }

    @Test
    fun `swirl texture matrix translates the texture coordinate`() {
        val identity = SkeletalInstance.swirlMatrix(null)
        assertEquals(Vec2f(0.25f, 0.75f), ItemGlint.transform(identity, 0.25f, 0.75f))
        val matrix = SkeletalInstance.swirlMatrix(Vec2f(0.5f, -0.25f))
        assertEquals(Vec2f(0.75f, 0.5f), ItemGlint.transform(matrix, 0.25f, 0.75f))
        assertEquals(0.0f, matrix[2, 3])
        assertEquals(1.0f, matrix[3, 3])
    }
}
