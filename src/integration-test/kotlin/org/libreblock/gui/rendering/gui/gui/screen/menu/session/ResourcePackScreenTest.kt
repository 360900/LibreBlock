/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.menu.session

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.assets.pack.server.PackPrompt
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.font.renderer.component.DummyComponentConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.versions.Versions
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui"])
class ResourcePackScreenTest {

    fun `prompt texts follow the required flag and server text`() {
        LibreBlockSIT.setup()
        IntegratedLanguage.load("en_us")
        val renderer = GuiRenderTestUtil.create()
        val profiles = createProfiles()
        renderer.context.environment = RenderEnvironment(profiles, AssetsLoader.createIntegrated(profiles.resources, Versions.AUTOMATIC).also { it.load() }, null)
        renderer.atlas.load()

        val optional = PackPrompt(emptyList(), false, null)
        assertEquals(ResourcePackScreen.title(optional).message, "This server has a resource pack for you.")
        assertEquals(ResourcePackScreen.message(optional).message, "Download it and use it while you play here?")
        val required = PackPrompt(emptyList(), true, "Custom")
        assertEquals(ResourcePackScreen.message(required).message, "Get the pack from the server and join again, or disconnect.\nCustom")

        var accepted = false
        val screen = ResourcePackScreen(renderer, required, { accepted = true }, {})
        val consumer = DummyComponentConsumer()
        screen.render(Vec2f.EMPTY, consumer, null)
        assertFalse(consumer.quads.isEmpty())
        assertFalse(accepted)
    }

    /** ui/narration 48 counts the pack prompt among the confirmation screens of ui/screens 27: two 150 wide buttons in a row, 4 apart; Escape answers no. */
    fun `the prompt is a confirmation screen`() {
        LibreBlockSIT.setup()
        IntegratedLanguage.load("en_us")
        val renderer = GuiRenderTestUtil.create()
        val profiles = createProfiles()
        renderer.context.environment = RenderEnvironment(profiles, AssetsLoader.createIntegrated(profiles.resources, Versions.AUTOMATIC).also { it.load() }, null)
        renderer.atlas.load()

        val answers = ArrayList<Boolean>()
        val screen = ResourcePackScreen(renderer, PackPrompt(emptyList(), false, null), { answers += true }, { answers += false })
        assertEquals(screen.title.message, "This server has a resource pack for you.")
        assertEquals(listOf(screen.yesButton, screen.noButton).map { it.textElement.chatComponent.message }, listOf("Yes", "No"))
        screen.layout(400, 240)
        val yes = screen.position(screen.yesButton)!!
        assertEquals(screen.position(screen.noButton), Vec2f(yes.x + 154, yes.y))
        assertEquals(screen.yesButton.size, Vec2f(150, 20))

        screen.onKey(KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS)
        assertEquals(answers, listOf(false))
    }
}
