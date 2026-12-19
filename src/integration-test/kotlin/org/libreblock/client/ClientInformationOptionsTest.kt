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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.client.ClientTestUtil.asActive
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.options.GameOptions
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.SkinParts
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.SkinCustomizationMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.input.key.DefaultKeyBindings
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.settings.ClientSettingsManager
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP
import org.libreblock.terminal.RunConfiguration
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Every option change that alters the client information reaches the server when the options are saved: at once for a cycle option, the fullscreen key and main hand, on close for skin parts, and once after a profile reload or a language change, also one that fails to load. */
@Test(groups = ["rendering"], singleThreaded = true)
class ClientInformationOptionsTest {
    private lateinit var context: RenderContext
    private lateinit var gui: GUIRenderer
    private lateinit var options: GameOptions
    private lateinit var session: PlaySession
    private lateinit var manager: ClientSettingsManager

    @Volatile
    private var saves = 0

    private fun run(test: (SelectedProfiles) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles()
        val client = Client(profiles)
        val previous = GameOptionsManager.options
        val home = RunConfiguration.home
        val dir = Files.createTempDirectory("options")
        try {
            client.context.window.size = Vec2i(854, 480)
            client.start(audio = false, assets = false)
            context = client.context
            gui = context.renderer[GUIRenderer]!!
            session = createSession()
            session::profiles.forceSet(profiles)
            manager = ClientSettingsManager(session)
            manager.initSkins()
            RunConfiguration.home = dir
            GameOptionsManager.enabled = true
            GameOptionsManager.boot(profiles) { saves++; manager.sendClientSettings() }
            options = GameOptionsManager.options
            awaitFrames(2)
            drain()
            manager.reset()
            saves = 0
            client.asActive { test(profiles) }
        } finally {
            GameOptionsManager.boot(createProfiles())
            GameOptionsManager.enabled = false
            GameOptionsManager.attach(createProfiles(), previous)
            RunConfiguration.home = home
            client.stop()
            dir.toFile().deleteRecursively()
        }
    }

    private fun take() = (session.connection as TestNetwork).take()

    private fun drain() {
        while (take() != null) Unit
    }

    private fun sent() = take() as SettingsC2SP

    private fun t(key: String, vararg data: Any?) = ScreenText.tr(context, key, *data).message

    private fun on(key: String, on: Boolean) = t("options.generic_value", t(key), t(if (on) "options.on" else "options.off"))

    private inline fun <reified T> top() = (gui.gui.elementOrder.first() as LayoutedGUIElement<*>).layout as T

    private fun press(button: AbstractButtonElement) {
        fire { button.submit() }
        awaitFrames(1)
    }

    fun `skin parts are sent once when their screen closes and main hand at once`() = run { profiles ->
        val skin = profiles.session.skin
        assertTrue(skin.jacket && skin.hat)
        assertEquals(profiles.session.mainArm, Arms.RIGHT)
        fire { gui.gui.push(SkinCustomizationMenu(gui)) }
        awaitFrames(2)
        val screen = top<SkinCustomizationMenu>()
        fun button(label: String) = screen.widgets.filterIsInstance<AbstractButtonElement>().first { it.textElement.chatComponent.message == label }
        press(button(on("options.modelPart.jacket", true)))
        press(button(on("options.modelPart.hat", true)))
        assertNull(take())
        assertTrue(skin.jacket && skin.hat)

        press(button(t("options.generic_value", t("options.mainHand"), t("options.mainHand.right"))))
        val hand = sent()
        assertEquals(hand.mainArm, Arms.LEFT)
        assertEquals(hand.skinParts.toSet(), SkinParts.entries.toSet())
        assertNull(take())

        fire { gui.gui.pop() }
        awaitFrames(2)
        val parts = sent()
        assertEquals(parts.skinParts.toSet(), SkinParts.entries.toSet() - SkinParts.JACKET - SkinParts.HAT)
        assertEquals(parts.mainArm, Arms.LEFT)
        assertNull(take())
        assertTrue("modelPart_jacket:false" in Files.readAllLines(options.file!!))
    }

    fun `the fullscreen key saves the options and so sends the first information of a play phase`() = run { _ ->
        fire { DefaultKeyBindings.toggleFullscreen(context) }
        awaitFrames(2)
        assertEquals(sent().locale, manager.information().locale)
        assertNull(take())
        fire { DefaultKeyBindings.toggleFullscreen(context) }
        awaitFrames(2)
        assertNull(take())
    }

    fun `cycle options send at once and sliders when the options are saved`() = run { profiles ->
        val chat = profiles.gui.chat
        fire { chat.chatColors = !chat.chatColors }
        assertEquals(sent().chatColors, chat.chatColors)
        assertNull(take())
        fire { for (distance in 3..6) profiles.block.viewDistance = distance }
        assertNull(take())
        fire { GameOptionsManager.save() }
        assertEquals(sent().viewDistance, 6)
        assertNull(take())
    }

    fun `a profile reload saves the options once and sends what it changed`() = run { profiles ->
        GameOptionsManager.save()
        sent()
        saves = 0
        GameOptionsManager.reloaded(profiles.gui) {
            profiles.gui.chat.chatColors = false
            profiles.block.viewDistance = 5
            profiles.session.mainArm = Arms.LEFT
            profiles.session.skin.hat = false
            profiles.particle.status = SettingsC2SP.ParticleStatuses.MINIMAL
        }
        val packet = sent()
        assertEquals(packet.chatColors, false)
        assertEquals(packet.viewDistance, 5)
        assertEquals(packet.mainArm, Arms.LEFT)
        assertEquals(packet.skinParts.toSet(), SkinParts.entries.toSet() - SkinParts.HAT)
        assertEquals(packet.particleStatus, SettingsC2SP.ParticleStatuses.MINIMAL)
        assertNull(take())
        assertEquals(saves, 1)
        assertTrue("renderDistance:5" in Files.readAllLines(options.file!!))
    }

    fun `a profile reload that changes nothing the client information carries neither saves nor sends`() = run { profiles ->
        GameOptionsManager.save()
        sent()
        saves = 0
        val file = options.file!!
        val written = Files.readAllLines(file)
        GameOptionsManager.reloaded(profiles.audio) { profiles.audio.volume.master = 0.25f }
        GameOptionsManager.reloaded(profiles.controls) { profiles.controls.mouse.sensitivity = 0.75 }
        GameOptionsManager.reloaded(profiles.gui) { profiles.gui.chat.opacity = 0.5f }
        assertEquals(options.sounds["master"]!!.value, 0.25, 1e-6)
        assertEquals(options.chatOpacity.value, 0.5, 1e-6)
        assertEquals(saves, 0)
        assertEquals(Files.readAllLines(file), written)
        assertNull(take())
    }

    fun `a profile reload that changes a cycle option saves once without sending`() = run { profiles ->
        GameOptionsManager.save()
        sent()
        saves = 0
        GameOptionsManager.reloaded(profiles.gui) {
            profiles.gui.hud.subtitles = !profiles.gui.hud.subtitles
            profiles.gui.hud.reducedDebugInfo = !profiles.gui.hud.reducedDebugInfo
        }
        assertEquals(saves, 1)
        assertTrue("showSubtitles:${profiles.gui.hud.subtitles}" in Files.readAllLines(options.file!!))
        assertNull(take())
    }

    fun `a language that fails to load is still sent when the language screen saves`() = run { profiles ->
        val general = profiles.eros.general
        val previous = general.language
        val translator = session.language
        try {
            PackService.reloadListeners.clear()
            fire { gui.gui.push(LanguageSettingsMenu(gui)) }
            awaitFrames(2)
            val screen = top<LanguageSettingsMenu>()
            fire { screen.list.chosen = LanguageSettingsMenu.Language("zz_zz", "Z", "Z") }
            press(screen.widgets[3] as AbstractButtonElement)
            val reloaded = CountDownLatch(1)
            PackService.run { reloaded.countDown() }
            assertTrue(reloaded.await(30, TimeUnit.SECONDS))
            awaitFrames(2)
            assertEquals(general.language, "zz_zz")
            assertSame(session.language, translator)
            assertEquals(sent().locale, "zz_zz")
            assertNull(take())
        } finally {
            general.language = previous
            IntegratedLanguage.load(previous)
        }
    }

    private fun fire(action: () -> Unit) = context.rendering.runOnRenderThread(action)

    private fun awaitFrames(frames: Int) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }
}
