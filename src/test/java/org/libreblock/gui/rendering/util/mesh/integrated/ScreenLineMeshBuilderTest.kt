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

package org.libreblock.gui.rendering.util.mesh.integrated

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ScreenLineMeshBuilderTest {

    @Test
    fun expansion() {
        val ndc1 = Vec3f(0.0f, 0.0f, 0.5f)
        val ndc2 = Vec3f(0.1f, 0.0f, 0.5f)
        val screen = Vec2f(1000.0f, 1000.0f)
        val first = ScreenLineMeshBuilder.expand(1.0f, ndc1, ndc2, 1.0f, screen, 4.0f)
        val second = ScreenLineMeshBuilder.expand(-1.0f, ndc1, ndc2, 1.0f, screen, 4.0f)
        assertEquals(Vec4f(0.0f, 0.004f, 0.5f, 1.0f), first)
        assertEquals(Vec4f(0.0f, -0.004f, 0.5f, 1.0f), second)
    }
}
