/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.title

import de.bixilon.kutil.collections.primitive.ints.HeapIntList
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.renderer.drawable.Drawable
import org.libreblock.gui.rendering.util.mesh.builder.quad.IndexUtil
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TitleBackgroundRendererTest {

    /** ui/title-loading statements 23 and 29: the End portal background fills the whole screen, so neither of its triangles may be culled as a back face. */
    @Test
    fun `end portal background quad winds counter-clockwise`() {
        val indices = HeapIntList()
        IndexUtil.addTriangleQuad(indices, 0, front = true, reverse = false)
        val screen = TitleBackgroundRenderer.SCREEN
        for (triangle in 0 until 2) {
            val (a, b, c) = (0 until 3).map { indices[triangle * 3 + it] * 3 }
            val area = (screen[b] - screen[a]) * (screen[c + 1] - screen[a + 1]) - (screen[c] - screen[a]) * (screen[b + 1] - screen[a + 1])
            assertTrue(area > 0.0f, "triangle $triangle winds clockwise")
        }
        assertEquals(setOf(-1.0f to -1.0f, -1.0f to 1.0f, 1.0f to 1.0f, 1.0f to -1.0f), (0 until 4).map { screen[it * 3] to screen[it * 3 + 1] }.toSet())
    }

    /** ui/hud statement 2: the screen background is drawn by the GUI renderer after the HUD block, not by the renderer pipeline before it. */
    @Test
    fun `screen background is not a pipeline drawable`() {
        assertFalse(Drawable::class.java.isAssignableFrom(TitleBackgroundRenderer::class.java))
    }

    @Test
    fun `end portal background draws without depth`() {
        assertFalse(TitleBackgroundRenderer.GUI.depthTest)
        assertFalse(TitleBackgroundRenderer.GUI.depthMask)
    }
}
