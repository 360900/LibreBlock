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

package org.libreblock.gui.rendering.system.window.glfw

import de.bixilon.kmath.vec.vec2.d.Vec2d
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ReleasedPointerTest {
    private var actual = Vec2d(640.0, 360.0)
    private val centre = Vec2d(640.0, 360.0)
    private val pointer = ReleasedPointer { actual }

    @Test
    fun `the outdated centre reported after a release in a resized window is not taken`() {
        pointer.release(centre)
        assertEquals(Vec2d(640.0, 360.0), pointer.position(427.0, 240.0))
        actual = Vec2d(650.0, 365.0)
        assertEquals(Vec2d(650.0, 365.0), pointer.position(427.0, 240.0))
    }

    @Test
    fun `a release tells where the pointer is when the platform left it there`() {
        actual = Vec2d(428.0, 181.0)
        assertEquals(Vec2d(428.0, 181.0), pointer.release(null))
    }

    @Test
    fun `a release is at the centre where the window can move the pointer, even before it has`() {
        actual = Vec2d(428.0, 181.0)
        assertEquals(centre, pointer.release(centre))
    }

    @Test
    fun `moves count as reported once the release was polled`() {
        pointer.release(centre)
        pointer.polled()
        assertEquals(Vec2d(427.0, 240.0), pointer.position(427.0, 240.0))
    }

    @Test
    fun `moves of a captured pointer count as reported`() {
        pointer.release(centre)
        pointer.capture()
        assertEquals(Vec2d(-20.0, 900.0), pointer.position(-20.0, 900.0))
    }
}
