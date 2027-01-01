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

package org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.directory.DirectoryAssetsManager
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.client.DisconnectMessages
import org.libreblock.client.server.LANServerListener
import org.libreblock.client.server.LegacyPing
import org.libreblock.client.server.ServerData
import org.libreblock.client.server.ServerList
import org.libreblock.client.server.ServerPingState
import org.libreblock.client.server.ServerPinger
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.dialog.DialogRegistry
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.TextVisit
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.narrator.NarrationCollector
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.gui.narrator.Narrator
import org.libreblock.gui.narrator.NarratorBackend
import org.libreblock.gui.rendering.ClientAssets
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.RenderLoader.loadBase
import org.libreblock.gui.rendering.RenderUtil.unload
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.elements.input.checkbox.SwitchElement
import org.libreblock.gui.rendering.gui.elements.primitive.DynamicImageElement
import org.libreblock.gui.rendering.gui.elements.primitive.SkinHeadElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.elements.text.MessageAreaElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.ChatConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.URLConfirmationDialog
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.CodeOfConductScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.ReconfigureScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreens
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.WaitingScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.ConnectScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.DisconnectedScreen
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.gui.rendering.system.base.IntegratedBufferTypes
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertPacket
import org.libreblock.protocol.network.session.play.ServerLink
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.SessionTestUtil.coreDialogs
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.tick.DeferredPackets
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.configuration.AcceptCodeOfConductC2SP
import org.libreblock.protocol.packets.s2c.common.ServerLinksS2CP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.net.UnknownHostException
import java.nio.file.Files

@Test(groups = ["rendering", "gui"])
class MultiplayerScreenTest {

    private fun servers(vararg names: String): ServerList {
        val list = ServerList(Files.createTempDirectory("libreblock-servers"))
        for (name in names) list.add(ServerData(name, "127.0.0.1:${25700 + list.size}"), false)
        list.save()
        return list
    }

    private fun environment(account: Boolean = true): RenderEnvironment {
        LibreBlockSIT.setup()
        val environment = ClientAssets.create(createProfiles())
        if (account) {
            val offline = OfflineAccount("Test", null)
            environment.profiles.account.entries[offline.id] = offline
            environment.profiles.account.selected = offline
        }
        return environment
    }

    private inline fun <reified T> top(guiRenderer: GUIRenderer) = (guiRenderer.gui.elementOrder.first() as LayoutedGUIElement<*>).layout as? T

    /** [environment] with a pack defining language xx_de, each listed key translated to `de:` and the key, chosen as the client language. */
    private fun german(): RenderEnvironment {
        val base = environment()
        val root = Files.createTempDirectory("libreblock-language")
        Files.writeString(root.resolve("pack.mcmeta"), """{"pack":{"pack_format":1},"language":{"xx_de":{"name":"Test","region":"DE"}}}""")
        val file = root.resolve("assets/minecraft/lang/xx_de.json")
        Files.createDirectories(file.parent)
        Files.writeString(file, GERMAN.joinToString(",", "{", "}") { "\"$it\":\"de:$it\"" })
        base.profiles.eros.general.language = "xx_de"
        return base.copy(assets = SessionAssetsManager(base.assets.properties).apply { this += DirectoryAssetsManager(root).apply { load() }; this += base.assets })
    }

    private fun label(element: Any?): String? = when (element) {
        is AbstractButtonElement -> element.textElement.chatComponent.message
        is TextElement -> element.chatComponent.message
        is SwitchElement -> label(SwitchElement::class.java.getDeclaredField("textElement").apply { isAccessible = true }.get(element))
        else -> null
    }

    private fun labels(menu: Menu) = menuElements(menu).filter { it !is SwitchElement }.mapNotNull { label(it) }

    /** The safety warning, server list, add and direct connection screens use the client language; the warning text and a new entry's name stay LibreBlock's own, the game's name its publisher and brand. */
    fun `server screens show the client language`() = withRendering(german()) { guiRenderer, context ->
        val warning = MultiplayerWarningScreen(guiRenderer)
        guiRenderer.gui.push(warning)
        assertEquals(labels(warning), listOf("de:multiplayerWarning.header", text("multiplayerWarning.message"), "de:gui.proceed", "de:gui.back"))
        assertEquals(label(warning.check), "de:multiplayerWarning.check")
        render(context)

        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers("Local"))
        guiRenderer.gui.push(screen)
        assertEquals(labels(screen), listOf("de:multiplayer.title", "de:selectServer.select", "de:selectServer.direct", "de:selectServer.add", "de:selectServer.edit", "de:selectServer.delete", "de:selectServer.refresh", "de:gui.back"))
        val scanning = LANHeaderElement::class.java.getDeclaredField("scanning").apply { isAccessible = true }.get(screen.entries[1]) as TextElement
        assertEquals(scanning.chatComponent.message, "de:lanServer.scanning")
        render(context)

        ServerEditScreen.open(guiRenderer)
        val edit = top<ServerEditScreen>(guiRenderer)!!
        assertEquals(labels(edit), listOf("de:manageServer.add.title", "de:manageServer.enterName", "de:manageServer.enterIp", "de:manageServer.resourcePack: de:manageServer.resourcePack.prompt", "de:gui.done", "de:gui.cancel"))
        assertEquals(edit.name.value, "")
        assertEquals(edit.name.placeholder, "LibreBlock Server")
        render(context)

        DirectConnectScreen.open(guiRenderer, screen.servers) {}
        val direct = top<DirectConnectScreen>(guiRenderer)!!
        assertEquals(labels(direct), listOf("de:selectServer.direct", "de:manageServer.enterIp", "de:selectServer.select", "de:gui.cancel"))
        render(context)
    }

    /** A changed language reloads resources; the server list, kept between openings, shows the new language when opened again. */
    fun `the server list follows a language chosen while it was closed`() = withRendering(german()) { guiRenderer, context ->
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers("Local"))
        guiRenderer.gui.push(screen)
        val keys = listOf("multiplayer.title", "selectServer.select", "selectServer.direct", "selectServer.add", "selectServer.edit", "selectServer.delete", "selectServer.refresh", "gui.back")
        assertEquals(labels(screen), keys.map { "de:$it" })
        guiRenderer.gui.pop()

        guiRenderer.environment.profiles.eros.general.language = "en_us"
        ScreenText.invalidate()
        guiRenderer.gui.push(screen)
        assertEquals(labels(screen), keys.map { ScreenText.tr(context, it).message })
        assertFalse(labels(screen).any { it.startsWith("de:") })
        val scanning = LANHeaderElement::class.java.getDeclaredField("scanning").apply { isAccessible = true }.get(screen.entries[1]) as TextElement
        assertEquals(scanning.chatComponent.message, ScreenText.tr(context, "lanServer.scanning").message)
        render(context)
    }

    fun `the LAN header draws its lines at whole pixels`() = withRendering(environment()) { guiRenderer, context ->
        context.font = GuiRenderTestUtil.font()
        val header = LANHeaderElement(guiRenderer, MultiplayerScreen(guiRenderer, autoPing = false, servers = servers("Local")))
        for (width in listOf(304.0f, 305.0f)) {
            header.size = Vec2f(width, 36.0f)
            val chars = RecordingGuiConsumer().also { header.forceRender(Vec2f.EMPTY, it, null) }.chars
            assertTrue(chars.isNotEmpty())
            assertEquals(chars.map { it.start.x }.filter { it % 1.0f != 0.0f }, emptyList<Float>())
        }
    }

    /** The code of conduct and reconfiguring screens use the client language. */
    fun `session screens show the client language`() = withRendering(german()) { guiRenderer, context ->
        val session = createSession()
        CodeOfConductScreen.open(guiRenderer, session, "Be nice")
        val conduct = top<CodeOfConductScreen>(guiRenderer)!!
        assertEquals(labels(conduct), listOf("de:multiplayer.codeOfConduct.title", "Be nice", "de:gui.acknowledge", "de:menu.disconnect"))
        assertEquals(label(conduct.check), "de:multiplayer.codeOfConduct.check")
        render(context)

        val reconfigure = ReconfigureScreen(guiRenderer, session)
        guiRenderer.gui.push(reconfigure)
        assertEquals(labels(reconfigure), listOf("de:connect.reconfiguring", "de:menu.disconnect"))
        assertEquals(menuElements(reconfigure).filterIsInstance<TextElement>().single().properties.scale, 1.0f)
        render(context)
    }

    /** The disconnected screen's title and reason use the client language. */
    fun `disconnect texts show the client language`() = withRendering(german()) { guiRenderer, context ->
        val title = DisconnectMessages.title(transfer = false, configured = true, context = context)
        val reason = DisconnectMessages.reason(null, context)
        assertEquals(title.message, "de:disconnect.lost")
        assertEquals(reason.message, "de:multiplayer.disconnect.generic")
        assertEquals(DisconnectMessages.connectFailed(UnknownHostException("example.invalid"), context = context).message, "de:disconnect.unknownHost")
        DisconnectedScreen.open(guiRenderer, title, reason, ScreenText.tr(context, "gui.toMenu")) {}
        assertEquals(top<DisconnectedScreen>(guiRenderer)!!.back.textElement.chatComponent.message, "de:gui.toMenu")
        render(context)
    }

    fun `screens build, select, join and render`() = withRendering(environment()) { guiRenderer, context ->
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers("Local"))
        guiRenderer.gui.push(screen)

        assertEquals(2, screen.entries.size)
        assertTrue(screen.entries[1] is LANHeaderElement)
        val entry = screen.entries.first() as ServerEntryElement
        entry.onMouseAction(Vec2f(100.0f, 10.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertSame(screen.selected, entry)
        assertTrue(entry.selected)

        val joined = ArrayList<ServerData>()
        screen.join = { joined += it }
        entry.onMouseAction(Vec2f(100.0f, 10.0f), MouseButtons.LEFT, MouseActions.PRESS, 2)
        screen.focus(list(screen)) // a click through the screen focuses the list; Enter joins only from there
        screen.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        assertEquals(listOf("Local", "Local"), joined.map { it.name })

        screen.entries[1].onMouseAction(Vec2f(100.0f, 10.0f), MouseButtons.LEFT, MouseActions.PRESS, 2)
        assertEquals(2, joined.size)

        render(context)
        ServerEditScreen.open(guiRenderer, entry.server)
        render(context)
        DeleteServerScreen.open(guiRenderer, entry.server.name) {}
        render(context)
        DirectConnectScreen.open(guiRenderer, screen.servers) {}
        render(context)
        guiRenderer.gui.push(MultiplayerWarningScreen(guiRenderer))
        render(context)
    }

    fun `shift up and down move the selected server only while the list has focus`() = withRendering(environment()) { guiRenderer, context ->
        val servers = servers("A", "B")
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers)
        guiRenderer.gui.push(screen)
        screen.select(screen.entries.first())
        val pressed = InputManager::class.java.getDeclaredField("pressed").apply { isAccessible = true }.get(context.input) as MutableSet<KeyCodes>
        pressed += KeyCodes.KEY_LEFT_SHIFT
        try {
            screen.focus(screen.editButton)
            screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
            assertEquals(listOf("A", "B"), ServerList(servers.directory).apply { load() }.visible.map { it.name })

            screen.focus(list(screen))
            screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
            assertEquals(listOf("B", "A"), ServerList(servers.directory).apply { load() }.visible.map { it.name })
        } finally {
            pressed -= KeyCodes.KEY_LEFT_SHIFT
        }
    }

    fun `server screens place their rows where the spec puts them`() = withRendering(environment()) { guiRenderer, context ->
        val width = guiRenderer.scaledSize.x.toInt()
        val height = guiRenderer.scaledSize.y.toInt()
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers("Local"))
        guiRenderer.gui.push(screen)
        render(context)
        val title = menuElements(screen).filterIsInstance<TextElement>().first()
        assertEquals(screen.position(title)!!.y + title.properties.charSpacing.top, 12.0f)
        val list = menuElements(screen).filterIsInstance<ScrollListElement>().single()
        assertEquals(screen.position(list), Vec2f(width / 2 - 152 - (list.size.x.toInt() - 305) / 2, 33))
        assertEquals(list.size.y, height - 93.0f)
        val left = (width - 308) / 2
        assertEquals(listOf(screen.joinButton, screen.directButton, screen.addButton).map { screen.position(it) }, listOf(Vec2f(left, height - 52), Vec2f(left + 104, height - 52), Vec2f(left + 208, height - 52)))
        assertEquals(listOf(screen.editButton, screen.deleteButton, screen.refreshButton, screen.backButton).map { screen.position(it) }, (0 until 4).map { Vec2f(left + 78 * it, height - 28) })
        assertEquals(screen.backButton.size, Vec2f(74, 20))

        val direct = DirectConnectScreen(guiRenderer, screen.servers) {}
        guiRenderer.gui.push(direct)
        render(context)
        val buttons = menuButtons(direct)
        assertEquals(listOf(direct.address, buttons[0], buttons[1]).map { it.size }, List(3) { Vec2f(200, 20) })
        assertEquals(listOf(direct.address, buttons[0], buttons[1]).map { direct.position(it) }, listOf(Vec2f(width / 2 - 100, 116), Vec2f(width / 2 - 100, height / 4 + 108), Vec2f(width / 2 - 100, height / 4 + 132)))

        ServerEditScreen.open(guiRenderer)
        render(context)
        val edit = top<ServerEditScreen>(guiRenderer)!!
        val editButtons = menuButtons(edit)
        assertEquals(listOf(edit.name, edit.address, edit.resourcePack, edit.done, editButtons[2]).map { edit.position(it) }, listOf(66, 106, height / 4 + 72, height / 4 + 114, height / 4 + 138).map { Vec2f(width / 2 - 100, it) })

        val delete = DeleteServerScreen.open(guiRenderer, "Local") {}
        render(context)
        val yes = delete.position(delete.yesButton)!!
        assertEquals(yes.x, ((width - 304) / 2).toFloat())
        assertEquals(delete.position(delete.noButton), Vec2f(yes.x + 154, yes.y))
    }

    fun `a resize keeps typing in the first box of the server screens`() = withRendering(environment()) { guiRenderer, context ->
        fun resize() {
            render(context)
            context.window.size = Vec2i(1280, 1080)
            render(context)
            context.window.size = Vec2i(1920, 1080)
            render(context)
        }
        guiRenderer.widgetInput.setType(InputType.MOUSE)
        ServerEditScreen.open(guiRenderer)
        val edit = top<ServerEditScreen>(guiRenderer)!!
        resize()
        guiRenderer.gui.onCharPress('a'.code)
        assertEquals(edit.name.value, "a")

        DirectConnectScreen.open(guiRenderer, servers()) {}
        val direct = top<DirectConnectScreen>(guiRenderer)!!
        resize()
        guiRenderer.gui.onCharPress('b'.code)
        assertEquals(direct.address.value, "b")
    }

    fun `a still pointer clicks what a new gui scale puts under it`() = withRendering(environment()) { guiRenderer, context ->
        val profile = context.environment.profiles.gui
        fun scale(value: Float) { profile.scale = value; render(context) }
        var clicks = 0
        DisconnectedScreen.open(guiRenderer, TextComponent("Lost"), TextComponent("Reason"), ScreenText.tr(guiRenderer.context, "gui.toMenu")) { clicks++ }
        val screen = top<DisconnectedScreen>(guiRenderer)!!
        scale(1.0f)
        val target = screen.position(screen.back)!! + Vec2f(5.0f, 10.0f)
        scale(4.0f)
        guiRenderer.onMouseMove(target)
        assertNull(screen.activeElement)
        scale(1.0f)
        assertSame(screen.activeElement, screen.back)
        guiRenderer.onKey(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS)
        guiRenderer.onKey(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE)
        assertEquals(clicks, 1)
    }

    fun `a failed join from the keyboard focuses the first button`() = withRendering(environment()) { guiRenderer, context ->
        fun fail(): DisconnectedScreen {
            ConnectScreen.open(guiRenderer, null)
            render(context)
            DisconnectedScreen.open(guiRenderer, TextComponent("Lost"), TextComponent("Reason"), ScreenText.tr(guiRenderer.context, "gui.toMenu")) {}
            return top<DisconnectedScreen>(guiRenderer)!!
        }
        guiRenderer.gui.push(MultiplayerScreen(guiRenderer, autoPing = false, servers = servers("Local")))
        guiRenderer.widgetInput.setType(InputType.KEYBOARD_SELECTION)
        val keyboard = fail()
        assertSame(keyboard.focusedElement, keyboard.back)
        render(context)

        guiRenderer.widgetInput.setType(InputType.MOUSE)
        assertNull(fail().focusedElement)

        guiRenderer.gui.clear()
        guiRenderer.widgetInput.setType(InputType.KEYBOARD_SELECTION)
        DisconnectedScreen.open(guiRenderer, TextComponent("Lost"), TextComponent("Reason"), ScreenText.tr(guiRenderer.context, "gui.toMenu")) {}
        assertNull(top<DisconnectedScreen>(guiRenderer)!!.focusedElement)
    }

    /** The message of the day wraps to at most 2 lines, 9 px apart, the first glyph top at content y + 12. */
    fun `a two line message of the day shows both lines`() = withRendering(environment()) { guiRenderer, context ->
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers("Local"))
        guiRenderer.gui.push(screen)
        val entry = screen.entries.first() as ServerEntryElement
        entry.server.motd = TextComponent("first\nsecond\nthird")
        entry.tick()
        render(context)
        val motd = ServerEntryElement::class.java.getDeclaredField("motd").apply { isAccessible = true }.get(entry) as TextElement
        assertEquals(motd.info.lines.size, 2)
        assertEquals(motd.size.y, 18.0f)
        assertEquals(motd.properties.charSpacing.top, 0.0f)
    }

    fun `status changes rebuild the entry`() = withRendering(environment()) { guiRenderer, _ ->
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers("Local"))
        guiRenderer.gui.push(screen)
        val entry = screen.entries.first() as ServerEntryElement
        entry.cacheUpToDate = true

        entry.server.state = ServerPingState.SUCCESSFUL
        entry.server.status = TextComponent("7/20")
        entry.tick()

        assertFalse(entry.cacheUpToDate)
    }

    /** Fills the dynamic texture array, so the next push grows it and loads only once the grown storage is uploaded. Hold the result. */
    fun `legacy codes in an incompatible version label and the code of conduct apply`() = withRendering(environment()) { guiRenderer, _ ->
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers("Local"))
        guiRenderer.gui.push(screen)
        val entry = screen.entries.first() as ServerEntryElement
        entry.server.state = ServerPingState.INCOMPATIBLE
        entry.server.version = ChatComponent.plain("Proxy §b1.8", null, restricted = true)
        entry.tick()
        val status = (ServerEntryElement::class.java.getDeclaredField("status").apply { isAccessible = true }.get(entry) as TextElement).chatComponent
        assertEquals(status.message, "Proxy 1.8")
        assertEquals(status.getTextAt(0).color, ChatColors.RED)
        assertEquals(status.getTextAt(7).color, ChatColors.AQUA)

        CodeOfConductScreen.open(guiRenderer, createSession(), "Be §anice")
        val conduct = menuElements(top<CodeOfConductScreen>(guiRenderer)!!).filterIsInstance<MessageAreaElement>().single().chatComponent
        assertEquals(conduct.message, "Be nice")
        assertEquals(conduct.getTextAt(4).color, ChatColors.GREEN)
    }

    /** Refreshing and opening a new list start at the top, going back to the list keeps its position. */
    fun `refreshing scrolls to the top`() = withRendering(environment()) { guiRenderer, context ->
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers(*Array(40) { "S$it" }))
        guiRenderer.gui.push(screen)
        render(context)
        val list = list(screen)
        fun scroll() {
            list.onScroll(Vec2f(10.0f, 10.0f), Vec2f(0.0f, -1000.0f))
            assertTrue(list.entryTop(0) < 0)
        }
        scroll()
        screen.refresh()
        assertEquals(list.entryTop(0), 2)
        scroll()
        screen.onKey(KeyCodes.KEY_F5, KeyChangeTypes.PRESS)
        assertEquals(list.entryTop(0), 2)
        scroll()
        val top = list.entryTop(0)
        screen.onHide()
        screen.onOpen()
        assertEquals(list.entryTop(0), top)
    }

    fun `the icon is not hit left of or above it`() = withRendering(environment()) { guiRenderer, _ ->
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers("A", "B"))
        guiRenderer.gui.push(screen)
        for (position in listOf(Vec2f(1.5f, 7.0f), Vec2f(7.0f, 1.5f))) {
            screen.entries[1].onMouseAction(position, MouseButtons.LEFT, MouseActions.PRESS, 1)
            assertEquals(screen.servers.visible.map { it.name }, listOf("A", "B"))
        }
        screen.entries[1].onMouseAction(Vec2f(2.0f, 2.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertEquals(screen.servers.visible.map { it.name }, listOf("B", "A"))
    }

    private fun fill(context: RenderContext): List<DynamicTexture> {
        val dynamic = context.textures.dynamic
        val held = mutableListOf<DynamicTexture>()
        while (dynamic.size < dynamic.capacity) held += dynamic.pushOrUpdate("filler:${held.size}", RGBA8Buffer(Vec2i(1, 1)))
        return held
    }

    private fun pushed(context: RenderContext, prefix: String, vararg names: ResourceLocation) = names.firstNotNullOf { context.textures.dynamic["$prefix$it"] }

    fun `a default favicon pushed while the texture array grows is drawn once loaded`() = withRendering(environment()) { guiRenderer, context ->
        val held = fill(context)
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers("Local"))
        guiRenderer.gui.push(screen)
        val entry = screen.entries.first() as ServerEntryElement
        val favicon = pushed(context, "server-icon:default:", minecraft("misc/unknown_server"), libreblock("misc/unknown_server"))
        assertEquals(favicon.state, DynamicTextureState.LOADING)
        entry.cacheUpToDate = true

        context.queue.work()
        assertEquals(favicon.state, DynamicTextureState.LOADED)
        assertFalse(entry.cacheUpToDate)
        assertTrue(held.isNotEmpty())
    }

    /** Leaving the list for another screen lets go of the uploaded icons, coming back uploads them again. */
    fun `leaving the server list releases uploaded icons`() = withRendering(environment()) { guiRenderer, _ ->
        val png = java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(java.awt.image.BufferedImage(64, 64, java.awt.image.BufferedImage.TYPE_INT_ARGB), "png", it) }.toByteArray()
        val servers = servers("Local").apply { visible.first().icon = png; save() }
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers)
        guiRenderer.gui.push(screen)
        val field = ServerEntryElement::class.java.getDeclaredField("favicon").apply { isAccessible = true }
        fun icon() = (field.get(screen.entries.first()) as DynamicImageElement).texture
        assertTrue(icon()!!.identifier.toString().startsWith("favicon:"))
        val entry = screen.entries.first()

        screen.addButton.submit()
        assertNull(field.get(entry).let { (it as DynamicImageElement).texture })
        guiRenderer.gui.pop()
        assertTrue(icon()!!.identifier.toString().startsWith("favicon:"))
    }

    fun `no lan worlds are looked for while the profile says so`() {
        val environment = environment()
        environment.profiles.other.listenLAN = false
        withRendering(environment) { guiRenderer, _ ->
            val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers("Local"))
            guiRenderer.gui.push(screen)
            val lan = MultiplayerScreen::class.java.getDeclaredField("lan").apply { isAccessible = true }.get(screen) as LANServerListener
            assertNull(LANServerListener::class.java.getDeclaredField("thread").apply { isAccessible = true }.get(lan))
            val entries = MultiplayerScreen::class.java.getDeclaredField("entries").apply { isAccessible = true }.get(screen) as List<*>
            assertTrue(entries.none { it is LANHeaderElement })
        }
    }

    /** A newly found LAN world in view is announced once on the queued system channel. */
    fun `newly found lan worlds are narrated`() = withRendering(environment()) { guiRenderer, context ->
        val spoken = ArrayList<Pair<String, Boolean>>()
        val backend = object : NarratorBackend {
            override val active get() = true
            override fun say(text: String, interrupt: Boolean, volume: Float) { spoken += text to interrupt }
            override fun clear() = Unit
        }
        RenderContext::class.java.getDeclaredField("_narrator").apply { isAccessible = true }.set(context, Narrator(backend, { NarratorModes.ALL }))
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers("Local"))
        guiRenderer.gui.push(screen)
        val lan = MultiplayerScreen::class.java.getDeclaredField("lan").apply { isAccessible = true }.get(screen) as LANServerListener
        lan.add("192.168.1.5", "[MOTD]Alice - World[/MOTD][AD]25565[/AD]")
        screen.tick()
        assertEquals(spoken, listOf(ScreenText.tr(context, "multiplayer.lan.server_found", "Alice - World").plain to false))
        lan.add("192.168.1.5", "[MOTD]Alice - World[/MOTD][AD]25565[/AD]")
        lan.add("192.168.1.6", "[MOTD]Bob[/MOTD][AD]25565[/AD]")
        screen.tick()
        assertEquals(spoken.map { it.first }, listOf("Alice - World", "Bob").map { ScreenText.tr(context, "multiplayer.lan.server_found", it).plain })
    }

    /** A LAN world found again after a refresh is announced again, since the refresh clears the list. */
    fun `a lan world found again after refresh is narrated`() = withRendering(environment()) { guiRenderer, context ->
        val spoken = ArrayList<Pair<String, Boolean>>()
        val backend = object : NarratorBackend {
            override val active get() = true
            override fun say(text: String, interrupt: Boolean, volume: Float) { spoken += text to interrupt }
            override fun clear() = Unit
        }
        RenderContext::class.java.getDeclaredField("_narrator").apply { isAccessible = true }.set(context, Narrator(backend, { NarratorModes.ALL }))
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers("Local"))
        guiRenderer.gui.push(screen)
        val field = MultiplayerScreen::class.java.getDeclaredField("lan").apply { isAccessible = true }
        val lan = field.get(screen) as LANServerListener
        lan.add("192.168.1.5", "[MOTD]Alice - World[/MOTD][AD]25565[/AD]")
        screen.tick()
        val before = spoken.size
        screen.refresh()
        val refreshed = field.get(screen) as LANServerListener
        assertTrue(refreshed !== lan)
        refreshed.add("192.168.1.5", "[MOTD]Alice - World[/MOTD][AD]25565[/AD]")
        screen.tick()
        assertEquals(spoken.size, before + 1)
        assertEquals(spoken.last().first, ScreenText.tr(context, "multiplayer.lan.server_found", "Alice - World").plain)
    }

    fun `a default skin head pushed while the texture array grows is drawn once loaded`() = withRendering(environment()) { guiRenderer, context ->
        val held = fill(context)
        val head = SkinHeadElement(guiRenderer, OfflineAccount("Test", null), Vec2f(16.0f, 16.0f))
        val texture = pushed(context, "account-head:", minecraft("entity/player/wide/steve").texture(), minecraft("entity/steve").texture(), libreblock("misc/default_skin").texture())
        assertEquals(texture.state, DynamicTextureState.LOADING)
        head.cacheUpToDate = true

        context.queue.work()
        assertEquals(texture.state, DynamicTextureState.LOADED)
        assertFalse(head.cacheUpToDate)
        assertTrue(held.isNotEmpty())
    }

    fun `adding a server saves it and unhiding keeps its policy`() = withRendering(environment()) { guiRenderer, _ ->
        val servers = servers()
        servers.add(ServerData("Old", "hidden.example").apply { resourcePackPolicy = ServerData.ResourcePackPolicy.DISABLED; acceptedCodeOfConduct = 9 }, true)
        servers.save()
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers)
        guiRenderer.gui.push(screen)

        screen.onKey(KeyCodes.KEY_F5, KeyChangeTypes.PRESS)
        addServer(guiRenderer, screen, "New", "new.example")
        addServer(guiRenderer, screen, "", "hidden.example")

        val loaded = ServerList(servers.directory).apply { load() }
        assertEquals(listOf("New", "LibreBlock Server"), loaded.visible.map { it.name })
        assertEquals(ServerData.ResourcePackPolicy.DISABLED, loaded[1].resourcePackPolicy)
        assertEquals(9, loaded[1].acceptedCodeOfConduct)
        assertTrue(loaded.hiddenServers.isEmpty())
        assertEquals(3, screen.entries.size)
    }

    private fun addServer(guiRenderer: GUIRenderer, screen: MultiplayerScreen, name: String, address: String) {
        screen.addButton.submit()
        val edit = top<ServerEditScreen>(guiRenderer)!!
        edit.name.value = name
        edit.tick()
        assertTrue(edit.done.disabled)
        edit.address.value = address
        edit.tick()
        assertFalse(edit.done.disabled)
        edit.done.submit()
        assertSame(top<MultiplayerScreen>(guiRenderer), screen)
    }

    fun `edit, delete and reorder`() = withRendering(environment()) { guiRenderer, _ ->
        val servers = servers("A", "B", "C")
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers)
        guiRenderer.gui.push(screen)

        val first = screen.entries[0] as ServerEntryElement
        first.onMouseAction(Vec2f(2.0f + 4.0f, 2.0f + 20.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertEquals(listOf("B", "A", "C"), ServerList(servers.directory).apply { load() }.visible.map { it.name })

        val moved = screen.selected as ServerEntryElement
        assertEquals("A", moved.server.name)

        moved.server.state = ServerPingState.SUCCESSFUL
        screen.editButton.submit()
        val edit = top<ServerEditScreen>(guiRenderer)!!
        edit.name.value = "Renamed"
        edit.resourcePack.submit()
        edit.done.submit()
        assertEquals(ServerPingState.INITIAL, moved.server.state)
        assertEquals(ServerData.ResourcePackPolicy.ENABLED, moved.server.resourcePackPolicy)

        screen.select(screen.entries.first { it is ServerEntryElement && it.server.name == "C" })
        screen.deleteButton.submit()
        top<ConfirmScreen>(guiRenderer)!!.yesButton.submit()
        assertNull(screen.selected)
        assertTrue(screen.editButton.disabled)
        assertEquals(listOf("B", "Renamed"), ServerList(servers.directory).apply { load() }.visible.map { it.name })
        assertEquals(3, screen.entries.size)
    }

    fun `the rows follow a server another client deleted, and an edit of it is kept`() = withRendering(environment()) { guiRenderer, _ ->
        val servers = servers("A", "B", "C")
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers)
        guiRenderer.gui.push(screen)
        fun rows() = screen.entries.mapNotNull { (it as? ServerEntryElement)?.server?.name }
        fun delete(name: String) = ServerList(servers.directory).apply { load(); remove(visible.first { it.name == name }); save() }

        delete("A")
        screen.save()
        assertEquals(listOf("B", "C"), rows())

        screen.select(screen.entries.first { it is ServerEntryElement && it.server.name == "B" })
        screen.editButton.submit()
        delete("B")
        screen.save()
        val edit = top<ServerEditScreen>(guiRenderer)!!
        edit.name.value = "Renamed"
        edit.done.submit()
        assertEquals(listOf("C", "Renamed"), rows())
        assertEquals(listOf("C", "Renamed"), ServerList(servers.directory).apply { load() }.visible.map { it.name })
    }

    fun `direct connection remembers the address and hides new servers`() = withRendering(environment()) { guiRenderer, _ ->
        val servers = servers("Saved")
        val connected = ArrayList<ServerData>()
        val screen = DirectConnectScreen(guiRenderer, servers) { connected += it }
        guiRenderer.gui.push(screen)

        "127.0.0.1:25799".forEach { guiRenderer.gui.onCharPress(it.code) }
        assertEquals(screen.address.value, "127.0.0.1:25799")
        guiRenderer.gui.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)

        assertEquals(listOf("127.0.0.1:25799"), connected.map { it.ip })
        assertEquals("127.0.0.1:25799", guiRenderer.environment.profiles.eros.server.list.lastServer)
        assertEquals(listOf("127.0.0.1:25799"), ServerList(servers.directory).apply { load() }.hiddenServers.map { it.ip })

        val again = DirectConnectScreen(guiRenderer, servers) { connected += it }
        guiRenderer.gui.push(again)
        assertEquals("127.0.0.1:25799", again.address.value)
        guiRenderer.gui.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        assertSame(connected[0], connected[1])

        val saved = DirectConnectScreen(guiRenderer, servers) { connected += it }
        guiRenderer.gui.push(saved)
        saved.address.value = "127.0.0.1:25700"
        guiRenderer.gui.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        assertEquals("Saved", connected[2].name)
    }

    fun `the safety warning can be skipped`() = withRendering(environment()) { guiRenderer, _ ->
        val profile = guiRenderer.environment.profiles.eros.server.list
        MultiplayerWarningScreen.openMultiplayer(guiRenderer)
        val warning = top<MultiplayerWarningScreen>(guiRenderer)!!
        val check = SwitchElement::class.java.getDeclaredField("textElement").apply { isAccessible = true }.get(warning.check) as TextElement
        val checkParts = TextVisit.styledPieces(check.chatComponent)
        assertTrue(checkParts.isNotEmpty())
        for (part in checkParts) assertEquals(part.color, RGBColor(0xE0E0E0).rgba())
        warning.check.state = true
        warning.proceed()
        assertTrue(profile.skipMultiplayerWarning)
        assertTrue(top<MultiplayerScreen>(guiRenderer) != null)

        guiRenderer.gui.clear()
        MultiplayerWarningScreen.openMultiplayer(guiRenderer)
        assertTrue(top<MultiplayerScreen>(guiRenderer) != null)
    }

    private fun menuButtons(menu: Menu): List<AbstractButtonElement> {
        if (menu is ChatConfirmScreen) return menu.buttons
        return menuElements(menu).filterIsInstance<AbstractButtonElement>()
    }

    private fun menuElements(menu: Menu): List<Any?> {
        val rows = Menu::class.java.getDeclaredField("rows").apply { isAccessible = true }.get(menu) as List<*>
        return rows.flatMap { it as List<*> }
    }

    private fun assertWrapped(guiRenderer: GUIRenderer, menu: Menu, message: String) {
        val lines = menuElements(menu).filterIsInstance<TextElement>().single { it.chatComponent.message == message }.info.lines
        assertTrue(lines.size in 2..15, "${lines.size} lines")
        for (line in lines) assertTrue(line.width <= guiRenderer.scaledSize.x - 50, "line width ${line.width}")
    }

    fun `dialog warning, command and link confirmations wrap the message at GUI width minus 50`() = withRendering(environment()) { guiRenderer, context ->
        val url = "https://example.org/" + "segment/".repeat(30)
        URLConfirmationDialog(guiRenderer, url).show()
        render(context)
        val link = top<URLConfirmationDialog>(guiRenderer)!!
        assertWrapped(guiRenderer, link, url)
        assertEquals(link.buttons.map { it.size.x }, listOf(100.0f, 100.0f, 100.0f))
        link.close()

        val message = "word ".repeat(100).trim()
        DialogConfirmScreen(guiRenderer, TextComponent("Title"), TextComponent(message), listOf(TextComponent("A") to {}, TextComponent("B") to {}), onEscape = {}).show()
        render(context)
        val confirm = top<DialogConfirmScreen>(guiRenderer)!!
        assertWrapped(guiRenderer, confirm, message)
        assertEquals(confirm.buttons.map { it.size.x }, listOf(150.0f, 150.0f))
    }

    fun `a chat confirmation message holds at most fifteen lines`() = withRendering(environment()) { guiRenderer, context ->
        val message = TextComponent((1..20).joinToString("\n") { "line $it" }).color(RGBColor(0xFF0000))
        ChatConfirmScreen(guiRenderer, TextComponent("Title"), message, null, ChatConfirmScreen.LINK_BUTTON_WIDTH, listOf(TextComponent("OK") to {})).show()
        render(context)
        val confirm = top<ChatConfirmScreen>(guiRenderer)!!
        val element = menuElements(confirm).filterIsInstance<TextElement>().single { it.chatComponent.message == message.message }
        val lines = element.info.lines
        assertEquals(lines.size, 15)
        assertSame(element.chatComponent, message)
        val last = lines.last().text
        assertTrue(last.message.endsWith("..."), last.message)
        assertEquals(TextVisit.styledPieces(last).last().color?.rgb, 0xFF0000)
        assertTrue(confirm.narrationTitle.contains("line 20"))
    }

    fun `a confirmation message holds at most fifteen lines with a styled ellipsis`() = withRendering(environment()) { guiRenderer, context ->
        val message = TextComponent((1..20).joinToString("\n") { "line $it" }).color(RGBColor(0xFF0000))
        val screen = ConfirmScreen(guiRenderer, TextComponent("Title"), message, TextComponent("Yes"), TextComponent("No")) { }
        guiRenderer.gui.push(screen)
        render(context)
        val lines = screen.message.info.lines
        assertEquals(lines.size, 15)
        assertSame(screen.message.chatComponent, message)
        val last = lines.last().text
        assertTrue(last.message.endsWith("..."), last.message)
        assertEquals(TextVisit.styledPieces(last).last().color?.rgb, 0xFF0000)
        assertTrue(screen.narrationTitle.contains("line 20"))
    }

    fun `a chat confirmation message rewraps when the GUI changes size`() = withRendering(environment()) { guiRenderer, context ->
        val message = "word ".repeat(60).trim()
        ChatConfirmScreen(guiRenderer, TextComponent("Title"), TextComponent(message), null, ChatConfirmScreen.LINK_BUTTON_WIDTH, listOf(TextComponent("OK") to {})).show()
        render(context)
        val confirm = top<ChatConfirmScreen>(guiRenderer)!!
        fun lines() = menuElements(confirm).filterIsInstance<TextElement>().single { it.chatComponent.message == message }.info.lines
        val before = lines().size
        assertTrue(before > 1)
        context.window.size = Vec2i(1280, 1080)
        render(context)
        val after = lines()
        assertTrue(after.size > before, "$before lines before, ${after.size} after")
        for (line in after) assertTrue(line.width <= guiRenderer.scaledSize.x - 50, "line width ${line.width}")
    }

    private fun text(key: String, vararg data: Any?) = IntegratedLanguage.LANGUAGE.forceTranslate(minecraft(key), *data).message

    fun `reconfiguring enables disconnect after 600 ticks`() = withRendering(environment()) { guiRenderer, _ ->
        val screen = ReconfigureScreen(guiRenderer, createSession())
        guiRenderer.gui.push(screen)
        assertFalse(screen.canPop)
        val disconnect = menuButtons(screen).single()
        assertEquals(disconnect.textElement.chatComponent.message, text("menu.disconnect"))
        repeat(599) { screen.tick() }
        assertTrue(disconnect.disabled)
        screen.tick()
        assertFalse(disconnect.disabled)
    }

    fun `waiting for a response counts down`() = withRendering(environment()) { guiRenderer, _ ->
        val screen = WaitingScreen(guiRenderer)
        guiRenderer.gui.push(screen)
        val back = screen.button
        repeat(21) { screen.tick() }
        assertTrue(back.disabled)
        assertEquals(back.textElement.chatComponent.message, ScreenText.tr(guiRenderer.context, "gui.waitingForResponse.button.inactive", 4).message)
        repeat(79) { screen.tick() }
        assertTrue(back.disabled)
        assertEquals(back.textElement.chatComponent.message, ScreenText.tr(guiRenderer.context, "gui.waitingForResponse.button.inactive", 1).message)
        assertFalse(screen.canPop)
        screen.tick()
        assertFalse(back.disabled)
        assertTrue(screen.canPop)
        assertEquals(back.textElement.chatComponent.message, text("gui.back"))
    }

    private fun linksSession(vararg urls: String) = createSession().coreDialogs().apply {
        server = ServerData("A", "a")
        serverLinks = urls.withIndex().mapNotNull { (index, url) -> ServerLink.of(ServerLinksS2CP.Link(ServerLinksS2CP.Label.BuiltIn(index), url)) }
    }

    fun `session screens build and render`() = withRendering(environment()) { guiRenderer, context ->
        val session = linksSession(*Array(5) { "https://example.org/$it" })
        val links = DialogScreen(guiRenderer, session.dialogs[DialogRegistry.SERVER_LINKS]!!, session)
        assertEquals(links.buttons.map { it.textElement.chatComponent.message }, session.serverLinks.map { it.name(session.language).message } + session.language.forceTranslate(minecraft("gui.back")).message)
        guiRenderer.gui.push(links)
        render(context)
        CodeOfConductScreen.open(guiRenderer, session, "Be nice")
        assertFalse(top<CodeOfConductScreen>(guiRenderer)!!.canPop)
        render(context)
        DisconnectedScreen.open(guiRenderer, TextComponent("Lost"), TextComponent("Reason"), ScreenText.tr(guiRenderer.context, "gui.toMenu")) {}
        assertFalse(top<DisconnectedScreen>(guiRenderer)!!.canPop)
        assertEquals(top<DisconnectedScreen>(guiRenderer)!!.back.textElement.chatComponent.message, text("gui.toMenu"))
        render(context)
    }

    private fun scroll(screen: CodeOfConductScreen) = MessageAreaElement::class.java.getDeclaredField("scroll").apply { isAccessible = true }.get(screen.message) as ScrollArea

    fun `the code of conduct is one centred column with a scrolling box`() = withRendering(environment()) { guiRenderer, context ->
        val width = guiRenderer.scaledSize.x.toInt()
        val height = guiRenderer.scaledSize.y.toInt()
        fun open(lines: Int): CodeOfConductScreen {
            guiRenderer.gui.clear()
            CodeOfConductScreen.open(guiRenderer, createSession(), List(lines) { "line" }.joinToString("\n"))
            render(context)
            return top<CodeOfConductScreen>(guiRenderer)!!
        }
        val most = (height - 100 - 8) / 9
        for (lines in listOf(3, most, most + 1)) {
            val screen = open(lines)
            val box = minOf(9 * lines + 8, height - 100)
            val scrolls = lines > most
            val top = (height - (box + 94)) / 2
            assertEquals(screen.message.size, Vec2f((width - 100 + if (scrolls) 6 else 0).toFloat(), box.toFloat()), "$lines lines")
            assertEquals(scroll(screen).canScroll, scrolls, "$lines lines")
            assertEquals(screen.position(screen.message), Vec2f(50, top + 29))
            val title = menuElements(screen).filterIsInstance<TextElement>().first()
            assertEquals(screen.position(title)!!.y + title.properties.charSpacing.top, top.toFloat())
            assertEquals(screen.position(screen.check)!!.y, top + 29.0f + box + 20)
            assertEquals(screen.position(screen.acknowledge), Vec2f((width - 308) / 2, top + box + 74))
            assertEquals(screen.position(screen.disconnect), Vec2f((width - 308) / 2 + 158, top + box + 74))
            assertEquals(screen.acknowledge.size, Vec2f(150, 20))
        }
        val screen = open(3 * most)
        val scroll = this.scroll(screen)
        val box = height - 100
        assertEquals(scroll.handleHeight, (box * box / (9 * 3 * most + 8)).coerceIn(32, maxOf(box - 8, 32)))
        screen.message.onScroll(Vec2f(5.0f, 5.0f), Vec2f(0.0f, -1.0f))
        assertEquals(scroll.amount, 9.0)
        screen.message.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
        assertEquals(scroll.amount, 18.0)
    }

    fun `an old protocol answer keeps the pinging icon until the rows are rebuilt`() = withRendering(environment()) { guiRenderer, context ->
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers("A", "B"))
        guiRenderer.gui.push(screen)
        val server = (screen.entries[0] as ServerEntryElement).server
        ServerPinger.applyLegacy(server, LegacyPing.Status("1.6.4", "Hello", 3, 20))
        render(context)
        assertEquals(ServerListSprites.status(server, 0L, 0), "server_list/ping_1")
        assertEquals(ServerListSprites.tooltip(server).first, "multiplayer.status.pinging")
        assertTrue(server.players.isEmpty())
        MultiplayerScreen::class.java.getDeclaredMethod("found").apply { isAccessible = true }.invoke(screen)
        MultiplayerScreen.open(guiRenderer, reopen = true)
        assertEquals(ServerListSprites.status(server, 0L, 0), "server_list/ping_1")
        guiRenderer.gui.clear()
        guiRenderer.gui.push(screen)
        screen.swap(0, 1)
        assertEquals(ServerListSprites.status(server, 0L, 1), "server_list/ping_1")
        screen.select(screen.entries.first { it is ServerEntryElement && it.server.name == "B" })
        screen.deleteButton.submit()
        top<ConfirmScreen>(guiRenderer)!!.yesButton.submit()
        assertEquals(ServerListSprites.status(server, 0L, 0), "server_list/incompatible")
        assertEquals(ServerListSprites.tooltip(server).first, "multiplayer.status.incompatible")
    }

    /** Escape does nothing; Acknowledge sends the acceptance and returns to the parent screen, so a later prompt does not fall back to it. */
    fun `acknowledging the code of conduct returns to the parent screen`() = withRendering(environment()) { guiRenderer, _ ->
        val session = createSession()
        val parent = ReconfigureScreen(guiRenderer, session)
        guiRenderer.gui.push(parent)
        CodeOfConductScreen.open(guiRenderer, session, "Be nice")
        val conduct = top<CodeOfConductScreen>(guiRenderer)!!
        guiRenderer.gui.onKey(KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS)
        assertSame(top<CodeOfConductScreen>(guiRenderer), conduct)

        conduct.acknowledge.submit()
        session.assertPacket(AcceptCodeOfConductC2SP::class.java)
        assertSame(top<ReconfigureScreen>(guiRenderer), parent)
        assertEquals(guiRenderer.gui.elementOrder.size, 1)
    }

    /** The code of conduct ticks the reconfiguring screen below it. */
    fun `the code of conduct ticks its parent screen`() = withRendering(environment()) { guiRenderer, _ ->
        val parent = ReconfigureScreen(guiRenderer, createSession())
        guiRenderer.gui.push(parent)
        CodeOfConductScreen.open(guiRenderer, parent.session, "Be nice")
        val conduct = top<CodeOfConductScreen>(guiRenderer)!!
        repeat(ReconfigureScreen.DISCONNECT_DELAY) { conduct.tick() }
        assertFalse(menuButtons(parent).single().disabled)
    }

    /** The code of conduct ticks a connecting or reconfiguring screen below it only while that screen is still there. */
    fun `the code of conduct stops ticking a removed parent screen`() = withRendering(environment()) { guiRenderer, _ ->
        for (connecting in listOf(true, false)) {
            guiRenderer.gui.clear()
            val session = createSession()
            val sent = ArrayList<C2SPacket>()
            var stalled = true
            PlaySession::class.java.getDeclaredField("deferred").apply { isAccessible = true }.set(session, DeferredPackets({ stalled }) { sent += it })
            val parent = if (connecting) ConnectScreen(guiRenderer, session) else ReconfigureScreen(guiRenderer, session)
            guiRenderer.gui.push(parent)
            CodeOfConductScreen.open(guiRenderer, session, "Be nice")
            val conduct = top<CodeOfConductScreen>(guiRenderer)!!

            session.deferred.send(AcceptCodeOfConductC2SP())
            stalled = false
            conduct.tick()
            assertEquals(sent.size, 1, "parent ticked, connecting=$connecting")

            guiRenderer.gui.remove(parent)
            stalled = true
            session.deferred.send(AcceptCodeOfConductC2SP())
            stalled = false
            conduct.tick()
            assertEquals(sent.size, 1, "removed parent not ticked, connecting=$connecting")
            assertEquals(session.deferred.size, 1)
        }
    }

    /** The URI grammar takes a port the URL class refuses; such links still open their confirmation. */
    fun `links with a registry based authority open the confirmation`() = withRendering(environment()) { guiRenderer, _ ->
        val url = "https://a.test:port/"
        val session = linksSession(url)
        val links = DialogScreen(guiRenderer, session.dialogs[DialogRegistry.SERVER_LINKS]!!, session)
        guiRenderer.gui.push(links)
        links.buttons.first().submit()
        assertEquals(top<URLConfirmationDialog>(guiRenderer)!!.url, url)
        top<URLConfirmationDialog>(guiRenderer)!!.close()

        DisconnectedScreen.open(guiRenderer, TextComponent("Lost"), TextComponent("Reason"), ScreenText.tr(guiRenderer.context, "gui.toMenu"), reportLink = session.serverLinks.single().uri) {}
        top<DisconnectedScreen>(guiRenderer)!!.report!!.submit()
        assertEquals(top<URLConfirmationDialog>(guiRenderer)!!.url, url)
    }

    fun `server links warning and link options`() = withRendering(environment()) { guiRenderer, context ->
        val session = linksSession("https://example.org/bugs")
        val chat = guiRenderer.environment.profiles.gui.chat
        val screen = DialogScreen(guiRenderer, session.dialogs[DialogRegistry.SERVER_LINKS]!!, session)
        guiRenderer.gui.push(screen)
        render(context)
        val link = screen.buttons.first()

        chat.webLinks = false
        link.submit()
        assertNotNull(top<DialogScreen>(guiRenderer))
        chat.webLinks = true
        link.submit()
        assertEquals(top<URLConfirmationDialog>(guiRenderer)!!.url.toString(), "https://example.org/bugs")
        top<URLConfirmationDialog>(guiRenderer)!!.close()

        DialogScreens.warn(guiRenderer, session)
        val info = top<DialogConfirmScreen>(guiRenderer)!!
        assertTrue(info.warning)
        assertEquals(menuButtons(info).map { it.textElement.chatComponent.message }, listOf(text("menu.disconnect"), text("gui.back")))
        render(context)
    }

    fun `joining without an account opens the accounts screen`() = withRendering(environment(account = false)) { guiRenderer, _ ->
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers("Local"))
        guiRenderer.gui.push(screen)
        var joined = false
        screen.join = { joined = true }
        screen.entries.first().onMouseAction(Vec2f(100.0f, 10.0f), MouseButtons.LEFT, MouseActions.PRESS, 2)

        assertFalse(joined)
        assertNull(top<MultiplayerScreen>(guiRenderer))
    }


    fun `server list narrates the selected row and focused usage`() = withRendering(environment()) { guiRenderer, context ->
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers("Local"))
        guiRenderer.gui.push(screen)
        val row = screen.entries.first()
        row.onMouseAction(Vec2f(100.0f, 10.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        val list = screen.narratables().first { it.element is ScrollListElement }.element as ScrollListElement
        screen.focus(list)
        val entry = screen.narratables().first { it.element === list }
        val collector = NarrationCollector()
        collector.update(NarrationTriggers.SYSTEM, { key, data -> ScreenText.tr(context, key, *data).message }) { entry.narrate(it) }
        val text = collector.collect(true)
        assertTrue(text.contains(ScreenText.tr(context, "narration.selection.usage").message))
        assertTrue(text.contains(ScreenText.tr(context, "narrator.position.list", 1, screen.entries.size).message))
    }

    private fun list(screen: MultiplayerScreen) = menuElements(screen).filterIsInstance<ScrollListElement>().single()

    /** Entering the list picks the first or last row and Up and Down select neighbours; past the ends and on Left or Right the list drops its selection and its focus, also when nothing else takes the focus */
    fun `the server list selects rows by keyboard`() = withRendering(environment()) { guiRenderer, _ ->
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers("A", "B", "C"))
        guiRenderer.gui.push(screen)
        val list = list(screen)
        guiRenderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertSame(screen.selected, screen.entries[0])
        screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
        assertSame(screen.selected, screen.entries[1])
        screen.onKey(KeyCodes.KEY_UP, KeyChangeTypes.PRESS)
        assertTrue(list.focused)
        screen.onKey(KeyCodes.KEY_UP, KeyChangeTypes.PRESS)
        assertNull(screen.selected)
        assertFalse(list.focused)

        screen.focus(screen.joinButton)
        screen.onKey(KeyCodes.KEY_UP, KeyChangeTypes.PRESS)
        assertSame(screen.selected, screen.entries.last())
        assertTrue(list.focused)
        screen.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertNull(screen.selected)
        assertFalse(list.focused)
    }

    /** The first opening in a keyboard mode fills the list before the initial tab focus, which then lands on its first row */
    fun `initial keyboard focus lands on the first server`() = withRendering(environment()) { guiRenderer, _ ->
        guiRenderer.gui.push(MultiplayerScreen(guiRenderer, autoPing = false, servers = servers()))
        guiRenderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers("A", "B"))
        guiRenderer.gui.push(screen)
        assertTrue(list(screen).focused)
        assertSame(screen.selected, screen.entries[0])
    }

    /** Tabbing back into the list scrolls its kept selection into view */
    fun `tabbing back to the server list reveals its selection`() = withRendering(environment()) { guiRenderer, context ->
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers(*Array(40) { "S$it" }))
        guiRenderer.gui.push(screen)
        render(context)
        val list = list(screen)
        guiRenderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertSame(screen.selected, screen.entries[0])
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertFalse(list.focused)
        list.onScroll(Vec2f(10.0f, 10.0f), Vec2f(0.0f, -1000.0f))
        assertTrue(list.entryTop(0) < 0)
        screen.focus(null)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertTrue(list.focused)
        assertSame(screen.selected, screen.entries[0])
        assertEquals(list.entryTop(0), 2)
    }

    /** Enter, Space and keypad Enter on a footer button activate that button and never join the selected server; on the focused list Enter joins */
    fun `footer keys activate buttons without joining`() = withRendering(environment()) { guiRenderer, _ ->
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers("A", "B"))
        val joined = ArrayList<ServerData>()
        screen.join = { joined += it }
        guiRenderer.gui.push(screen)
        guiRenderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        for (key in listOf(KeyCodes.KEY_ENTER, KeyCodes.KEY_SPACE, KeyCodes.KEY_KP_ENTER)) {
            screen.select(screen.entries[0])
            screen.focus(screen.refreshButton)
            screen.onKey(key, KeyChangeTypes.PRESS)
            assertNull(screen.selected, "$key")
            assertTrue(screen.entries.none { it.selected }, "$key")
            assertTrue(screen.joinButton.disabled, "$key")
        }
        assertEquals(joined, emptyList<ServerData>())
        screen.select(screen.entries[1])
        screen.focus(list(screen))
        screen.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        assertEquals(joined.map { it.name }, listOf("B"))
    }

    private fun fills(entry: ServerListEntry) = RecordingGuiConsumer().also { entry.forceRender(Vec2f.EMPTY, it, null) }.quads.map { Triple(it.start, it.end, it.tint) }.filter { it.first == Vec2f.EMPTY && it.second == Vec2f(305, 36) || it.first == Vec2f(1, 1) && it.second == Vec2f(304, 35) }

    private fun outline(color: RGBAColor) = listOf(Triple(Vec2f.EMPTY, Vec2f(305, 36), color), Triple(Vec2f(1, 1), Vec2f(304, 35), RGBAColor(0, 0, 0)))

    /** A selected row, the LAN header included, gets a white outline while the list is focused, else grey, with a black inset */
    fun `server rows draw the selection outline`() = withRendering(environment()) { guiRenderer, _ ->
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers("A", "B"))
        guiRenderer.gui.push(screen)
        val (first, second) = screen.entries
        screen.select(first)
        assertEquals(fills(first), outline(RGBAColor(0x80, 0x80, 0x80)))
        assertEquals(fills(second), emptyList<Any>())
        screen.focus(list(screen))
        assertEquals(fills(first), outline(RGBAColor(0xFF, 0xFF, 0xFF)))
        val header = screen.entries.single { it is LANHeaderElement }
        screen.select(header)
        assertEquals(fills(header), outline(RGBAColor(0xFF, 0xFF, 0xFF)))
        assertEquals(fills(first), emptyList<Any>())
    }

    /** Under a pointer that does not move, drawn frames find the hovered row again after scrolling, drop it in keyboard modes and while an overlay is shown */
    fun `the hovered row follows drawn frames under a still pointer`() = withRendering(environment()) { guiRenderer, context ->
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers(*Array(40) { "S$it" }))
        guiRenderer.gui.push(screen)
        guiRenderer.widgetInput.setType(InputType.MOUSE)
        render(context)
        val list = list(screen)
        val pointer = Vec2f(list.size.x / 2, 2.0f + 36.0f + 10.0f)
        list.onMouseMove(pointer, pointer)
        render(context)
        assertSame(list.hovered, screen.entries[1])
        assertEquals(fills(screen.entries[1]), outline(RGBAColor(0x80, 0x80, 0x80)))

        screen.select(screen.entries[39])
        list.reveal(screen.entries[39], true)
        render(context)
        val under = screen.entries[(0 until 40).single { list.entryTop(it) <= pointer.y && pointer.y < list.entryTop(it) + 36 }]
        assertSame(list.hovered, under)
        assertEquals(fills(screen.entries[1]), emptyList<Any>())
        assertEquals(fills(under), outline(RGBAColor(0x80, 0x80, 0x80)))

        guiRenderer.widgetInput.setType(InputType.KEYBOARD_ARROW)
        render(context)
        assertNull(list.hovered)
        assertEquals(fills(under), emptyList<Any>())
        guiRenderer.widgetInput.setType(InputType.MOUSE)
        render(context)
        assertSame(list.hovered, under)

        guiRenderer.showReload(false, { false })
        render(context)
        assertNull(list.hovered)
        guiRenderer.hideReload()
    }

    /** The row on the last visible line of the list, with its content cut off at the bottom: Pair(index, y in the list) */
    private fun cutOffRow(list: ScrollListElement): Pair<Int, Float> {
        val y = list.size.y - 1.0f
        val index = (0 until 40).single { list.entryTop(it) <= y && y < list.entryTop(it) + 36 }
        assertTrue(list.entryTop(index) + 36 - 2 > list.size.y)
        return Pair(index, y)
    }

    /** A right click on a row keeps the focus and the selection; a left click inside the list focuses it, selects the row and scrolls its cut off content into view */
    fun `only a left click focuses, selects and reveals a server row`() = withRendering(environment()) { guiRenderer, context ->
        val screen = MultiplayerScreen(guiRenderer, autoPing = false, servers = servers(*Array(40) { "S$it" }))
        guiRenderer.gui.push(screen)
        guiRenderer.widgetInput.setType(InputType.MOUSE)
        render(context)
        val list = list(screen)
        val origin = screen.position(list)!!
        screen.select(screen.entries[0])
        screen.focus(screen.joinButton)
        val (index, y) = cutOffRow(list)
        val top = list.entryTop(index)
        val point = origin + Vec2f(list.size.x / 2, y)
        screen.onMouseAction(point, MouseButtons.RIGHT, MouseActions.PRESS, 1)
        screen.onMouseAction(point, MouseButtons.RIGHT, MouseActions.RELEASE, 1)
        assertFalse(list.focused)
        assertSame(screen.selected, screen.entries[0])
        assertEquals(list.entryTop(index), top)

        screen.onMouseAction(point, MouseButtons.LEFT, MouseActions.PRESS, 1)
        screen.onMouseAction(point, MouseButtons.LEFT, MouseActions.RELEASE, 1)
        assertTrue(list.focused)
        assertSame(screen.selected, screen.entries[index])
        assertEquals(list.entryTop(index) + 36, list.size.y.toInt() - 2)
    }

    private companion object {
        val GERMAN = listOf(
            "multiplayerWarning.header", "multiplayerWarning.message", "multiplayerWarning.check", "gui.proceed", "gui.back", "gui.done", "gui.cancel", "gui.acknowledge", "menu.disconnect",
            "multiplayer.title", "selectServer.select", "selectServer.direct", "selectServer.add", "selectServer.edit", "selectServer.delete", "selectServer.refresh", "selectServer.defaultName", "lanServer.scanning",
            "manageServer.add.title", "manageServer.enterName", "manageServer.enterIp", "manageServer.resourcePack", "manageServer.resourcePack.prompt",
            "multiplayer.codeOfConduct.title", "multiplayer.codeOfConduct.check", "connect.reconfiguring",
            "disconnect.lost", "multiplayer.disconnect.generic", "disconnect.unknownHost", "gui.toMenu",
        )
    }

    private fun withRendering(environment: RenderEnvironment, action: (GUIRenderer, RenderContext) -> Unit) {
        LibreBlockSIT.setup()
        IntegratedLanguage.load("en_us")
        val rendering = Rendering(environment)
        val context = rendering.context
        context.window.size = Vec2i(1920, 1080)
        try {
            Rendering.runInContext(context) {
                val latch = SimpleLatch(1)
                context.loadBase(latch)
                latch.dec()
                latch.await()
                action(context.renderer[GUIRenderer]!!, context)
                context.unload()
            }
        } finally {
            context.window.forceClose()
            context.system.destroy()
            context.window.destroy()
        }
    }

    private fun render(context: RenderContext) {
        repeat(2) {
            context.window.begin()
            context.framebuffer.update()
            context.framebuffer.clear()
            context.system.framebuffer = null
            context.system.clear(IntegratedBufferTypes.COLOR_BUFFER, IntegratedBufferTypes.DEPTH_BUFFER)
            context.renderer.draw()
            context.window.end()
        }
    }
}
