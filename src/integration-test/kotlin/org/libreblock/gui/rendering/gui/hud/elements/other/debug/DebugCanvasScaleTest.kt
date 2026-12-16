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

package org.libreblock.gui.rendering.gui.hud.elements.other.debug

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.mesh.DummyGuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.protocol.versions.Versions
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["gui"])
class DebugCanvasScaleTest {

    fun `force unicode font rounds the debug overlay scale`() {
        LibreBlockSIT.setup()
        val gui = GuiRenderTestUtil.create()
        val profiles = createProfiles()
        gui.context.environment = RenderEnvironment(profiles, AssetsLoader.createIntegrated(profiles.resources, Versions.AUTOMATIC).also { it.load() }, null)
        val window = DummyWindow(gui.context).also { it.size = Vec2i(1920, 1200) }
        RenderContext::class.java.getDeclaredField("window").apply { isAccessible = true }.set(gui.context, window)
        profiles.gui.forceUnicodeFont = true
        profiles.gui.hud.debugScale = 0
        GUIRenderer::class.java.getDeclaredField("guiScale").apply { isAccessible = true; setInt(gui, 4) }

        val canvas = DebugHUDElement.canvas(gui, Vec2f.EMPTY, DummyGuiVertexConsumer(), null)
        assertEquals(canvas.width, 640)
        assertEquals(canvas.height, 400)
    }
}
