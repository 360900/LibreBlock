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

package org.libreblock.gui.rendering.gui.hud.elements.chat

import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.client.Client
import org.libreblock.client.ClientStates
import org.libreblock.commands.arguments.CommandDispatcher
import org.libreblock.commands.arguments.CommandNode26
import org.libreblock.commands.arguments.MessageArgumentType
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.events.click.ClickEvent
import org.libreblock.data.text.events.click.SendMessageClickEvent
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.ChatConfirmScreen
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.play.chat.CommandC2SP
import org.libreblock.util.system.SystemAPI
import org.libreblock.util.system.SystemUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.File
import java.net.URL
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** A clicked run_command from the chat screen that requires a signature confirms with chat.copy, never suggest_command. */
@Test(groups = ["rendering"], singleThreaded = true)
class ChatCommandConfirmationTest {
    private class Recorder : SystemAPI {
        val calls = mutableListOf<String>()
        override fun openURL(url: URL) { calls += "url $url" }
        override fun openFile(file: File) { calls += "file ${file.path}" }
        override fun getClipboard(): String? = null
        override fun setClipboard(data: String) { calls += "clipboard $data" }
    }

    private lateinit var context: RenderContext

    private fun awaitFrames(frames: Int = 2) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }

    private fun fire(action: () -> Unit) = context.rendering.runOnRenderThread(action)

    private inline fun <reified T> top(gui: GUIRenderer) = (gui.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout as? T

    fun `signature required run command from chat copies the command instead of suggesting it`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val previous = SystemUtil.api
        val recorder = Recorder()
        SystemUtil.api = recorder
        val profiles = createProfiles().apply { controls.pauseOnLostFocus = false }
        val client = Client(profiles)
        var session: PlaySession? = null
        try {
            client.start(audio = false, assets = false)
            context = client.context
            val gui = context.renderer[GUIRenderer]!!
            val play = createSession().also { session = it }
            play::assets.forceSet(AssetsLoader.create(play.profiles.resources, play.version))
            play.assets.load()
            play::error.forceSet(DataObserver(null))
            play.state = PlaySessionStates.LOADING
            client.connect({ play }, starter = {})
            play.state = PlaySessionStates.PLAYING
            val timeout = TimeSource.Monotonic.markNow() + 30.seconds
            while (client.state != ClientStates.PLAYING) {
                check(!timeout.hasPassedNow()) { "Timed out waiting for PLAYING, got ${client.state}" }
                Thread.sleep(20)
            }
            awaitFrames()
            play.commandDispatcher = CommandDispatcher(CommandNode26.Root().apply {
                addChild(CommandNode26.Literal("say").addChild(CommandNode26.Argument("message", MessageArgumentType, executable = true)))
            })
            val network = play.connection as TestNetwork
            fun sent(): List<C2SPacket> = generateSequence { network.take() }.toList()

            fire { ChatElement.open(gui, "") }
            awaitFrames()
            val chat = top<ChatElement>(gui) ?: error("the chat screen is open")
            sent()

            val click = ChatElement::class.java.getDeclaredMethod("click", ClickEvent::class.java).apply { isAccessible = true }
            fire { click.invoke(chat, SendMessageClickEvent("/say hi")) }
            awaitFrames()

            val confirm = top<ChatConfirmScreen>(gui) ?: error("the confirmation screen is open")
            val labels = listOf("chat.copy", "gui.back").map { play.language.forceTranslate(minecraft(it)).message }
            assertEquals(confirm.buttons.map { it.textElement.chatComponent.message }, labels)

            fire { confirm.buttons[0].submit() }
            awaitFrames()
            assertEquals(recorder.calls, listOf("clipboard /say hi"))
            assertTrue(sent().none { it is CommandC2SP }, "copying must not send the command")
            assertTrue(top<ChatElement>(gui) != null, "the accept action returns to the chat screen")
        } finally {
            SystemUtil.api = previous
            client.stop()
            session?.assets?.unload()
        }
    }
}
