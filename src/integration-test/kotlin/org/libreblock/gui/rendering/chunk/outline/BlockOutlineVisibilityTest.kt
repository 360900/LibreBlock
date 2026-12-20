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

package org.libreblock.gui.rendering.chunk.outline

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.creative.withGui
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The block outline is hidden with the HUD and shown with it. */
@Test(groups = ["rendering"])
class BlockOutlineVisibilityTest {

    fun `outline follows the hud hidden state`() {
        val session = CreativeTestUtil.session()
        session.withGui {
            val player = session.player
            hudHidden = false
            assertTrue(BlockOutlineRenderer.visible(true, player, this, false))
            hudHidden = true
            assertFalse(BlockOutlineRenderer.visible(true, player, this, false))
            hudHidden = false
            assertTrue(BlockOutlineRenderer.visible(true, player, this, false))
            assertTrue(BlockOutlineRenderer.visible(true, player, null, false))
            assertFalse(BlockOutlineRenderer.visible(true, player, this, true))
            assertFalse(BlockOutlineRenderer.visible(false, player, this, false))
            assertFalse(BlockOutlineRenderer.visible(true, null, this, false))
        }
    }
}
