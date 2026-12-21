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

package org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.test.ScreenSpriteTestUtil
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.singleplayer.creation.FlatSettings
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/** The superflat preset list's chrome on a 427 by 240 GUI. */
@Test(groups = ["gui"])
class FlatPresetsScreenTest {

    private fun png(color: Int) = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(32, 2, BufferedImage.TYPE_INT_ARGB).apply { setRGB(0, 0, color) }, "png", it) }.toByteArray()

    fun `separators are drawn above and below the preset list`() {
        val session = createSession()
        val gui = GuiRenderTestUtil.create(session, Vec2f(427, 240))
        val assets = MemoryAssetsManager()
        assets.push(minecraft("${ScreenSprites.HEADER_SEPARATOR}.png"), png(0xFF102030.toInt()))
        assets.push(minecraft("${ScreenSprites.FOOTER_SEPARATOR}.png"), png(0xFF405060.toInt()))
        session.assets += assets
        ScreenSprites.register(gui)
        gui.atlas.load()
        gui.context::queue.forceSet(Queue())
        val screen = FlatPresetsScreen(gui, FlatWorldScreen(gui, FlatSettings.default()) {})
        val recording = RecordingGuiConsumer()
        screen.forceRender(Vec2f.EMPTY, recording, null)
        val drawn = ScreenSpriteTestUtil.drawn(gui, recording, ScreenSprites.HEADER_SEPARATOR, ScreenSprites.FOOTER_SEPARATOR)
        for ((name, top) in listOf(ScreenSprites.HEADER_SEPARATOR to 78.0f, ScreenSprites.FOOTER_SEPARATOR to 203.0f)) {
            val quads = drawn.filter { it.first == name }.map { it.second }
            assertEquals(Pair(quads.minOfOrNull { it.start.y }, quads.maxOfOrNull { it.end.y }), Pair(top, top + 2), name)
            assertEquals(Pair(quads.minOf { it.start.x }, quads.maxOf { it.end.x }), Pair(0.0f, 427.0f), name)
        }
    }
}
