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

package org.libreblock.gui.rendering.gui.gui.screen.title.profile

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.test.TestProfileManager
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.font.renderer.component.DummyComponentConsumer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.versions.Versions
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path

@Test(groups = ["gui"])
class ProfilesScreenTest {

    private fun createRenderer(): GUIRenderer {
        LibreBlockSIT.setup()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles()
        val renderer = GuiRenderTestUtil.create()
        val assets = AssetsLoader.createIntegrated(profiles.resources, Versions.AUTOMATIC).also { it.load() }
        renderer.context.environment = RenderEnvironment(profiles, assets, null)
        renderer.atlas.load()
        return renderer
    }

    fun `lists profile managers and profiles and renders`() {
        val renderer = createRenderer()
        val previousPath = ProfileOptions.path
        val previousSaving = ProfileOptions.saving
        val root = Files.createTempDirectory("libreblock-profiles-ui")
        ProfileOptions.path = root
        ProfileOptions.saving = false
        val manager = TestProfileManager()
        manager.load()

        try {
            manager.create("Second")
            val screen = ProfilesScreen(renderer, listOf(manager))
            screen.onOpen()

            assertEquals(screen.managerEntries.size, 1)
            assertEquals(screen.profileEntries.map { (it.value as Profile).storage?.name }, listOf("Default", "Second"))
            assertTrue(screen.profileEntries.first().selected)

            screen.profileEntries.last().onMouseAction(Vec2f(1.0f, 1.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
            assertTrue(screen.profileEntries.last().selected)
            assertFalse(screen.profileEntries.first().selected)

            render(screen)
            val create = ProfileCreateScreen(renderer, manager) {}
            create.onOpen()
            assertTrue(create.typing)
            render(create)
        } finally {
            ProfileOptions.path = previousPath
            ProfileOptions.saving = previousSaving
            root.toFile().deleteRecursively()
        }
    }

    private fun render(screen: Menu) {
        val consumer = DummyComponentConsumer()
        screen.render(Vec2f.EMPTY, consumer, null)
        assertFalse(consumer.quads.isEmpty())
    }

    fun `profiles are selected by keyboard`() {
        val renderer = createRenderer()
        val previousPath = ProfileOptions.path
        val previousSaving = ProfileOptions.saving
        val root = Files.createTempDirectory("libreblock-profiles-ui")
        ProfileOptions.path = root
        ProfileOptions.saving = false
        val manager = TestProfileManager()
        manager.load()
        try {
            manager.create("Second")
            renderer.context::input.forceSet(InputManager(renderer.context))
            renderer.widgetInput.setType(InputType.KEYBOARD_ARROW)
            val screen = ProfilesScreen(renderer, listOf(manager))
            screen.onOpen()
            assertTrue(screen.narratables().first().focused)
            screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
            assertTrue(screen.narratables()[1].focused)
            screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
            screen.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
            assertEquals(screen.profileEntries.map { it.selected }, listOf(false, true))
            assertTrue(screen.narratables()[1].focused)
        } finally {
            ProfileOptions.path = previousPath
            ProfileOptions.saving = previousSaving
            root.toFile().deleteRecursively()
        }
    }
}
