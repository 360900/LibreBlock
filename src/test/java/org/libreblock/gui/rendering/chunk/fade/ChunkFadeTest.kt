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

package org.libreblock.gui.rendering.chunk.fade

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChunkFadeTest {

    @Test
    fun `section visibility`() {
        assertEquals(0.4f, ChunkFade.visibility(300, 0.75f), 0.0001f)
        assertTrue(ChunkFade.visibility(300, 0.75f) >= ChunkFade.ENTITY_VISIBILITY)
        assertEquals(0.2f, ChunkFade.visibility(150, 0.75f), 0.0001f)
        assertTrue(ChunkFade.visibility(150, 0.75f) < ChunkFade.ENTITY_VISIBILITY)
        assertEquals(1.0f, ChunkFade.visibility(750, 0.75f))
        assertEquals(1.0f, ChunkFade.visibility(0, 0.0f))
    }

    @Test
    fun `wait of the loading screen after the first mesh`() {
        fun visible(elapsed: Long, seconds: Float) = ChunkFade.visibility(elapsed, seconds) >= ChunkFade.ENTITY_VISIBILITY
        assertFalse(visible(224, 0.75f))
        assertTrue(visible(225, 0.75f))
        assertFalse(visible(599, 2.0f))
        assertTrue(visible(600, 2.0f))
        assertTrue(visible(0, 0.0f))
    }

    @Test
    fun `vertex visibility`() {
        assertEquals(0.7f, ChunkFade.vertex(24.0f, 0.4f), 0.0001f)
        assertEquals(1.0f, ChunkFade.vertex(10.0f, 0.0f))
        assertEquals(0.4f, ChunkFade.vertex(40.0f, 0.4f), 0.0001f)
    }
}
