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

package org.libreblock.gui.rendering.system.opengl.buffer.uniform

import de.bixilon.kmath.mat.mat4.f.Mat4f
import org.libreblock.gui.rendering.skeletal.SkeletalManager
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import java.nio.FloatBuffer

@Test(groups = ["rendering"])
class FloatOpenGlUniformBufferTest {

    fun `the bound range covers every transform of the skeletal buffer in bytes`() {
        val buffer = FloatOpenGlUniformBuffer(OpenGlRenderSystem::class.java.allocate(), 0, FloatBuffer.allocate(SkeletalManager.MAX_TRANSFORMS * Mat4f.LENGTH))
        assertEquals(buffer.bytes, SkeletalManager.MAX_TRANSFORMS * 64L)
    }
}
