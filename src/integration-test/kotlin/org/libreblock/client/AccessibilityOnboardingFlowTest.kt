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

package org.libreblock.client

import org.libreblock.LibreBlockSIT
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.MusicSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.title.AccessibilityOnboardingScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.title.Panorama
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** other/gaps-6 Part 4: the onboarding screen opens over the title screen and Escape finishes it. */
@Test(groups = ["rendering"])
class AccessibilityOnboardingFlowTest {

    fun `escape fades out, saves the option and opens the title screen`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!
            val option = GameOptionsManager.options.onboardAccessibility
            option.set(true)
            client.context.rendering.runOnRenderThread { AccessibilityOnboardingScreen.openOrNext(gui) { gui.gui.open(TitleScreen) } }
            val screen = gui.gui.screens.single() as AccessibilityOnboardingScreen
            assertTrue(Panorama.stopped)

            client.context.rendering.runOnRenderThread { gui.gui.push(MusicSettingsMenu(gui)) }
            client.context.rendering.runOnRenderThread { gui.gui.pop() }
            assertTrue(gui.gui.screens.single() === screen)
            assertTrue(option.value)

            client.context.rendering.runOnRenderThread { gui.gui.popOrPause() }
            val timeout = TimeSource.Monotonic.markNow() + 30.seconds
            while (gui.gui.screens.singleOrNull() !is TitleScreen) {
                check(!timeout.hasPassedNow()) { "Timed out" }
                Thread.sleep(20)
            }
            assertFalse(option.value)
            assertFalse(Panorama.stopped)
        } finally {
            client.stop()
        }
    }
}
