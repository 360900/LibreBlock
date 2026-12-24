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

package org.libreblock.gui.rendering.gui.gui.screen.title.connect

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.test.ScreenSpriteTestUtil
import org.libreblock.gui.rendering.textures.TextureTestUtil
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui"])
class ConnectScreenTest {

    fun `the background stays the one of the menus while the world is drawn behind it`() {
        val session = SessionTestUtil.createSession()
        val renderer = GuiRenderTestUtil.create(session, Vec2f(1920.0f, 1080.0f))
        session.assets += MemoryAssetsManager().apply {
            for (sprite in listOf(ScreenSprites.MENU_BACKGROUND, ScreenSprites.IN_WORLD_MENU_BACKGROUND)) push(minecraft("$sprite.png"), TextureTestUtil.png(32, 32, 0))
        }
        ScreenSpriteTestUtil.load(session, renderer)
        assertSame(renderer.context.session, session)
        val recording = RecordingGuiConsumer()
        ConnectScreen(renderer, session).forceRender(Vec2f.EMPTY, recording, null)
        assertTrue(ScreenSpriteTestUtil.drawn(renderer, recording, ScreenSprites.MENU_BACKGROUND).isNotEmpty())
        assertEquals(ScreenSpriteTestUtil.drawn(renderer, recording, ScreenSprites.IN_WORLD_MENU_BACKGROUND).size, 0)
    }
}
