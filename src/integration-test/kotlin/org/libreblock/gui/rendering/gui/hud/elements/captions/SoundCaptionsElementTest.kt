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

package org.libreblock.gui.rendering.gui.hud.elements.captions

import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui", "hud"])
class SoundCaptionsElementTest {

    /** Whether the next frame draws [element] anew. */
    private fun redraws(element: SoundCaptionsElement): Boolean {
        element.cacheUpToDate = true
        element.drawAsync()
        return !element.cacheUpToDate
    }

    fun `the last captions are cleared once subtitles are turned off`() {
        val gui = GuiRenderTestUtil.create(SessionTestUtil.createSession())
        val profile = gui.context.environment.profiles.gui.hud
        val previous = profile.subtitles
        try {
            profile.subtitles = true
            val element = SoundCaptionsElement(gui)
            assertTrue(redraws(element))
            profile.subtitles = false
            assertTrue(redraws(element))
            assertFalse(redraws(element))
        } finally {
            profile.subtitles = previous
        }
    }
}
