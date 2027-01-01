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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.IntegratedAssets
import org.libreblock.client.quickplay.QuickPlayJoin
import org.libreblock.client.server.ServerList
import org.libreblock.commands.stack.print.PlayerPrintTarget
import org.libreblock.commands.stack.print.SystemPrintTarget
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.profiles.gui.GUIProfileManager
import org.libreblock.data.chat.message.internal.DebugChatMessage
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.CloudSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.account.AccountsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.account.OfflineAccountScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.profile.ProfileCreateScreen
import org.libreblock.gui.rendering.gui.hud.elements.chat.InternalChatElement
import org.libreblock.gui.rendering.gui.hud.elements.other.CrosshairHUDElement
import org.libreblock.gui.rendering.gui.mesh.GuiMeshBuilder
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.simulate
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.util.collections.floats.FloatListUtil
import org.libreblock.util.collections.ints.IntListUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.file.Files

/** Screens and keys that only LibreBlock has. */
@Test(groups = ["rendering"])
class OwnFeaturesTest {

    private fun run(language: String = "en_us", test: (RenderContext, GUIRenderer) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.context.window.size = Vec2i(854, 480)
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!
            DialogFlowHarness.awaitFrames(client.context, 2)
            val environment = client.context.environment
            var error: Throwable? = null
            client.context.rendering.runOnRenderThread {
                try {
                    ScreenText.applyClient(ScreenText.ClientLoad(environment.assets, environment.profiles.eros.general.language, LanguageUtil.loadSession(language, IntegratedAssets.DEFAULTS), null))
                    test(client.context, gui)
                } catch (exception: Throwable) {
                    error = exception
                }
            }
            error?.let { throw it }
        } finally {
            ScreenText.invalidate()
            client.stop()
        }
    }

    private fun <T> Any.field(name: String): T {
        var type: Class<*>? = javaClass
        while (type != null) {
            @Suppress("UNCHECKED_CAST")
            type.declaredFields.firstOrNull { it.name == name }?.let { return it.apply { isAccessible = true }.get(this) as T }
            type = type.superclass
        }
        throw NoSuchFieldException(name)
    }

    private fun ButtonElement.label() = ChatComponent.of(textElement.text).message

    fun `the cloud settings name on and off in the language of the game`() = run("de_de") { _, gui ->
        val menu = CloudSettingsMenu(gui)
        val button = menu.field<ButtonElement>("cloudsEnabledButton")
        assertTrue(button.label().endsWith(": An"), button.label())
        button.onSubmit()
        assertTrue(button.label().endsWith(": Aus"), button.label())
    }

    fun `text boxes are narrated by their label, not by their example`() = run { _, gui ->
        assertEquals(ProfileCreateScreen(gui, GUIProfileManager) {}.field<TextBoxElement>("name").narrationName(), "Name")
        assertEquals(OfflineAccountScreen(gui).field<TextBoxElement>("username").narrationName(), "Username")
    }

    fun `the cursor and polygon keys answer in the chat of the world joined later`() = run { context, gui ->
        val session = createSession()
        session::util.forceSet(SessionUtil(session))
        gui.gui.clear()
        val shown = mutableListOf<String>()
        session.events.listen<ChatMessageEvent> { if (it.message is DebugChatMessage) shown += it.message.text.message }
        context.session = session
        try {
            for (key in listOf(KeyCodes.KEY_M, KeyCodes.KEY_P)) {
                context.input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.PRESS)
                context.input.simulate(key, KeyChangeTypes.PRESS)
                context.input.simulate(key, KeyChangeTypes.RELEASE)
                context.input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.RELEASE)
            }
        } finally {
            context.session = null
        }
        assertEquals(shown.map { it.substringAfter("[Debug]: ").substringBefore(": ") }, listOf("Cursor mode", "Polygon mode"))
    }

    fun `debug lines in the chat speak the language of the session`() {
        LibreBlockSIT.setup()
        val session = createSession()
        session::util.forceSet(SessionUtil(session))
        session.language = LanguageFile("es_es", Namespaces.MINECRAFT, mutableMapOf("debug.prefix" to "[Depuración]"))
        val shown = mutableListOf<String>()
        session.events.listen<ChatMessageEvent> { shown += it.message.text.message }
        session.util.sendDebugMessage("Listo")
        assertEquals(shown, listOf("[INTERNAL] [Depuración]: Listo"))
        assertEquals(DebugChatMessage.prefix(PlayerPrintTarget(session)), "[Depuración]")
        assertEquals(DebugChatMessage.prefix(SystemPrintTarget), "[Debug]")
    }

    fun `the debug lines take no more room than their text`() = run { _, gui ->
        val short = InternalChatElement(gui)
        short.receive(DebugChatMessage(ChatComponent.of("aa")))
        val long = InternalChatElement(gui)
        long.receive(DebugChatMessage(ChatComponent.of("aaaaaaaaaa")))
        assertTrue(short.size.x > 0.0f)
        assertTrue(short.size.x < long.size.x, "${short.size} ${long.size}")
        val limit = InternalChatElement(gui)
        limit.receive(DebugChatMessage(ChatComponent.of("aa ".repeat(500))))
        assertTrue(limit.size.x <= gui.environment.profiles.gui.chat.internal.width + 2 * 2, "${limit.size}")
    }

    fun `the crosshair keeps its own colours when they shall not contrast the scene`() = run { context, gui ->
        context.session = createSession()
        try {
            context.camera = Camera(context)
            val crosshair = CrosshairHUDElement(gui)
            CrosshairHUDElement::class.java.getDeclaredField("mesh").apply { isAccessible = true }.set(crosshair, GuiMeshBuilder(context, gui.halfSize, FloatListUtil.direct(64, false), IntListUtil.direct(64, false)).apply { addQuad(Vec2f.EMPTY, Vec2f(1.0f, 1.0f), ChatColors.WHITE, null); fixIndex() }.bake().apply { load() })
            fun source(contrast: Boolean): BlendingFunctions {
                gui.environment.profiles.gui.hud.crosshair.complementaryColor = contrast
                CrosshairHUDElement::class.java.getDeclaredMethod("drawInverted").apply { isAccessible = true }.invoke(crosshair)
                return context.system.settings.sourceRGB
            }
            assertEquals(source(true), BlendingFunctions.ONE_MINUS_DESTINATION_COLOR)
            assertEquals(source(false), BlendingFunctions.SOURCE_ALPHA)
        } finally {
            context.session = null
        }
    }

    fun `quick play to a server without an account opens the accounts`() = run { _, gui ->
        val folder = Files.createTempDirectory("libreblock-servers")
        try {
            QuickPlayJoin.multiplayer(gui, "127.0.0.1:1", ServerList(folder))
            assertTrue((gui.gui.elementOrder.first() as LayoutedGUIElement<*>).layout is AccountsScreen)
        } finally {
            folder.toFile().deleteRecursively()
        }
    }
}
