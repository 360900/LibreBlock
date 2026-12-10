/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.gui.rendering.gui.hud.elements.hotbar

import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.protocol.network.session.play.tick.Ticks.Companion.ticks
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui", "hud"])
class NowPlayingStateTest {

    fun `timing and fade`() {
        val state = NowPlayingState()
        assertFalse(state.active)

        state.show()
        assertEquals(state.remaining, 60.ticks)
        assertEquals(state.alpha, 1.0f)
        assertTrue(state.active)

        repeat(40) { assertTrue(state.tick()) }
        assertEquals(state.remaining, 20.ticks)
        assertEquals(state.alpha, 1.0f)

        repeat(10) { assertTrue(state.tick()) }
        assertEquals(state.remaining, 10.ticks)
        assertEquals(state.alpha, 127.0f / 255.0f)

        repeat(9) { assertTrue(state.tick()) }
        assertEquals(state.remaining, 1.ticks)
        assertTrue(state.alpha > 0.0f)

        assertFalse(state.tick())
        assertFalse(state.active)
        assertEquals(state.alpha, 0.0f)
        assertFalse(state.tick())
    }

    fun `hiding stops the overlay`() {
        val state = NowPlayingState()
        state.show()
        state.tick()
        state.hide()

        assertFalse(state.active)
        assertFalse(state.tick())
        assertEquals(state.alpha, 0.0f)
    }

    fun `color cycles every fifty ticks`() {
        for (tick in 0..10) {
            assertEquals(NowPlayingState.color(tick.ticks), NowPlayingState.color((tick + 50).ticks))
        }
        assertTrue(NowPlayingState.color(0.ticks) != NowPlayingState.color(25.ticks))
        assertTrue(NowPlayingState.color(10.ticks) != NowPlayingState.color(35.ticks))
    }

    fun `hsv primaries`() {
        assertEquals(NowPlayingState.hsv(0.0f, 1.0f, 1.0f), RGBColor(255, 0, 0))
        assertEquals(NowPlayingState.hsv(1.0f / 3.0f, 1.0f, 1.0f), RGBColor(0, 255, 0))
        assertEquals(NowPlayingState.hsv(2.0f / 3.0f, 1.0f, 1.0f), RGBColor(0, 0, 255))
    }
}
