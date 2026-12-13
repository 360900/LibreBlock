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

package org.libreblock.client

import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.client.server.ServerConnector
import org.libreblock.client.server.ServerData
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.ClientAssets
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.ConnectScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.DisconnectedScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.MultiplayerScreen
import org.libreblock.modding.event.events.KickEvent
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.ServerLink
import org.libreblock.protocol.packets.s2c.common.ServerLinksS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.terminal.RunConfiguration
import java.net.ConnectException
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@Test(groups = ["rendering"])
class ConnectFlowTest {

    fun `connecting, playing, disconnect, retry, cancel, kick and error`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!
            val window = context.window

            var session = createPlaySession()
            client.connect({ session }, starter = {})
            assertEquals(client.state, ClientStates.CONNECTING)
            awaitFrames(context, 2)
            assertSame(screen<ConnectScreen>(guiRenderer)?.session, session)

            session.state = PlaySessionStates.LOADING_ASSETS
            awaitFrames(context, 2)
            assertEquals(screen<ConnectScreen>(guiRenderer)?.status?.text, PlaySessionStates.LOADING_ASSETS)
            session.state = PlaySessionStates.ESTABLISHING
            awaitFrames(context, 2)
            assertEquals((screen<ConnectScreen>(guiRenderer)?.status?.text as ChatComponent).message, "Contacting the server...")
            session.connectStatus = "connect.authorizing"
            awaitFrames(context, 2)
            assertEquals((screen<ConnectScreen>(guiRenderer)?.status?.text as ChatComponent).message, "Signing in...")
            session.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            assertSame(context.session, session)
            awaitFrames(context, 2)
            assertTrue(guiRenderer.gui.elementOrder.isEmpty())

            session.state = PlaySessionStates.DISCONNECTED
            awaitState(client, ClientStates.DISCONNECTED)
            assertNull(context.session)
            awaitFrames(context, 2)
            val disconnected = screen<DisconnectedScreen>(guiRenderer)
            assertNotNull(disconnected)
            assertEquals(disconnected!!.reasonText.message, "You were disconnected")
            assertEquals(disconnected.titleText.message, "Lost connection to the server")
            assertTrue(!disconnected.canPop)
            assertSame(context.window, window)

            session = createPlaySession()
            client.retry()
            assertEquals(client.state, ClientStates.CONNECTING)
            awaitFrames(context, 2)
            assertNotNull(screen<ConnectScreen>(guiRenderer))
            screen<ConnectScreen>(guiRenderer)!!.cancel()
            awaitState(client, ClientStates.TITLE)
            assertNull(context.session)
            awaitFrames(context, 2)
            assertTrue(screen<TitleScreen>(guiRenderer) != null)
            assertSame(context.window, window)

            client.retry()
            assertEquals(client.state, ClientStates.TITLE)

            session = createPlaySession()
            client.connect({ session }, starter = {})
            session.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            awaitFrames(context, 2)

            val reason = ChatComponent.of("Kicked for testing")
            session.events.fire(KickEvent(session, reason))
            session.state = PlaySessionStates.KICKED
            awaitState(client, ClientStates.DISCONNECTED)
            assertNull(context.session)
            awaitFrames(context, 2)
            val kicked = screen<DisconnectedScreen>(guiRenderer)
            assertNotNull(kicked)
            assertEquals(kicked!!.reasonText.message, reason.message)
            assertEquals(kicked.titleText.message, "Lost connection to the server")

            client.backToTitle()
            assertEquals(client.state, ClientStates.TITLE)
            awaitFrames(context, 2)
            assertTrue(screen<TitleScreen>(guiRenderer) != null)
            assertSame(context.window, window)

            session = createPlaySession()
            client.connect({ session }, starter = {})
            session.error = RuntimeException("boom")
            session.state = PlaySessionStates.ERROR
            awaitState(client, ClientStates.DISCONNECTED)
            assertNull(context.session)
            awaitFrames(context, 2)
            val errored = screen<DisconnectedScreen>(guiRenderer)
            assertNotNull(errored)
            assertEquals(errored!!.reasonText.message, "boom")
            assertEquals(errored.titleText.message, "Couldn't connect to the server.")

            client.backToTitle()
            awaitFrames(context, 2)
            assertTrue(screen<TitleScreen>(guiRenderer) != null)
            assertSame(context.window, window)
        } finally {
            client.stop()
        }
    }

    fun `joining a server from the list connects with a fake session`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles()
        val account = OfflineAccount("Test", null)
        profiles.account.entries[account.id] = account
        profiles.account.selected = account
        val server = ServerData("Local", "127.0.0.1:25565")
        val client = Client(profiles)
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!

            var next = createPlaySession()
            ServerConnector.connect(guiRenderer, server, starter = {}) { next }
            assertEquals(client.state, ClientStates.CONNECTING)
            awaitFrames(context, 2)
            assertSame(screen<ConnectScreen>(guiRenderer)?.session, next)

            next.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            assertSame(context.session, next)

            next.state = PlaySessionStates.DISCONNECTED
            awaitState(client, ClientStates.DISCONNECTED)
            assertNull(context.session)
            awaitFrames(context, 2)
            assertNotNull(screen<DisconnectedScreen>(guiRenderer))

            next = createPlaySession()
            client.retry()
            assertEquals(client.state, ClientStates.CONNECTING)
            awaitFrames(context, 2)
            assertSame(screen<ConnectScreen>(guiRenderer)?.session, next)
            screen<ConnectScreen>(guiRenderer)!!.cancel()
            awaitState(client, ClientStates.TITLE)
        } finally {
            client.stop()
        }
    }

    fun `a pause menu picks up the atlas while playing`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        var replacement: RenderEnvironment? = null
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!

            val session = createPlaySession()
            client.connect({ session }, starter = {})
            session.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            awaitFrames(context, 2)

            guiRenderer.gui.push(PauseMenu)
            awaitFrames(context, 2)
            val pause = screen<PauseMenu>(guiRenderer)
            assertNotNull(pause)
            assertTrue(menuButtonElements(pause!!).all { normalAtlas(it) == null })

            replacement = ClientAssets.createIntegrated(client.profiles)
            replacement.assets += widgetAssets()
            client.applyEnvironment(replacement)
            awaitFrames(context, 2)

            assertSame(screen<PauseMenu>(guiRenderer), pause)
            assertTrue(menuButtonElements(pause).all { normalAtlas(it) != null })
        } finally {
            replacement?.assets?.unload()
            client.stop()
        }
    }

    fun `game menu on a native multiplayer session offers disconnect`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!
            val session = createPlaySession()
            session::connection.forceSet(NetworkConnection(ServerAddress("localhost", 25565), native = true))
            client.connect({ session }, starter = {})
            session.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            awaitFrames(context, 2)

            guiRenderer.gui.push(PauseMenu)
            awaitFrames(context, 2)
            val labels = menuButtons(screen<PauseMenu>(guiRenderer)!!)

            assertTrue(labels.contains("Disconnect"))
            assertTrue(!labels.contains("Open to LAN"))
            assertTrue(!labels.contains("Save and Quit to Title"))
            assertTrue(!labels.contains("Debug options"))
            assertTrue(!labels.contains("Exit"))
        } finally {
            client.stop()
        }
    }

    fun `leaving through the game menu returns to the multiplayer screen`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!

            val session = createPlaySession()
            client.connect({ session }, starter = {})
            session.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            awaitFrames(context, 2)

            client.disconnectToMultiplayer()
            awaitState(client, ClientStates.TITLE)
            awaitFrames(context, 2)

            assertNull(context.session)
            assertNotNull(screen<MultiplayerScreen>(guiRenderer))
            assertNull(screen<DisconnectedScreen>(guiRenderer))
        } finally {
            client.stop()
        }
    }

    fun `a server that fails to build shows the reason`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles()
        val account = OfflineAccount("Test", null)
        profiles.account.entries[account.id] = account
        profiles.account.selected = account
        val server = ServerData("Broken", "127.0.0.1:25565")
        val client = Client(profiles)
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!

            ServerConnector.connect(guiRenderer, server) { throw RuntimeException("boom") }
            assertEquals(client.state, ClientStates.DISCONNECTED)
            awaitFrames(context, 2)
            val disconnected = screen<DisconnectedScreen>(guiRenderer)
            assertNotNull(disconnected)
            assertEquals(disconnected!!.reasonText.message, "boom")
            assertEquals(disconnected.titleText.message, "Couldn't connect to the server.")
        } finally {
            client.stop()
        }
    }

    fun `a refused connection shows the disconnect screen`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!

            client.connect({ throw ConnectException("Connection refused") })
            assertEquals(client.state, ClientStates.DISCONNECTED)
            awaitFrames(context, 2)
            val disconnected = screen<DisconnectedScreen>(guiRenderer)
            assertNotNull(disconnected)
            assertEquals(disconnected!!.reasonText.message, "Connection refused")
            assertEquals(disconnected.titleText.message, "Couldn't connect to the server.")
        } finally {
            client.stop()
        }
    }

    fun `quick play titles connector failures but not login disconnects`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!

            client.connect({ throw ConnectException("Connection refused") }, quickPlay = true)
            awaitFrames(context, 2)
            var disconnected = screen<DisconnectedScreen>(guiRenderer)!!
            assertEquals(disconnected.titleText.message, ScreenText.tr(context, "quickplay.error.title").message)
            assertEquals(disconnected.back.textElement.chatComponent.message, ScreenText.tr(context, "gui.toTitle").message)
            client.backToTitle()

            var session = createPlaySession().apply { server = ServerData("Quick", "127.0.0.1:25565") }
            var connection = NetworkConnection(ServerAddress("127.0.0.1", 25565), native = true)
            session::connection.forceSet(connection)
            client.connect({ session }, starter = {}, quickPlay = true)
            session.error = ConnectException("Connection refused")
            session.state = PlaySessionStates.ERROR
            awaitState(client, ClientStates.DISCONNECTED)
            awaitFrames(context, 2)
            assertEquals(screen<DisconnectedScreen>(guiRenderer)!!.titleText.message, ScreenText.tr(context, "quickplay.error.title").message)
            client.backToTitle()

            session = createPlaySession().apply { server = ServerData("Quick", "127.0.0.1:25565") }
            connection = NetworkConnection(ServerAddress("127.0.0.1", 25565), native = true)
            session::connection.forceSet(connection)
            client.connect({ session }, starter = {}, quickPlay = true)
            connection.state = ProtocolStates.LOGIN
            session.events.fire(KickEvent(session, ChatComponent.of("Not whitelisted")))
            session.state = PlaySessionStates.KICKED
            awaitState(client, ClientStates.DISCONNECTED)
            awaitFrames(context, 2)
            disconnected = screen<DisconnectedScreen>(guiRenderer)!!
            assertEquals(disconnected.titleText.message, "Couldn't connect to the server.")
            assertEquals(disconnected.reasonText.message, "Not whitelisted")
        } finally {
            client.stop()
        }
    }

    fun `a packet error while playing saves a report and offers the bug link`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!

            val session = createPlaySession().apply { server = ServerData("Linked", "127.0.0.1:25565") }
            session.serverLinks = listOf(ServerLinksS2CP.Link(ServerLinksS2CP.Label.BuiltIn(6), "https://site.example"), ServerLinksS2CP.Link(ServerLinksS2CP.Label.BuiltIn(0), "https://bugs.example")).mapNotNull { ServerLink.of(it) }
            client.connect({ session }, starter = {})
            session.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            session.error = PacketHandleException(IllegalStateException("bad packet"))
            session.state = PlaySessionStates.ERROR
            awaitState(client, ClientStates.DISCONNECTED)
            awaitFrames(context, 2)
            val disconnected = screen<DisconnectedScreen>(guiRenderer)!!
            assertEquals(disconnected.titleText.message, "Lost connection to the server")
            assertEquals(disconnected.reasonText.message, "A network packet error occurred")
            assertNotNull(disconnected.report)
            assertNotNull(disconnected.openReports)
            assertEquals(menuButtons(disconnected), listOf("Reconnect", ScreenText.tr(context, "gui.report_to_server").message, ScreenText.tr(context, "gui.open_report_dir").message, ScreenText.tr(context, "gui.toMenu").message))
            val reports = RunConfiguration.home.resolve("debug").toFile().listFiles()!!.filter { it.name.matches(Regex("disconnect-\\d{4}-\\d{2}-\\d{2}_\\d{2}\\.\\d{2}\\.\\d{2}-client\\.txt")) }
            assertTrue(reports.isNotEmpty())
            client.backToTitle()

            val kicked = createPlaySession().apply { server = ServerData("Linked", "127.0.0.1:25565") }
            kicked.serverLinks = session.serverLinks
            client.connect({ kicked }, starter = {})
            kicked.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            kicked.events.fire(KickEvent(kicked, ChatComponent.of("Bye")))
            kicked.state = PlaySessionStates.KICKED
            awaitState(client, ClientStates.DISCONNECTED)
            awaitFrames(context, 2)
            assertEquals(menuButtons(screen<DisconnectedScreen>(guiRenderer)!!), listOf("Reconnect", ScreenText.tr(context, "gui.toMenu").message))
        } finally {
            client.stop()
        }
    }

    fun `a disconnect screen picks up the atlas after the assets load`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        var replacement: RenderEnvironment? = null
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!

            client.connect({ throw ConnectException("Connection refused") })
            awaitScreen<DisconnectedScreen>(guiRenderer)
            awaitFrames(context, 2)
            val disconnected = screen<DisconnectedScreen>(guiRenderer)
            assertNotNull(disconnected)
            assertTrue(menuButtonElements(disconnected!!).all { normalAtlas(it) == null })

            val element = guiRenderer.gui.elementOrder.first() as LayoutedGUIElement<*>
            val mesh = element.mesh
            assertNotNull(mesh)

            replacement = ClientAssets.createIntegrated(client.profiles)
            replacement.assets += widgetAssets()
            client.applyEnvironment(replacement)
            awaitFrames(context, 2)

            assertSame(screen<DisconnectedScreen>(guiRenderer), disconnected)
            assertTrue(menuButtonElements(disconnected).all { normalAtlas(it) != null })
            assertNotSame(element.mesh, mesh)
        } finally {
            replacement?.assets?.unload()
            client.stop()
        }
    }

    private inline fun <reified T> screen(guiRenderer: GUIRenderer): T? {
        return (guiRenderer.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout as? T
    }

    private fun menuButtons(menu: Element): List<String> {
        return menuButtonElements(menu).map { it.textElement.chatComponent.message }
    }

    private fun menuButtonElements(menu: Element): List<AbstractButtonElement> {
        if (menu is SpecScreen) return menu.widgets.filterIsInstance<AbstractButtonElement>()
        val rows = Menu::class.java.getDeclaredField("rows").apply { isAccessible = true }.get(menu) as List<*>
        return rows.flatMap { it as List<*> }.filterIsInstance<AbstractButtonElement>()
    }

    private fun normalAtlas(button: AbstractButtonElement): Any? {
        return AbstractButtonElement::class.java.getDeclaredMethod("getNormalAtlas").apply { isAccessible = true }.invoke(button)
    }

    private fun widgetAssets(): MemoryAssetsManager {
        val assets = MemoryAssetsManager()
        val texture = ConnectFlowTest::class.java.getResourceAsStream("/tint/grass.png")!!.readBytes()
        for (name in listOf("button", "button_disabled", "button_highlighted")) {
            assets.push(minecraft("textures/gui/sprites/widget/$name.png"), texture)
        }
        return assets
    }

    private fun createPlaySession(): PlaySession {
        val session = createSession()
        session::assets.forceSet(AssetsLoader.create(session.profiles.resources, session.version))
        session.assets.load()
        session::error.forceSet(DataObserver(null))
        session.state = PlaySessionStates.LOADING
        return session
    }

    /** Waits until the render queue ran every task queued before, then for [frames] more frames, so screens those tasks pushed were prepared. */
    private fun awaitFrames(context: RenderContext, frames: Int) {
        val queued = SimpleLatch(1)
        context.queue += { queued.dec() }
        queued.await(30.seconds)
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }

    private inline fun <reified T> awaitScreen(guiRenderer: GUIRenderer) {
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (screen<T>(guiRenderer) == null) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for ${T::class.simpleName}" }
            Thread.sleep(20)
        }
    }

    private fun awaitState(client: Client, state: ClientStates) {
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (client.state != state) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $state, got ${client.state}" }
            Thread.sleep(20)
        }
    }
}
