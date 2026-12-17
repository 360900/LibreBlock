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
import org.libreblock.commands.arguments.CustomChatCompletions
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.elements.input.node.NodeTextInputElement
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Submitting a message in the in-bed chat keeps the history position at the end so Up recalls the newest message. */
@Test(groups = ["rendering"])
class ChatBedSubmitTest {
    private lateinit var context: RenderContext

    private fun awaitFrames(frames: Int = 2) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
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

    private fun fire(action: () -> Unit) = context.rendering.runOnRenderThread(action)

    private fun Any.field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }.get(this)

    fun `submitting in bed keeps history position so Up recalls the message`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles().apply { controls.pauseOnLostFocus = false }
        val client = Client(profiles)
        var session: PlaySession? = null
        try {
            client.start(audio = false, assets = false)
            context = client.context
            val gui = context.renderer[GUIRenderer]!!
            val play = createSession().also { session = it }
            play::util.forceSet(SessionUtil(play))
            PlaySession::class.java.getDeclaredField("customChatCompletions").apply { isAccessible = true }.set(play, CustomChatCompletions())
            play::assets.forceSet(AssetsLoader.create(play.profiles.resources, play.version))
            play.assets.load()
            play::error.forceSet(DataObserver(null))
            play.state = PlaySessionStates.LOADING
            client.connect({ play }, starter = {})
            play.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            awaitFrames()

            val chat = gui.gui[ChatElement].layout
            val input = chat.field(ChatElement::class.java, "input") as NodeTextInputElement
            val bed = ChatElement::class.java.getDeclaredField("bed").apply { isAccessible = true }
            val open = ChatElement::class.java.getDeclaredMethod("open", Boolean::class.javaPrimitiveType).apply { isAccessible = true }
            fun setBed(value: BlockPosition?) {
                var registries: Registries? = play.registries
                while (registries != null) {
                    val entry = registries.entityDataIndexMap.entries.firstOrNull { "LIVING_ENTITY_BED_POSITION" in it.key.names }
                    if (entry != null) {
                        play.player.data.set(entry.value, value)
                        return
                    }
                    registries = registries.parent
                }
                error("No bed position field")
            }
            fire {
                setBed(BlockPosition(0, 64, 0))
                bed.setBoolean(chat, true)
                open.invoke(chat, false)
            }
            awaitFrames()

            fire { for (char in "hello") chat.onCharPress(char.code) }
            fire { chat.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS) }
            awaitFrames()
            assertEquals(input.value, "")

            fire { chat.onKey(KeyCodes.KEY_UP, KeyChangeTypes.PRESS) }
            assertEquals(input.value, "hello")
            fire {
                bed.setBoolean(chat, false)
                setBed(null)
                gui.gui.pop()
            }
        } finally {
            client.stop()
            session?.assets?.unload()
        }
    }
}
