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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.client.Client
import org.libreblock.commands.arguments.CustomChatCompletions
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.entities.entities.player.local.HealthCondition
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.RespawnMenu
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.c2s.play.entity.player.ClientActionC2SP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.combat.KillCombatEventS2CP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Which screen shows when the player dies in or just out of a bed. */
@Test(groups = ["rendering"])
class ChatBedDeathTest {
    private lateinit var client: Client
    private lateinit var gui: GUIRenderer
    private lateinit var play: PlaySession
    private val chat get() = gui.gui[ChatElement].layout
    private val screen get() = gui.gui.screens.singleOrNull()

    private fun run(test: () -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        client = Client(createProfiles().apply { controls.pauseOnLostFocus = false })
        try {
            client.start(audio = false, assets = false)
            gui = client.context.renderer[GUIRenderer]!!
            play = createSession()
            play::util.forceSet(SessionUtil(play))
            play::customChatCompletions.forceSet(CustomChatCompletions())
            play::assets.forceSet(AssetsLoader.create(play.profiles.resources, play.version))
            play.assets.load()
            play::error.forceSet(DataObserver(null))
            play.player.id = 0
            client.enterPlay(play)
            test()
        } finally {
            client.stop()
            if (::play.isInitialized) play.assets.unload()
        }
    }

    private fun fire(action: () -> Unit) = client.context.rendering.runOnRenderThread(action)

    private fun await(condition: () -> Boolean) {
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        var done = false
        while (!done) {
            check(!timeout.hasPassedNow()) { "Timed out" }
            fire { done = condition() }
            if (!done) Thread.sleep(20)
        }
    }

    private fun bed(position: BlockPosition?) {
        val index = generateSequence(play.registries) { it.parent }.firstNotNullOf { registries -> registries.entityDataIndexMap.entries.firstOrNull { "LIVING_ENTITY_BED_POSITION" in it.key.names }?.value }
        play.player.data[index] = position
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> field(name: String) = ChatElement::class.java.getDeclaredField(name).apply { isAccessible = true }.get(chat) as T

    private fun type(text: String) = text.forEach { chat.onCharPress(it.code) }
    private fun die() { play.player.healthCondition = HealthCondition(hp = 0.0f) }
    private fun kill() = PlayPacketTestUtil.read(play, "00 " + PlayPacketTestUtil.text("killed"), ::KillCombatEventS2CP).handle(play)
    private fun requests() = generateSequence { (play.connection as TestNetwork).take() }.filterIsInstance<ClientActionC2SP>().count { it.action == ClientActionC2SP.ClientActions.PERFORM_RESPAWN }

    private fun sleep(text: String = "") = fire {
        bed(BlockPosition(0, 64, 0))
        chat.tick()
        assertTrue(field("bed"))
        type(text)
    }

    fun `the in-bed chat stays after a move and closes at the next check after the data is cleared`() = run {
        sleep()
        fire {
            play.player.forceTeleport(Vec3d(100.0, 70.0, 100.0))
            chat.tick()
            assertSame((screen as ChatElement), chat)
            assertTrue(field("bed"))
            bed(null)
            assertSame((screen as ChatElement), chat)
            chat.tick()
            assertNull(screen)
        }
    }

    fun `the death screen replaces the in-bed chat and keeps its text as draft`() = run {
        sleep("hi")
        fire { bed(null); kill() }
        await { screen is RespawnMenu }
        assertEquals((screen as RespawnMenu).cause?.message, "killed")
        assertEquals(field<String?>("draft"), "hi")
        fire { die() }
        Thread.sleep(150)
        fire {
            assertEquals((screen as RespawnMenu).cause?.message, "killed")
            assertFalse(field("active"))
        }
    }

    fun `health 0 while asleep opens the death screen without a cause`() = run {
        fire {
            bed(BlockPosition(0, 64, 0))
            die()
            chat.tick()
            assertFalse(field("active"))
        }
        await { screen is RespawnMenu }
        assertNull((screen as RespawnMenu).cause)
        assertTrue(play.player.isSleeping)
    }

    fun `health 0 after an unshown death opens the death screen with its cause`() = run {
        fire {
            play.player.unshownDeath = TextComponent("killed")
            die()
        }
        await { screen is RespawnMenu }
        assertEquals((screen as RespawnMenu).cause?.message, "killed")
        assertNull(play.player.unshownDeath)
    }

    fun `the in-bed chat stays until a dead player wakes`() = run {
        for (text in listOf("", "hi")) {
            sleep(text)
            fire { die() }
            Thread.sleep(150)
            fire {
                assertSame((screen as ChatElement), chat)
                assertTrue(field("bed"))
                bed(null)
                chat.tick()
                assertFalse(field("bed"))
                if (text.isEmpty()) return@fire
                assertSame((screen as ChatElement), chat)
                assertEquals(field<TextInputElement>("input").value, text)
                gui.gui.pop()
            }
            await { screen is RespawnMenu }
            assertNull((screen as RespawnMenu).cause)
            fire { play.player.healthCondition = HealthCondition() }
            await { screen == null }
        }
    }

    fun `an immediate respawn is requested by the kill packet and every tick without a screen`() = run {
        play.player.showDeathScreen = false
        sleep()
        fire {
            requests()
            kill()
            assertEquals(requests(), 1)
            assertSame((screen as ChatElement), chat)
            bed(null)
            chat.tick()
            assertNull(screen)
            assertEquals(requests(), 0)
            die()
        }
        var requests = 0
        await { requests += requests(); requests >= 3 }
        assertNull(screen)
    }
}
