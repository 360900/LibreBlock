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

import org.libreblock.LibreBlockSIT
import org.libreblock.client.profile.ProfileService
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.options.OptionKeys
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.profiles.controls.ControlsProfile
import org.libreblock.config.profile.profiles.controls.ControlsProfileManager
import org.libreblock.config.profile.storage.ProfileIOManager
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.KeyBindsScreen
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.json.Jackson
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.TimeSource

/** Selecting another controls profile while the client runs: the keys in use, the Controls screen and both files follow. */
@Test(groups = ["rendering"])
class ControlsProfileSwitchTest {
    private val forward = libreblock("move_forward")
    private val default = KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_W))

    private fun client(test: (RenderContext, GUIRenderer) -> Unit) {
        val profiles = createProfiles()
        val client = Client(SelectedProfiles(
            eros = profiles.eros, account = profiles.account, particle = profiles.particle, audio = profiles.audio, entity = profiles.entity, resources = profiles.resources,
            rendering = profiles.rendering, block = profiles.block, session = profiles.session, gui = profiles.gui, controls = ControlsProfileManager.selected, other = profiles.other,
        ))
        try {
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!
            DialogFlowHarness.awaitFrames(client.context, 2)
            var error: Throwable? = null
            client.context.rendering.runOnRenderThread {
                try {
                    client.context.input.bindings.register(forward, default) {}
                    test(client.context, gui)
                } catch (exception: Throwable) {
                    error = exception
                }
            }
            error?.let { throw it }
        } finally {
            client.stop()
        }
    }

    private fun home(test: (Path) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val path = ProfileOptions.path
        val reloading = ProfileOptions.hotReloading
        val home = RunConfiguration.home
        val enabled = GameOptionsManager.enabled
        val options = GameOptionsManager.options
        @Suppress("USELESS_CAST")
        val selected = ControlsProfileManager.selected as ControlsProfile?
        val known = ControlsProfileManager.profiles.toMap()
        val folder = Files.createTempDirectory("libreblock-controls")
        try {
            ProfileOptions.path = folder.resolve("profiles")
            ProfileOptions.hotReloading = false
            RunConfiguration.home = folder
            GameOptionsManager.enabled = true
            ControlsProfileManager.profiles.clear()
            ControlsProfileManager.load()
            test(folder)
        } finally {
            ProfileIOManager.flush()
            GameOptionsManager.enabled = enabled
            GameOptionsManager.attach(createProfiles(), options)
            ProfileOptions.hotReloading = reloading
            RunConfiguration.home = home
            ControlsProfileManager.profiles.clear()
            ControlsProfileManager.profiles.putAll(known)
            selected?.let { ControlsProfileManager.selected = it }
            ProfileIOManager.flush()
            ProfileOptions.path = path
            folder.toFile().deleteRecursively()
        }
    }

    private fun Path.line() = Files.readAllLines(resolve(GameOptionsManager.FILE)).single { it.startsWith("key_key.forward:") }.substringAfter(':')

    private fun Path.stored(profile: String): String {
        ProfileIOManager.flush()
        return Jackson.MAPPER.readTree(resolve("profiles/libreblock/controls/$profile.json").toFile())["bindings"]["libreblock:move_forward"]["action"]["CHANGE"].single().asText()
    }

    private fun RenderContext.assertForward(key: KeyCodes) {
        for (code in listOf(KeyCodes.KEY_W, KeyCodes.KEY_G, KeyCodes.KEY_R)) {
            input.bindings.onKey(code, true, null, TimeSource.Monotonic.markNow()) // as with no screen open
            assertEquals(input.bindings.isDown(forward), code == key, "$code")
            input.bindings.onKey(code, false, null, TimeSource.Monotonic.markNow())
        }
        assertEquals(input.bindings.key(forward), key)
    }

    fun `a new controls profile starts with the default keys and keeps its own`() = home { folder ->
        client { context, gui ->
            val bindings = context.input.bindings
            KeyBindsScreen(gui).set("key.forward", "key.keyboard.g")
            context.assertForward(KeyCodes.KEY_G)

            val second = ControlsProfileManager.create("Second")
            ProfileService.select(ControlsProfileManager, second, bindings)
            context.assertForward(KeyCodes.KEY_W)
            assertEquals(folder.line(), "key.keyboard.w")
            assertEquals(KeyBindsScreen(gui).key("key.forward"), "key.keyboard.w")
            assertEquals(folder.stored("Second"), "KEY_W")
            assertEquals(folder.stored("Default"), "KEY_G")

            KeyBindsScreen(gui).set("key.forward", "key.keyboard.r")
            context.assertForward(KeyCodes.KEY_R)
            GameOptionsManager.save()
            assertEquals(folder.line(), "key.keyboard.r")

            ProfileService.select(ControlsProfileManager, ControlsProfileManager["Default"]!!, bindings)
            context.assertForward(KeyCodes.KEY_G)
            assertEquals(folder.line(), "key.keyboard.g")
            ProfileService.select(ControlsProfileManager, ControlsProfileManager["Second"]!!, bindings)
            context.assertForward(KeyCodes.KEY_R)
        }
        client { context, _ ->
            assertEquals(ControlsProfileManager.selected.storage?.name, "Second")
            context.assertForward(KeyCodes.KEY_R)
        }
        assertEquals(folder.stored("Second"), "KEY_R")
        assertEquals(folder.stored("Default"), "KEY_G")
        assertEquals(OptionKeys.name(default), "key.keyboard.w", "the default itself never changes")
    }

    fun `a new controls profile has the default keys after a restart too`() = home { folder ->
        client { context, gui ->
            KeyBindsScreen(gui).set("key.forward", "key.keyboard.g")
            ProfileService.select(ControlsProfileManager, ControlsProfileManager.create("Second"), context.input.bindings)
        }
        client { context, _ -> context.assertForward(KeyCodes.KEY_W) }
        assertEquals(folder.stored("Second"), "KEY_W")
        assertEquals(folder.stored("Default"), "KEY_G")
        assertEquals(folder.line(), "key.keyboard.w")
    }

    fun `the bindings of a profile are not the defaults themselves`() = home {
        client { context, _ ->
            val binding = ControlsProfileManager.selected.bindings[forward]!!
            assertFalse(binding === default)
            assertTrue(binding.action == default.action)
        }
    }
}
