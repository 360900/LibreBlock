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

package org.libreblock.gui.rendering.system.opengl.shader.cache

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OpenGlProgramCacheTest {

    @Test
    fun `software rasterizers are not warmed`() {
        assertTrue(OpenGlProgramCache.software("llvmpipe (LLVM 23.1.5, 256 bits)"))
        assertTrue(OpenGlProgramCache.software("softpipe"))
        assertTrue(OpenGlProgramCache.software("Google SwiftShader"))
        assertTrue(OpenGlProgramCache.software("Mesa X11 Software Rasterizer"))
        assertFalse(OpenGlProgramCache.software("AMD Radeon RX 7900 XTX (radeonsi, navi31, LLVM 23.1.5, DRM 3.64)"))
        assertFalse(OpenGlProgramCache.software("NVIDIA GeForce RTX 4070/PCIe/SSE2"))
        assertFalse(OpenGlProgramCache.software("Mesa Intel(R) Graphics (ADL GT2)"))
    }
}
