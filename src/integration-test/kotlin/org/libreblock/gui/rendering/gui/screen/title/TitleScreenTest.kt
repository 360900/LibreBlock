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

package org.libreblock.gui.rendering.gui.screen.title

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsProgress
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.gui.rendering.font.renderer.component.DummyComponentConsumer
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Locale

@Test(groups = ["gui"])
class TitleScreenTest {

    private fun screen(version: String = "1.21.4", progress: AssetsProgress? = null, account: Any = "Player"): TitleScreen {
        LibreBlockSIT.setup()
        IntegratedLanguage.load("en_us")
        return TitleScreen(GuiRenderTestUtil.create(), account, version, progress)
    }

    fun `title screen layout`() {
        val screen = screen()
        assertEquals(screen.buttons.size, 5)
        assertEquals(
            screen.buttons.map { it.textElement.chatComponent.message },
            listOf("Singleplayer", "Multiplayer", "Mods & Packs", "Options...", "Quit Game"),
        )
        assertEquals(screen.accountLabel.chatComponent.message, "Player")
        assertEquals(screen.versionLabel.chatComponent.message, "LibreBlock 1.21.4")
    }

    fun `title screen layout follows minecraft`() {
        val screen = screen()
        screen.forceSilentApply()
        assertEquals(screen.buttons[0].size, Vec2f(TitleButtonElement.WIDTH, TitleButtonElement.HEIGHT))
        assertEquals(screen.buttons[1].size, Vec2f(TitleButtonElement.WIDTH, TitleButtonElement.HEIGHT))
        assertEquals(screen.buttons[2].size, Vec2f(TitleButtonElement.WIDTH, TitleButtonElement.HEIGHT))
        assertEquals(screen.buttons[3].size, Vec2f(98.0f, TitleButtonElement.HEIGHT))
        assertEquals(screen.buttons[4].size, Vec2f(98.0f, TitleButtonElement.HEIGHT))
    }

    fun `version label is text in every locale`() {
        val previous = Locale.getDefault()
        try {
            for (locale in listOf(Locale.GERMANY, Locale.forLanguageTag("tr-TR"), Locale.US)) {
                Locale.setDefault(locale)
                assertEquals(screen(version = "26.4").versionLabel.chatComponent.message, "LibreBlock 26.4")
            }
        } finally {
            Locale.setDefault(previous)
        }
    }

    fun `title screen shows download progress`() {
        val progress = AssetsProgress()
        progress.addTotal(10)
        repeat(4) { progress.step() }
        val screen = screen(progress = progress)
        screen.tick()
        assertEquals(screen.progressLabel.chatComponent.message, "Downloading assets... 4/10")

        progress.finish()
        screen.tick()
        assertEquals(screen.progressLabel.chatComponent.message, "")
    }

    fun `title screen renders a frame`() {
        val screen = screen()
        val consumer = DummyComponentConsumer()
        screen.render(Vec2f.EMPTY, consumer, null)
        assertFalse(consumer.quads.isEmpty())
        assertTrue(consumer.quads.size >= screen.buttons.size)
    }
}
