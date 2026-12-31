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
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ReleasedPointerTest {
    private var actual = Vec2d(640.0, 360.0)
    private val centre = Vec2d(640.0, 360.0)
    private var held = false
    private val pointer = ReleasedPointer({ Vec2i(1280, 720) }, { held }) { actual }

    @Test
    fun `the outdated centre reported after a release in a resized window is not taken`() {
        actual = Vec2d(427.0, 240.0)
        pointer.capture()
        actual = Vec2d(640.0, 360.0)
        pointer.release(centre)
        assertEquals(centre, pointer.position(427.0, 240.0))
        actual = Vec2d(650.0, 365.0)
        assertEquals(centre, pointer.position(427.0, 240.0))
        assertEquals(Vec2d(650.0, 365.0), pointer.position(650.0, 365.0))
    }

    @Test
    fun `real moves during a release keep their positions`() {
        pointer.capture()
        pointer.release(centre)
        actual = Vec2d(430.0, 270.0)
        assertEquals(Vec2d(410.0, 250.0), pointer.position(410.0, 250.0))
        assertEquals(Vec2d(430.0, 270.0), pointer.position(430.0, 270.0))
    }

    @Test
    fun `a stale move during a release that never captured is not taken`() {
        pointer.release(centre)
        assertEquals(centre, pointer.position(427.0, 240.0))
        actual = Vec2d(650.0, 365.0)
        assertEquals(Vec2d(650.0, 365.0), pointer.position(427.0, 240.0))
    }

    @Test
    fun `a captured move still queued at the release is corrected after the poll`() {
        actual = Vec2d(427.0, 240.0)
        pointer.capture()
        actual = centre
        pointer.release(centre)
        assertEquals(Vec2d(-20.0, 900.0), pointer.position(-20.0, 900.0))
        assertEquals(centre, pointer.polled())
        assertNull(pointer.polled())
    }

    @Test
    fun `the restored place is read again when the captured pointer gets the focus`() {
        actual = Vec2d(427.0, 240.0)
        pointer.capture()
        actual = Vec2d(200.0, 100.0)
        pointer.focused()
        actual = centre
        pointer.release(centre)
        assertEquals(centre, pointer.position(200.0, 100.0))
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

    @Test
    fun `a move left out because the pointer was shown meanwhile is told after the poll`() {
        pointer.position(5.0, 5.0)
        actual = Vec2d(84.0, 318.0)
        pointer.shown()
        assertEquals(Vec2d(84.0, 318.0), pointer.polled())
        assertNull(pointer.polled())
    }

    @Test
    fun `a click between two moves stays at the first after the pointer was shown`() {
        actual = Vec2d(84.0, 318.0)
        pointer.shown()
        val clicked = pointer.position(20.0, 30.0)
        assertEquals(Vec2d(20.0, 30.0), clicked)
        assertEquals(Vec2d(84.0, 318.0), pointer.position(84.0, 318.0))
        assertNull(pointer.polled())
    }

    @Test
    fun `a left out move is not told behind a later one`() {
        actual = Vec2d(84.0, 318.0)
        pointer.shown()
        assertEquals(Vec2d(90.0, 320.0), pointer.position(90.0, 320.0))
        assertNull(pointer.polled())
    }

    @Test
    fun `a left out move is told where the pointer was shown, not where it went since`() {
        actual = Vec2d(84.0, 318.0)
        pointer.shown()
        actual = Vec2d(90.0, 320.0)
        assertEquals(Vec2d(84.0, 318.0), pointer.polled())
    }

    @Test
    fun `a left out move outside of the window is told while a button is held`() {
        for (position in listOf(Vec2d(-5.0, 300.0), Vec2d(300.0, -1.0), Vec2d(1280.0, 300.0), Vec2d(300.0, 720.0))) {
            actual = position
            held = false
            pointer.shown()
            assertNull(pointer.polled())
            held = true
            pointer.shown()
            assertEquals(position, pointer.polled())
        }
    }

    @Test
    fun `capturing in the same poll drops the left out move and keeps raw moves`() {
        actual = Vec2d(84.0, 318.0)
        pointer.shown()
        pointer.capture()
        assertNull(pointer.polled())

        pointer.shown()
        pointer.capture()
        assertEquals(Vec2d(-20.0, 900.0), pointer.position(-20.0, 900.0))
        assertEquals(Vec2d(-23.5, 904.0), pointer.position(-23.5, 904.0))
        assertNull(pointer.polled())
    }

    @Test
    fun `showing a resting pointer is no move`() {
        actual = Vec2d(84.0, 318.0)
        pointer.position(84.0, 318.0)
        pointer.shown()
        assertNull(pointer.polled())
    }

    @Test
    fun `a release whose move to the centre never arrives tells where the pointer is after the poll`() {
        actual = Vec2d(428.0, 181.0)
        pointer.capture()
        pointer.release(centre)
        assertEquals(Vec2d(428.0, 181.0), pointer.polled())
        assertNull(pointer.polled())
    }
}
