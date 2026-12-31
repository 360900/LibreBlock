/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.menu.pause

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.click.ClickEvent
import org.libreblock.data.text.events.click.OpenURLClickEvent
import org.libreblock.data.text.events.hover.HoverEvent
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.util.system.SystemAPI
import org.libreblock.util.system.SystemUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.File

/** The death screen's cause of death shows its hover text and runs only open-URL click events. */
@Test(groups = ["gui"], singleThreaded = true)
class RespawnMenuCauseTest {
    private var hovered = 0
    private var clicked = 0

    private val hover = object : HoverEvent {
        override fun onMouseEnter(guiRenderer: GUIRenderer, position: Vec2f, absolute: Vec2f): Boolean {
            hovered++
            return true
        }
    }
    private val click = object : ClickEvent {
        override fun onClick(guiRenderer: GUIRenderer, position: Vec2f, button: MouseButtons, action: MouseActions) {
            clicked++
        }
    }

    private class Recorder : SystemAPI {
        val urls = mutableListOf<String>()
        override fun openURL(url: String) { urls += url }
        override fun openFile(file: File) = Unit
        override fun getClipboard(): String? = null
        override fun setClipboard(data: String) = Unit
    }

    private fun menu(): Pair<RespawnMenu, Vec2f> {
        val renderer = GuiRenderTestUtil.create(Vec2f(854.0f, 480.0f))
        renderer.context.session = SessionTestUtil.createSession()
        return Pair(RespawnMenu(renderer), Vec2f(renderer.scaledSize.x / 2, 89.0f))
    }

    fun `the waiting buttons take no focus when the screen opens by keyboard`() {
        val (screen, _) = menu()
        screen.guiRenderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        screen.onOpen()
        assertNull(screen.focusedElement)
        repeat(19) { screen.tick() }
        assertTrue(screen.respawnButton.disabled && screen.titleButton.disabled)
        screen.tick()
        assertFalse(screen.respawnButton.disabled || screen.titleButton.disabled)
        assertNull(screen.focusedElement)
    }

    fun `hovering the cause shows its hover text and other click events do nothing`() {
        val (screen, point) = menu()
        screen.cause = TextComponent("Steve fell").hoverEvent(hover)
        screen.onMouseEnter(point, point)
        screen.cause = TextComponent("Steve fell").clickEvent(click)
        screen.onMouseAction(point, MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertEquals(hovered, 1)
        assertEquals(clicked, 0)
    }

    fun `clicking an open url cause opens the link`() {
        LibreBlockSIT.setup()
        val (screen, point) = menu()
        val profiles = createProfiles()
        screen.context.environment = RenderEnvironment(profiles, SessionAssetsManager(AssetsManagerProperties(PackProperties(0))), null)
        profiles.gui.chat.webLinks = true
        profiles.gui.chat.promptLinks = false
        val url = "https://example.org/death"
        val previous = SystemUtil.api
        val recorder = Recorder()
        try {
            SystemUtil.api = recorder
            screen.cause = TextComponent("Steve fell").clickEvent(OpenURLClickEvent(url))
            screen.onMouseAction(point, MouseButtons.LEFT, MouseActions.PRESS, 1)
        } finally {
            SystemUtil.api = previous
        }
        assertEquals(recorder.urls, listOf(url))
    }
}
