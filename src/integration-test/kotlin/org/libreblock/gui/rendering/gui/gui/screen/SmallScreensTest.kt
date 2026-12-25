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

package org.libreblock.gui.rendering.gui.gui.screen

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.client.Client
import org.libreblock.client.account.AccountService
import org.libreblock.client.server.ServerData
import org.libreblock.client.server.ServerList
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.profiles.gui.GUIProfileManager
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.URLConfirmationDialog
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.DebugMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.DebugOptionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.CloudSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageErrorMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.ReconfigureScreen
import org.libreblock.gui.rendering.gui.gui.screen.social.SocialInteractionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.MissingAssetsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.account.AccountsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.account.OfflineAccountScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.DisconnectedScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.mods.ModsPacksScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.mods.RestartRequiredScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.DirectConnectScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.MultiplayerScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.MultiplayerWarningScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.ServerEditScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.profile.ProfileCreateScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.profile.ProfilesScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.ServerDownloadScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.StartingWorldScreen
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.WorldStore
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import java.nio.file.Files
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** LibreBlock's own screens on a GUI below 320x240: the widgets keep their size, none covers another, and the keyboard reaches all of them. */
@Test(groups = ["rendering"])
class SmallScreensTest {
    private class Placed(val element: Element, val position: Vec2f, val size: Vec2f) {
        val name get() = "${element::class.simpleName}@${position.x.toInt()},${position.y.toInt()}+${size.x.toInt()}x${size.y.toInt()}"

        fun covers(other: Placed) = position.x < other.position.x + other.size.x && other.position.x < position.x + size.x &&
            position.y < other.position.y + other.size.y && other.position.y < position.y + size.y
    }

    private fun Element.widget() = this is AbstractButtonElement || this is SliderElement || this is TextBoxElement

    @Suppress("UNCHECKED_CAST")
    private fun elements(screen: Element): List<Placed> = when (screen) {
        is Menu -> (Menu::class.java.getDeclaredField("rows").apply { isAccessible = true }.get(screen) as List<List<Element>>).flatten().map { Placed(it, screen.position(it)!!, it.size) }
        is SpecScreen -> screen.widgets.map { Placed(it, screen.position(it)!!, it.size) }
        else -> error("Unknown screen $screen")
    }

    private fun focused(screen: Element): Element? = when (screen) {
        is Menu -> Menu::class.java.getDeclaredField("focused").apply { isAccessible = true }.get(screen) as Element?
        is SpecScreen -> screen.focusedElement
        else -> error("Unknown screen $screen")
    }

    private fun check(screens: List<Pair<String, () -> Element>>, context: RenderContext, gui: GUIRenderer): List<String> {
        val problems = mutableListOf<String>()
        val widths: MutableMap<String, List<Float>> = mutableMapOf()
        for ((width, height) in listOf(320 to 240, 240 to 180, 160 to 120)) {
            context.rendering.runOnRenderThread { context.window.size = Vec2i(width, height) }
            awaitFrames(context, 2)
            assertEquals(gui.scaledSize, Vec2f(width.toFloat(), height.toFloat()))
            for ((name, create) in screens) {
                val at = "$name $width x $height"
                context.rendering.runOnRenderThread {
                    val depth = gui.gui.elementOrder.size
                    val screen = create()
                    gui.gui.push(screen as LayoutedElement)
                    val elements = elements(screen)
                    val widgets = elements.filter { it.element.widget() }

                    val expected = widths.getOrPut(name) { widgets.map { it.size.x } }
                    if (widgets.map { it.size.x } != expected) problems += "$at: widths ${widgets.map { it.size.x }}, not $expected"
                    for (widget in widgets) if (widget.size.y < 18.0f) problems += "$at: ${widget.name} is too low"
                    for (widget in widgets) {
                        val label = (widget.element as? AbstractButtonElement)?.textElement ?: (widget.element as? SliderElement)?.textElement ?: continue
                        if (label.info.lines.size > 1) problems += "$at: the label of ${widget.name} has ${label.info.lines.size} lines"
                    }

                    if (name !in FIXED) for ((index, a) in elements.withIndex()) for (b in elements.drop(index + 1)) {
                        if (a.size.x > 0.0f && b.size.x > 0.0f && a.covers(b)) problems += "$at: ${a.name} covers ${b.name}"
                    }

                    val reached = mutableListOf<Element?>(focused(screen))
                    repeat(3 * elements.size + 40) {
                        gui.gui.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
                        gui.gui.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.RELEASE)
                        reached += focused(screen)
                    }
                    for (widget in widgets) if (widget.element.canFocus && reached.none { it === widget.element }) problems += "$at: ${widget.name} is not reached"
                    while (gui.gui.elementOrder.size > depth) gui.gui.rearrange { it.removeAt(0) }
                }
            }
        }
        return problems
    }

    private fun run(session: PlaySession?, screens: (GUIRenderer) -> List<Pair<String, () -> Element>>) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles()
        AccountService.addOffline(profiles.account, "WWWWWWWWWWWWWWWW")
        val client = Client(profiles)
        try {
            client.context.window.size = Vec2i(320, 240)
            client.start(audio = false, assets = false)
            session?.let { client.enterPlay(it) }
            val gui = client.context.renderer[GUIRenderer]!!
            awaitFrames(client.context, 2)
            assertEquals(check(screens(gui), client.context, gui).joinToString("\n"), "")
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 90_000)
    fun `screens before a world`() {
        val folder = Files.createTempDirectory("small-screens")
        run(null) { gui ->
            val store = WorldStore(folder)
            val servers = ServerList(folder)
            val text = ChatComponent.of("A long message that needs more than a single line on a small screen")
            listOf(
                "accounts" to { AccountsScreen(gui) },
                "offline account" to { OfflineAccountScreen(gui) },
                "profiles" to { ProfilesScreen(gui) },
                "new profile" to { ProfileCreateScreen(gui, GUIProfileManager) {} },
                "mods" to { ModsPacksScreen(gui) },
                "restart" to { RestartRequiredScreen(gui) },
                "multiplayer" to { MultiplayerScreen(gui, autoPing = false, servers = servers) },
                "multiplayer warning" to { MultiplayerWarningScreen(gui) },
                "direct connection" to { DirectConnectScreen(gui, servers) {} },
                "edit server" to { ServerEditScreen(gui, ServerData("Server", "localhost", ServerData.Kinds.OTHER)) },
                "disconnected" to { DisconnectedScreen(gui, ChatComponent.of("Disconnected"), text, "Back", retry = {}) {} },
                "missing assets" to { MissingAssetsScreen(gui, IllegalStateException("Offline"), {}, {}) },
                "language error" to { LanguageErrorMenu(gui, LanguageUtil.loadBuiltin(gui.context.environment.assets), "xx_xx") },
                "clouds" to { CloudSettingsMenu(gui) },
                "link" to { URLConfirmationDialog(gui, "https://example.org/a/long/link/to/something") },
                "download" to { ServerDownloadScreen(gui, {}, {}) },
                "world start" to { StartingWorldScreen(gui, SingleplayerWorld(directory = "World"), store, launch = { throw InterruptedException() }) },
            )
        }
    }

    @Test(timeOut = 90_000)
    fun `screens in a world`() {
        LibreBlockSIT.setup()
        val session = createSession()
        session::assets.forceSet(AssetsLoader.create(session.profiles.resources, session.version))
        session.assets.load()
        session::error.forceSet(DataObserver(null))
        run(session) { gui ->
            listOf(
                "debug" to { DebugMenu(gui) },
                "debug options" to { DebugOptionsScreen(gui) },
                "social" to { SocialInteractionsScreen(gui) },
                "reconfigure" to { ReconfigureScreen(gui, session) },
            )
        }
    }

    private fun awaitFrames(context: RenderContext, frames: Int) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }

    private companion object {
        /** Rows at fixed heights beside rows that follow the height of the GUI: they meet on a low one. */
        val FIXED = setOf("edit server")
    }
}
