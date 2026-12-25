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

package org.libreblock.client

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.LibreBlockSIT
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.OptionsMenu
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["rendering"])
class StillBackgroundTest {

    fun `a menu blurs its still background once, and again when it changes`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.context.window.size = Vec2i(854, 480)
            client.start(audio = false, assets = false)
            DialogFlowHarness.awaitFrames(client.context, 2)
            var error: Throwable? = null
            client.context.rendering.runOnRenderThread {
                try {
                    val context = client.context
                    val system = context.system as DummyRenderSystem
                    val gui = context.renderer[GUIRenderer]!!
                    val profile = context.environment.profiles.gui
                    fun blurs(): Int {
                        val before = system.blits
                        gui.gui.drawAsync()
                        gui.gui.draw()
                        context.framebuffer.draw()
                        return system.blits - before
                    }
                    gui.gui.clear()
                    gui.gui.push(OptionsMenu(gui))
                    assertEquals(List(4) { blurs() }, listOf(1, 0, 0, 0))

                    profile.menuBackgroundBlur = 3
                    assertEquals(List(3) { blurs() }, listOf(1, 0, 0), "another blur")

                    context.window.size = Vec2i(1000, 600)
                    assertEquals(List(3) { blurs() }, listOf(1, 0, 0), "another size")

                    context.framebuffer.blurMenu() // as for anything that moves
                    context.framebuffer.draw()
                    assertEquals(List(3) { blurs() }, listOf(1, 0, 0), "something else was blurred")

                    profile.menuBackgroundBlur = 0
                    assertEquals(List(2) { blurs() }, listOf(0, 0), "no blur")
                } catch (exception: Throwable) {
                    error = exception
                }
            }
            error?.let { throw it }
        } finally {
            client.stop()
        }
    }
}
